"""把录好的语音片段编排成课程音轨。

对每一节课、每一位引导者：
  1. 逐句修剪、按情绪目标响度校准、加淡入淡出；
  2. 动态分配静默：短停顿保持文案里的写法，8 秒以上的体验性静默按同一系数伸缩，使总长精确等于标称时长；
  3. 输出整轨 Opus（含静默）、应用读取的 courses.json、以及带全部导演参数的 content/timelines/*.json。

用法: python build_timeline.py [--clips 目录] [--only id,id] [--jobs 3] [--dev]
  --dev  录音不全的课程只写时间轴（音轨路径留空），仅供界面调试。
"""
import argparse, hashlib, json, os, subprocess, sys
from multiprocessing import Pool
import numpy as np, soundfile as sf

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "audio"))
import opus_track
from content_parser import PARTS, ROOT, ambience, audition, parse, versions

SR = 48000
ap = argparse.ArgumentParser()
ap.add_argument("--clips", default="/root/work/tts/clips")
ap.add_argument("--only", default="")
ap.add_argument("--jobs", type=int, default=3)
ap.add_argument("--dev", action="store_true")
ap.add_argument("--rate", default="28k")
a = ap.parse_args()
A = f"{ROOT}/app/src/main/assets"
CFG = json.load(open(f"{ROOT}/tools/voice/voices.json", encoding="utf-8"))
EMO, VOICES = CFG["emotions"], CFG["voices"]
PEAK = .905             # 成品音轨允许的最高峰值（约 -0.87 dBFS）
BASE = -18.5            # 人声基准响度（LUFS）
LEAD_BELL, LEAD, TAIL_BELL, TAIL = 8.0, 4.0, 9.0, 4.0
ELASTIC = 8.0           # 不短于此的静默参与伸缩


def loudness(x):
    """ITU-R BS.1770 的 K 计权 + 门限。片段常常只有一两秒，因此用 100 ms 小块代替 400 ms。"""
    from scipy.signal import lfilter
    y = lfilter([1.53512485958697, -2.69169618940638, 1.19839281085285], [1, -1.69065929318241, .73248077421585], x)
    y = lfilter([1, -2, 1], [1, -1.99004745483398, .99007225036621], y)
    n = 4800
    if len(y) < n:
        y = np.pad(y, (0, n - len(y)))
    e = np.mean(y[: len(y) // n * n].reshape(-1, n) ** 2, 1)
    return -.691 + 10 * np.log10(np.mean(e[e > e.mean() * .1]) + 1e-12)


def load(voice, key):
    x, sr = sf.read(f"{a.clips}/{voice}/{key}.flac", dtype="float32")
    assert sr == SR
    # 去直流与次声
    from scipy.signal import butter, sosfiltfilt
    return sosfiltfilt(butter(2, 65 if voice == "M" else 90, "highpass", fs=SR, output="sos"), x).astype(np.float32)


def tighten(x, limit=1.6):
    """句内停顿偶尔会拖得过长，收到 limit 秒以内；接缝落在静音中间并做 20 ms 交叉淡化。"""
    f = 480
    r = np.sqrt(np.mean(x[: len(x) // f * f].reshape(-1, f) ** 2, 1) + 1e-12)
    quiet = np.r_[False, r < max(r.max() * .012, 6e-4), False]
    edge = np.flatnonzero(np.diff(quiet.astype(int)))
    ramp = np.linspace(0, 1, 960, dtype=np.float32)
    keep = int(limit * SR)
    for i, j in list(zip(edge[::2], edge[1::2]))[::-1]:
        if i == 0 or j >= len(r) or (j - i) * f <= keep:
            continue
        p, q = i * f + keep // 2, j * f - keep // 2
        x = np.concatenate([x[: p], x[p: p + 960] * (1 - ramp) + x[q - 960: q] * ramp, x[q:]])
    return x


def f0(x):
    import librosa
    y = librosa.resample(x, orig_sr=SR, target_sr=16000)
    p = librosa.yin(y, fmin=65, fmax=420, sr=16000, frame_length=1024, hop_length=320)
    e = librosa.feature.rms(y=y, frame_length=1024, hop_length=320)[0][: len(p)]
    p = p[: len(e)][e > e.max() * .1]
    return round(float(np.median(p)), 1) if len(p) else 0


def bells(c):
    b = c["meta"].get("bells", "")
    return b not in ("none", "end"), b != "none"


def peak_of(f):
    """解码后的真实峰值。用 32 位浮点解码，编码过冲超过满刻度时也能量到。"""
    raw = subprocess.check_output(["ffmpeg", "-v", "error", "-i", f, "-f", "f32le", "-ac", "1", "-"])
    return float(np.abs(np.frombuffer(raw, np.float32)).max())


def build(job):
    c, sid, minutes, lines, voice, total = job
    dev = []
    clips = []
    for l in lines:
        f = f"{a.clips}/{voice}/{l['key']}.flac"
        if os.path.exists(f):
            clips.append(tighten(load(voice, l["key"])))
        else:
            dev.append(l["key"])
            clips.append(np.zeros(int((len(l["text"]) / 3.4 + .4) * SR), np.float32))
    start, end = bells(c) if sid != "audition" else (False, False)
    lead = .4 if sid == "audition" else LEAD_BELL if start else LEAD
    tail = 1.2 if sid == "audition" else TAIL_BELL if end else TAIL
    dur = [len(x) / SR for x in clips]
    pause = [l["pause"] for l in lines]
    speech = sum(dur)
    if total is None:
        total = lead + speech + sum(pause) + tail
        k = 1.0
    else:
        el = sum(p for p in pause if p >= ELASTIC)
        fix = sum(p for p in pause if p < ELASTIC)
        room = total - lead - tail - speech
        k = (room - fix) / max(el, 1e-6)
        if k < .55:                                                # 语音偏长：连短停顿一起轻微收紧
            s = room / (el + fix)
            assert s > .5, f"{sid}/{voice} 文案过长，放不进 {minutes} 分钟（系数 {s:.2f}）"
            pause = [p * s for p in pause]
        else:
            pause = [p * k if p >= ELASTIC else p for p in pause]
    sleep = c["part"] == "sleep"
    seg, t = [], lead
    pcm = []
    pos = 0

    def silence(n):
        pcm.append(np.zeros(max(0, n), np.int16))

    for i, (l, x) in enumerate(zip(lines, clips)):
        g = EMO[l["emotion"]]["gain"]
        if sleep:                                                  # 睡眠课程的声音存在感随时间递减
            g -= 5.0 * (t / total) ** .8
        if l["key"] in dev:
            db = 0
        else:
            m = loudness(x)
            db = np.clip((BASE + g - m) * .85, -14, 12)            # 保留 15% 的自然强弱差
            x = x * 10 ** (db / 20)
            pk = np.abs(x).max()
            if pk > .82:
                x = np.tanh(x / pk * 1.2) / np.tanh(1.2) * .82
        fi, fo = int(.02 * SR), int((.16 if sleep else .09) * SR)
        x = x.copy()
        x[:fi] *= np.linspace(0, 1, fi) ** 2
        x[-fo:] *= np.linspace(1, 0, fo) ** 2
        n0 = round(t * SR)
        silence(n0 - pos)
        pcm.append((x * 32767).astype(np.int16))
        pos = n0 + len(x)
        nch = sum("\u4e00" <= ch <= "\u9fff" for ch in l["text"])
        e = EMO[l["emotion"]]
        seg.append(dict(text=l["text"], emotion=e["label"], intensity=e["intensity"], direction=e["direction"], rate_cps=round(nch / dur[i], 2),
                        gain_db=round(float(db), 1), pitch_hz=0 if l["key"] in dev else f0(x), start=round(t, 3), end=round(t + dur[i], 3),
                        pre_silence=round(lead if i == 0 else pause[i - 1], 2), post_silence=round(pause[i], 2), fade_in=.02, fade_out=fo / SR, background="说话时降低 6 dB，可在设置中调整"))
        t += dur[i] + pause[i]
    silence(round(total * SR) - pos)
    cues = [[round(s["start"] * 1000), round(s["end"] * 1000)] for s in seg]
    info = dict(k=round(k, 2), speech=round(speech / total, 2), missing=len(dev), size=0)
    if dev:                                                        # 占位只写时间轴，不产出假音频
        return sid, voice, dict(file="", durationMs=round(total * 1000), cues=cues), seg, info
    out = f"audio/audition/{voice}.opus" if sid == "audition" else f"audio/voice/{voice}/{sid}.opus"
    os.makedirs(os.path.dirname(f"{A}/{out}"), exist_ok=True)
    pcm = np.concatenate(pcm)
    for _ in range(3):                                             # 低码率编码会让波峰过冲（低沉的男声最明显），超出就整条调低一点重编
        opus_track.encode(pcm, f"{A}/{out}", "48k" if sid == "audition" else a.rate)
        pk = peak_of(f"{A}/{out}")
        if pk <= PEAK:
            break
        pcm = (pcm * (PEAK * .97 / pk)).astype(np.int16)
    real = float(subprocess.check_output(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", f"{A}/{out}"]))
    return sid, voice, dict(file=out, durationMs=round(real * 1000), cues=cues), seg, dict(info, size=os.path.getsize(f"{A}/{out}"))


def digest(c, sid, lines, voice, minutes):
    """片段与参数都没变就不重复编码。"""
    h = hashlib.sha1(json.dumps(["tight4", sid, minutes, a.rate, BASE, LEAD_BELL, TAIL_BELL, ELASTIC, EMO, c["part"], c["meta"].get("bells")], ensure_ascii=False).encode())
    for l in lines:
        f = f"{a.clips}/{voice}/{l['key']}.flac"
        h.update(f"{l['key']}{l['pause']}{os.path.getmtime(f) if os.path.exists(f) else 0}".encode())
    return h.hexdigest()


if __name__ == "__main__":
    only = set(filter(None, a.only.split(",")))
    cs = parse()
    cache_f = f"{a.clips}/tracks.json"
    cache = json.load(open(cache_f)) if os.path.exists(cache_f) else {}
    jobs, keep = [], {}
    au = audition()
    todo = [(au, "audition", 1, au["lines"], None)] + [(c, sid, m, ls, m * 60.0) for c in cs for sid, m, ls in versions(c)]
    for c, sid, m, ls, total in todo:
        for v in VOICES:
            miss = [l for l in ls if not os.path.exists(f"{a.clips}/{v}/{l['key']}.flac")]
            if miss and not (a.dev and (v == "A" or sid == "audition")):
                continue
            if only and c["id"] not in only and sid != "audition":
                continue
            d = digest(c, sid, ls, v, m)
            hit = cache.get(f"{v}/{sid}")
            if hit and hit["digest"] == d and hit["r"][2]["file"] and os.path.exists(f"{A}/{hit['r'][2]['file']}"):
                keep[(v, sid)] = hit["r"]
            else:
                jobs.append((c, sid, m, ls, v, total, d))
    print(f"沿用 {len(keep)} 条音轨，新编 {len(jobs)} 条", flush=True)
    with Pool(a.jobs) as P:
        for j, r in zip(jobs, P.imap(build, [x[:6] for x in jobs])):
            keep[(j[4], j[1])] = r
            cache[f"{j[4]}/{j[1]}"] = dict(digest=j[6], r=r)
    json.dump(cache, open(cache_f, "w"), ensure_ascii=False)

    os.makedirs(f"{ROOT}/content/timelines", exist_ok=True)
    out, order, n, warn = [], 0, 0, []
    for c in cs:
        M = c["meta"]
        ss = []
        for sid, m, ls in versions(c):
            tr = {v: keep[(v, sid)] for v in VOICES if (v, sid) in keep}
            if not tr:
                continue
            b0, b1 = bells(c)
            ss.append(dict(id=sid, minutes=m, bellStart=b0, bellEnd=b1, lines=[dict(text=l["text"], emotion=l["emotion"]) for l in ls], tracks={v: r[2] for v, r in tr.items()}))
            for v, r in tr.items():
                n += 1
                if abs(r[2]["durationMs"] - m * 60000) > 60:
                    warn.append(f"{sid}/{v} 实际 {r[2]['durationMs']} ms，应为 {m*60000}")
                if not .6 <= r[4]["k"] <= 2.4:
                    warn.append(f"{sid}/{v} 静默伸缩系数 {r[4]['k']}")
            json.dump(dict(id=sid, title=c["title"], minutes=m, ambience=ambience(c), voices={v: r[3] for v, r in tr.items()}), open(f"{ROOT}/content/timelines/{sid}.json", "w", encoding="utf-8"), ensure_ascii=False, indent=1)
        if ss:
            order += 1
            out.append(dict(id=c["id"], part=c["part"], order=order, title=c["title"], sub=M["sub"], goal=M["goal"], desc=M["desc"], scene=M["scene"], fit=M["fit"], cover=M["cover"],
                            eyesOpen=M.get("eyes") == "open", reflect=M.get("reflect", ""), ambience=[dict(id=k, volume=v) for k, v in ambience(c)], sessions=ss))
    voices = [dict(id=v, name=x["name"], style=x["style"], desc=x["desc"], audition=keep[(v, "audition")][2]["file"]) for v, x in VOICES.items() if (v, "audition") in keep]
    json.dump(dict(parts=[dict(id=i, title=t, desc=d) for i, t, d in PARTS], courses=out, voices=voices), open(f"{A}/courses.json", "w", encoding="utf-8"), ensure_ascii=False, separators=(",", ":"))
    # 删除已不再引用的旧音轨
    used = {r[2]["file"] for r in keep.values()}
    if not only:
        for d, _, fs in os.walk(f"{A}/audio/voice"):
            for f in fs:
                if os.path.relpath(f"{d}/{f}", A) not in used:
                    os.remove(f"{d}/{f}")
    mb = sum(r[4]["size"] for r in keep.values()) / 1e6
    print(f"课程 {len(out)}/{len(cs)}，音轨 {n}，共 {mb:.1f} MB，引导者 {[v['name'] for v in voices]}")
    print("\n".join(warn) or "全部音轨时长与标称一致")
    miss = [k for k, r in keep.items() if r[4]["missing"]]
    if miss:
        print(f"!! 开发占位：{len(miss)} 条音轨没有录音，只有时间轴，不可发布")
