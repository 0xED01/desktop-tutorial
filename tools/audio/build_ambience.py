"""环境音制作：真实录音的剪辑母带 + 噪声/颂钵/氛围音乐/提示音的原创合成。

用法: python build_ambience.py [--raw 原始录音目录] [--only id,id]
录音来自 Radio Aporee（archive.org），逐条核对过公共领域标记，见 sources.json。
"""
import argparse, glob, json, os, subprocess, sys, tempfile
import numpy as np, soundfile as sf, pyloudnorm as pyln
from scipy.signal import butter, fftconvolve, sosfiltfilt

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
HERE = os.path.dirname(os.path.abspath(__file__))
SR = 48000
ap = argparse.ArgumentParser()
ap.add_argument("--raw", default="/root/work/amb/raw")
ap.add_argument("--only", default="")
a = ap.parse_args()
only = set(filter(None, a.only.split(",")))
OUT = f"{ROOT}/app/src/main/assets/audio"
os.makedirs(f"{OUT}/ambience", exist_ok=True)
os.makedirs(f"{OUT}/bells", exist_ok=True)


def filt(x, kind, f, order=2):
    return sosfiltfilt(butter(order, f, kind, fs=SR, output="sos"), x, axis=0)


def limit(x, ceil=.5):
    """平滑限幅：先算 20ms 峰值包络再压，避免雷声、柴火爆裂突然变响。"""
    n = 960
    pk = np.abs(x).max(1)
    pk = np.pad(pk, (0, -len(pk) % n)).reshape(-1, n).max(1)
    g = np.minimum(1, ceil / np.maximum(pk, 1e-9))
    g = np.minimum.reduce([np.roll(g, i) for i in range(-3, 4)])
    g = np.convolve(np.pad(g, 4, mode="edge"), np.hanning(9)[:] / np.hanning(9).sum(), "valid")
    t = np.interp(np.arange(len(x)), np.arange(len(g)) * n + n / 2, g)
    return x * t[:, None]


def loud(x, target):
    x = x * 10 ** ((target - pyln.Meter(SR).integrated_loudness(x)) / 20)
    x = limit(x)
    return x * 10 ** ((target - pyln.Meter(SR).integrated_loudness(x)) / 20) if np.abs(x).max() < .8 else x


def widen(x, seed=3):
    """单声道素材用随机相位全通做轻微去相关，保留单声道兼容性。"""
    if np.corrcoef(x[:, 0], x[:, 1])[0, 1] < .97:
        return x
    r = np.random.default_rng(seed)
    n = 2048
    outs = []
    for _ in range(2):
        ph = r.uniform(-1, 1, n // 2 + 1) * np.pi * np.clip(np.linspace(0, 4, n // 2 + 1), 0, .7)
        ir = np.roll(np.fft.irfft(np.exp(1j * ph), n), n // 2) * np.hanning(n)
        outs.append(fftconvolve(x.mean(1), ir, "same"))
    return np.stack(outs, 1)


def reverb(x, t60=5.0, wet=.35, seed=1, lp=3500, pre=.03):
    r = np.random.default_rng(seed)
    n = int(t60 * SR)
    t = np.arange(n) / SR
    ir = r.standard_normal((n, 2)) * (10 ** (-3 * t / t60) * (1 - np.exp(-t / .04)))[:, None]
    ir = filt(filt(ir, "lowpass", lp, 1), "highpass", 140, 1)
    ir = np.concatenate([np.zeros((int(pre * SR), 2)), ir])
    ir /= np.sqrt((ir ** 2).sum(0))
    w = np.stack([fftconvolve(x[:, c], ir[:, c])[:len(x)] for c in (0, 1)], 1)
    return x * (1 - wet) + w * wet


def noise(color, sec=75, seed=0):
    r = np.random.default_rng(seed)
    n = sec * SR
    S = np.fft.rfft(r.standard_normal((n, 2)), axis=0)
    f = np.maximum(np.fft.rfftfreq(n, 1 / SR), 20)
    S *= (f ** {"white": 0, "pink": -.5, "brown": -1}[color])[:, None]
    # 高频略作收束，久听不刺耳
    S *= (1 / np.sqrt(1 + (f / {"white": 11000, "pink": 13000, "brown": 9000}[color]) ** 4))[:, None]
    return filt(np.fft.irfft(S, n, axis=0), "highpass", 28)


def bowl(f0, sec, strength=.5, seed=0, bright=1.0, decay=1.0):
    """颂钵模态合成：每个模态是一对频率略有差异的分音，自然形成缓慢的拍频。"""
    r = np.random.default_rng(seed)
    t = np.arange(int(sec * SR)) / SR
    y = np.zeros((len(t), 2))
    for i, (ratio, amp, t60) in enumerate([(1, 1, 26), (2.76, .52, 15), (5.21, .24, 8.5), (8.3, .1, 5), (11.9, .035, 3), (15.9, .012, 1.8)]):
        beat = r.uniform(.35, .9) * (1 + i * .35)
        A = amp * (bright * (.6 + strength)) ** i * 10 ** (-3 * t / (t60 * decay))
        for s, d in ((-1, 0), (1, beat)):
            ph = r.uniform(0, 2 * np.pi)
            pan = .5 + .22 * s
            w = A * np.sin(2 * np.pi * (f0 * ratio + d) * t + ph) * (.62 if s < 0 else .38)
            y += w[:, None] * np.array([np.cos(pan * np.pi / 2), np.sin(pan * np.pi / 2)])
    att = .014 / (.4 + strength)
    y *= (1 - np.exp(-t / att))[:, None]                               # 软槌，起音圆润
    thump = filt(np.random.default_rng(seed + 9).standard_normal((len(t), 2)), "bandpass", [180, 900]) * np.exp(-t / .018)[:, None]
    return y + thump * .05 * strength


def place(buf, y, at, gain=1.0):
    i = int(at * SR)
    y = y[: len(buf) - i]
    buf[i:i + len(y)] += y * gain


def bowls_amb(sec=132):
    r = np.random.default_rng(7)
    x = np.zeros((sec * SR, 2))
    fs = [130.8, 174.6, 196.0, 146.8, 261.6]
    t, k = 1.5, 0
    while t < sec - 24:
        place(x, bowl(fs[[0, 2, 1, 4, 0, 3, 2][k % 7]], min(30, sec - t), r.uniform(.12, .3), seed=20 + k, bright=.72), t, r.uniform(.6, 1))
        t += r.uniform(10, 17)
        k += 1
    n = sec * SR
    tt = np.arange(n) / SR
    drone = sum(np.sin(2 * np.pi * f * tt + p) * g * (1 + .35 * np.sin(2 * np.pi * tt / per + p)) for f, g, per, p in
                [(65.4, .05, 23, 0), (98.0, .04, 31, 1), (130.8, .025, 19, 2)])
    return reverb(x + drone[:, None], 7, .4, 5)


def pad_note(f, dur, seed, bright=1.0):
    r = np.random.default_rng(seed)
    t = np.arange(int(dur * SR)) / SR
    y = np.zeros((len(t), 2))
    for v in range(5):
        d = 2 ** (r.uniform(-7, 7) / 1200)
        pan = r.uniform(.15, .85)
        drift = 1 + .0009 * np.sin(2 * np.pi * r.uniform(.05, .13) * t + r.uniform(0, 6))
        ph = 2 * np.pi * np.cumsum(f * d * drift) / SR
        w = sum(np.sin(h * ph + r.uniform(0, 6)) / h ** (2.1 / bright) * (1 + .4 * np.sin(2 * np.pi * r.uniform(.03, .1) * t + r.uniform(0, 6)))
                for h in range(1, 7))
        y += w[:, None] * np.array([np.cos(pan * np.pi / 2), np.sin(pan * np.pi / 2)])
    e = np.minimum(1, np.minimum(t / (dur * .4), (dur - t) / (dur * .45)))
    return y * (np.sin(e * np.pi / 2) ** 2)[:, None] / 5


def felt(f, seed, sec=9.0):
    """毛毡钢琴般的单音：泛音略微失谐，高频快速衰减。"""
    r = np.random.default_rng(seed)
    t = np.arange(int(sec * SR)) / SR
    y = sum(np.sin(2 * np.pi * f * h * np.sqrt(1 + .0004 * h * h) * t + r.uniform(0, 6)) * np.exp(-t * (.42 + .5 * h) * (f / 300) ** .4) * g
            for h, g in ((1, 1), (2, .34), (3, .12), (4, .05), (5, .02)))
    y *= 1 - np.exp(-t / .009)
    pan = r.uniform(.3, .7)
    return y[:, None] * np.array([np.cos(pan * np.pi / 2), np.sin(pan * np.pi / 2)])


def hz(m):
    return 440 * 2 ** ((m - 69) / 12)


def music(kind):
    r = np.random.default_rng(42 if kind == "music" else 77)
    if kind == "music":           # D 大调色彩：开阔、温暖
        chords = [(38, 57, 61, 64, 66), (35, 54, 57, 62, 66), (43, 55, 59, 62, 69), (40, 55, 59, 64, 66), (43, 59, 62, 66, 69), (45, 57, 59, 64, 69), (38, 57, 61, 64, 66)]
        step, br, scale = 25.0, 1.0, [62, 66, 69, 71, 74, 76, 78]
    else:                         # 更低、更慢，没有旋律音，供睡眠使用
        chords = [(36, 48, 55, 59, 64), (33, 48, 52, 55, 59), (41, 48, 53, 57, 64), (31, 50, 55, 59, 62), (36, 48, 55, 59, 64)]
        step, br, scale = 34.0, .8, []
    sec = step * len(chords) + 6
    x = np.zeros((int(sec * SR), 2))
    for i, c in enumerate(chords):
        for j, m in enumerate(c):
            st = max(0, i * step - step * .32 + r.uniform(0, 2.5))
            place(x, pad_note(hz(m), step * 1.62, i * 31 + j, br * (1.0 if j else .85)), st, (.9 if j == 0 else .5) * r.uniform(.8, 1.05))
    if scale:
        t = 14.0
        while t < sec - 18:
            for q in range(r.choice([1, 1, 2, 3])):
                place(x, felt(hz(r.choice(scale)), int(t * 10) + q), t + q * r.uniform(1.1, 2.0), r.uniform(.10, .2))
            t += r.uniform(9, 17)
    x = filt(x, "lowpass", 3800 if scale else 2200, 1)
    # 极轻的空气感，避免合成器的"干净得发假"
    air = noise("pink", int(np.ceil(sec)) + 1, 5)[: len(x)]
    air = filt(air / air.std(), "bandpass", [300, 2400], 1)
    x = x / x.std() + air * .035
    return filt(reverb(x, 8, .45, 11, 3000), "highpass", 45)


def wood():
    t = np.arange(int(2.5 * SR)) / SR
    y = sum(np.sin(2 * np.pi * f * t) * np.exp(-t / d) * g for f, d, g in ((410, .075, 1), (1130, .03, .3), (2020, .012, .1)))
    return reverb(np.stack([y, y], 1) * (1 - np.exp(-t / .0012))[:, None], 1.8, .3, 3)


def chime():
    x = np.zeros((9 * SR, 2))
    for i, (m, at) in enumerate(((81, 0), (86, .55), (88, 1.25))):
        t = np.arange(8 * SR) / SR
        f = hz(m)
        y = sum(np.sin(2 * np.pi * f * k * t) * np.exp(-t / d) * g for k, d, g in ((1, 1.9, 1), (2.76, .7, .16), (5.4, .25, .05)))
        y *= 1 - np.exp(-t / .004)
        p = .35 + .15 * i
        place(x, y[:, None] * np.array([np.cos(p * np.pi / 2), np.sin(p * np.pi / 2)]), at, [.8, .6, .45][i])
    return reverb(x, 4, .35, 4)


def wind(n, seed=9):
    """时变共振滤波噪声：三条缓慢游走的共振峰，模拟风穿过屋檐与树梢。"""
    r = np.random.default_rng(seed)
    hop, N = 1024, 4096
    fr = np.fft.rfftfreq(N, 1 / SR)
    m = n // hop + 8
    def walk(lo, hi, per):
        k = r.uniform(0, 1, int(m * hop / SR / per) + 5)
        t = np.linspace(0, len(k) - 4, m)
        i = t.astype(int); u = t - i
        c = lambda j: k[i + j]
        v = .5 * (2 * c(1) + (c(2) - c(0)) * u + (2 * c(0) - 5 * c(1) + 4 * c(2) - c(3)) * u ** 2 + (3 * c(1) - c(0) - 3 * c(2) + c(3)) * u ** 3)
        return lo + (hi - lo) * np.clip(v, 0, 1)
    gust = walk(.12, 1, 5.5)
    peaks = [(walk(260, 480, 7), .22, 1.0), (walk(520, 950, 6), .13, .55), (walk(1100, 1900, 8), .12, .16)]
    y = np.zeros((m * hop + N, 2))
    win = np.sqrt(np.hanning(N + 1)[:-1])
    for j in range(m):
        g = gust[j]
        H = .30 / (1 + (fr / 260) ** 2) + sum(a * g ** (1 + q * .6) * np.exp(-.5 * (np.log(np.maximum(fr, 1) / f[j]) / b) ** 2) for q, (f, b, a) in enumerate(peaks))
        s0 = r.standard_normal(N)
        for c in (0, 1):
            z = .75 * s0 + .66 * r.standard_normal(N)
            y[j * hop:j * hop + N, c] += np.fft.irfft(np.fft.rfft(z * win) * H, N) * win * (.35 + .65 * g)
    return filt(y[N:N + n], "highpass", 70)


def field(id, s):
    f = [p for p in glob.glob(f"{a.raw}/*__aporee_{s['aporee']}*") if not p.endswith((".json", ".part"))][0]
    with tempfile.NamedTemporaryFile(suffix=".wav") as t:
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-ss", str(s["start"]), "-t", str(s["len"]), "-i", f, "-ac", "2", "-ar", str(SR),
                        "-c:a", "pcm_f32le", t.name], check=True)
        x = sf.read(t.name)[0]
    x = filt(widen(x), "highpass", s.get("hp", 70))
    if s.get("wind"):
        # 实录的雪地风声低频多为话筒风噪，切掉后叠加一层合成的山口风，补出"呜——"的走势
        w = wind(len(x))
        x = x / x.std() * .4 + w / w.std()
    if s.get("lp"):
        x = filt(x, "lowpass", s["lp"], 1)
    return x


def encode(x, path, rate):
    with tempfile.NamedTemporaryFile(suffix=".wav") as t:
        sf.write(t.name, np.clip(x, -1, 1), SR, subtype="PCM_24")
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", t.name, "-c:a", "libopus", "-b:a", rate, "-vbr", "on", "-application", "audio",
                        "-map_metadata", "-1", path], check=True)
    i = sf.info(path)
    y = sf.read(path)[0]
    l = pyln.Meter(SR).integrated_loudness(y) if len(y) > SR else float("nan")
    print(f"{os.path.basename(path):24s} {i.duration:6.1f}s {i.channels}ch  {l:6.1f} LUFS  峰值 {np.abs(y).max():.2f}  {os.path.getsize(path)/1e6:.2f} MB", flush=True)
    return round(i.frames / i.samplerate * 1000)


SRC = json.load(open(f"{HERE}/sources.json", encoding="utf-8"))
MINE = "本项目原创合成"
cat_f = f"{ROOT}/app/src/main/assets/sounds.json"
old = json.load(open(cat_f, encoding="utf-8")) if os.path.exists(cat_f) else dict(ambience=[], bells=[])
prev = {x["id"]: x for x in old["ambience"] + old["bells"]}
amb, bells = [], []
for id, s in SRC["field"].items():
    e = dict(id=id, name=s["name"], group="nature", file=f"audio/ambience/{id}.opus", credit=f"{s['by']}《{s['title']}》 {s['url']}", license=s["license"])
    e["durationMs"] = encode(loud(field(id, s), s.get("lufs", -26)), f"{OUT}/ambience/{id}.opus", "96k") if not only or id in only else prev[id]["durationMs"]
    amb.append(e)
for id, name, group, fn, lufs, rate in [
    ("bowl", "颂钵", "nature", bowls_amb, -27, "80k"),
    ("white", "白噪声", "noise", lambda: noise("white", seed=1), -31, "96k"),
    ("pink", "粉红噪声", "noise", lambda: noise("pink", seed=2), -29, "96k"),
    ("brown", "棕色噪声", "noise", lambda: noise("brown", seed=3), -28, "80k"),
    ("music", "云间", "music", lambda: music("music"), -26, "96k"),
    ("music_night", "夜航", "music", lambda: music("music_night"), -27, "80k")]:
    e = dict(id=id, name=name, group=group, file=f"audio/ambience/{id}.opus", credit=MINE, license="随本项目授权")
    e["durationMs"] = encode(loud(fn(), lufs), f"{OUT}/ambience/{id}.opus", rate) if not only or id in only else prev[id]["durationMs"]
    amb.append(e)
for id, name, fn in [("bowl_low", "低钵", lambda: reverb(bowl(110, 13, .35, 1, .8, .55), 4, .2)), ("bowl_mid", "颂钵", lambda: reverb(bowl(174.6, 12, .4, 2, .85, .5), 4, .2)),
                     ("bowl_high", "小钵", lambda: reverb(bowl(293.7, 9, .4, 3, .85, .35), 3, .2)), ("wood", "木鱼", wood), ("chime", "风铃", chime)]:
    e = dict(id=id, name=name, group="bell", file=f"audio/bells/{id}.opus", credit=MINE, license="随本项目授权")
    if not only or id in only:
        x = fn()
        n = SR * 2 if id != "wood" else SR
        x[-n:] *= np.linspace(1, 0, n)[:, None] ** 2
        e["durationMs"] = encode(x / np.abs(x).max() * .5, f"{OUT}/bells/{id}.opus", "96k")
    else:
        e["durationMs"] = prev[id]["durationMs"]
    bells.append(e)
json.dump(dict(ambience=amb, bells=bells), open(cat_f, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
