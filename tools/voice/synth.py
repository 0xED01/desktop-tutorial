"""批量合成课程语音片段（可断点续跑）。

用法: python synth.py --voice A [--courses intro_01,emo_anxiety] [--budget 6600]
所有句子都从同一段固定录音续写，保证一节课从头到尾是同一个人、同一种语气。
每个片段都会经过质检（ASR 回读、声纹相似度、音高偏离、语速、削波），不合格自动换随机种子重录。
"""
import argparse, json, os, random, re, sys, time
import numpy as np, soundfile as sf, torch

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path[:0] = [HERE, os.path.dirname(HERE)]
from content_parser import audition, parse
import qc
from batch_engine import synth_batch, encode_prompt, encode_ref, make_prefix
from voxcpm import VoxCPM

ap = argparse.ArgumentParser()
ap.add_argument("--voice", required=True)
ap.add_argument("--courses", default="")
ap.add_argument("--audition", action="store_true", help="只录制试听文案")
ap.add_argument("--out", default="/root/work/tts/clips2")
ap.add_argument("--budget", type=float, default=6600, help="本次最长运行秒数")
ap.add_argument("--batch", type=int, default=30)
ap.add_argument("--steps", type=int, default=6, help="扩散步数；实测 6 与 8 的清晰度、相似度、听感评分一致")
ap.add_argument("--tries", type=int, default=5)
ap.add_argument("--strict", action="store_true", help="精修：回读有任何出入、音色偏离或拖得太慢的片段都重录，保留最好的一条")
a = ap.parse_args()

SR, T0 = 48000, time.time()
CFG = json.load(open(f"{HERE}/voices.json"))
V = CFG["voices"][a.voice]
out = f"{a.out}/{a.voice}"
os.makedirs(out, exist_ok=True)

want = {}
pick = set(filter(None, a.courses.split(",")))
for c in ([audition()] if a.audition else parse()):
    if not pick or c["id"] in pick:
        for l in c["lines"]:
            want[l["key"]] = (l["emotion"], l["text"])
meta_f = f"{out}/meta.json"
meta = json.load(open(meta_f)) if os.path.exists(meta_f) else {}


def score(m):
    """越低越好；<1 视为合格"""
    s = m["cer"] * 12
    s += max(0, .55 - m["sim"]) * (4 if m["dur"] > 1.8 else 1)
    s += max(0, .9 - m["cps"]) * 3 + max(0, m["cps"] - 5.4) * 1.5
    s += 0 if m["ok"] else 3
    s += 1.5 if m["peak"] > .995 else 0
    s += 1.2 if m["edge"] > .12 else 0
    if len(m["text"]) >= 6:                                        # 一致性：音色与音高都不能偏离这位引导者的固定录音
        s += max(0, .66 - m["sim"]) * 8 + max(0, abs(m["st"]) - 1.9) * 1.2
    if a.strict:
        s += (2 if m["cer"] > 0 else 0) + max(0, .36 - m["sim"]) * 12
        if len(m["text"]) >= 9:
            s += max(0, (1.1 if "sleep" in m["emotion"] else 1.35) - m["cps"]) * 8
    return s


todo = [k for k in want if k not in meta or (score(meta[k]) >= 1 and meta[k]["tries"] < a.tries)]
print(f"[{a.voice}] 目标 {len(want)} 片段，待合成 {len(todo)}", flush=True)
if not todo:
    sys.exit(0)
torch.set_num_threads(os.cpu_count())
torch.set_flush_denormal(True)                 # 近乎静默的样本会产生非规格化浮点数，CPU 上慢十倍以上
m = VoxCPM.from_pretrained(os.environ.get("VOXCPM2", "/root/work/models/VoxCPM2"), load_denoiser=False, optimize=False,
                           device="cuda" if torch.cuda.is_available() else "cpu").tts_model
prefix = make_prefix(m, encode_ref(m, f"{HERE}/{V['ref']}"))
ref_wav = sf.read(f"{HERE}/{V['ref']}")[0]
ref_spk = qc.spk(ref_wav, SR)
prompt = (CFG["anchor_text"], encode_prompt(m, f"{HERE}/{V['ref']}"))
F0 = V["f0"]                                   # 这位引导者说话的中位音高


def trim(w):
    f = 480
    r = np.sqrt(np.mean(w[: len(w) // f * f].reshape(-1, f) ** 2, 1) + 1e-12)
    th = max(r.max() * .012, 6e-4)
    i = np.where(r > th)[0]
    if not len(i):
        return w
    return w[max(0, (i[0] - 6) * f): min(len(w), (i[-1] + 22) * f)]


done_audio = 0
gen_t = 0
while todo and time.time() - T0 < a.budget:
    todo.sort(key=lambda k: len(want[k][1]))
    batches = [todo[i:i + a.batch] for i in range(0, len(todo), a.batch)]
    random.Random(1).shuffle(batches)
    for b in batches:
        if time.time() - T0 > a.budget:
            break
        t = time.time()
        n = max(meta.get(k, {}).get("tries", 0) for k in b)
        items = [want[k][1] for k in b]
        ws, oks = synth_batch(m, items, prefix, steps=a.steps, seed=V["seed"] + n * 1000 + len(b[0]), max_ratio=5.0, extra_patches=14, prompt=prompt)
        gen_t += time.time() - t
        ws = [trim(w) for w in ws]
        hy = qc.asr(ws, SR)
        for k, w, ok, h in zip(b, ws, oks, hy):
            nch = len(qc.norm(want[k][1]))
            old = meta.get(k)
            r = dict(emotion=want[k][0], text=want[k][1], asr=re.sub(r"<\|.*?\|>", "", h), cer=float(qc.cer(want[k][1], h)),
                     sim=float(ref_spk @ qc.spk(w, SR)), st=float(12 * np.log2(max(qc.prosody(w, SR)["f0"], 40) / F0)), dur=len(w) / SR, cps=nch / (len(w) / SR), ok=bool(ok),
                     peak=float(np.abs(w).max()), edge=float(np.abs(w[-480:]).max() / (np.abs(w).max() + 1e-6)),
                     tries=(old["tries"] if old else 0) + 1)
            if old and score(old) <= score(r):
                old["tries"] = r["tries"]
                continue
            sf.write(f"{out}/{k}.flac", w / max(1, np.abs(w).max() / .98), SR, subtype="PCM_16")
            meta[k] = r
        done_audio += sum(map(len, ws)) / SR
        json.dump(meta, open(meta_f + ".tmp", "w"), ensure_ascii=False)
        os.replace(meta_f + ".tmp", meta_f)
        good = sum(k in meta and score(meta[k]) < 1 for k in want)
        print(f"{time.time()-T0:6.0f}s 合格 {good}/{len(want)}  RTF {gen_t/done_audio:.2f}", flush=True)
    todo = [k for k in want if k not in meta or (score(meta[k]) >= 1 and meta[k]["tries"] < a.tries)]
bad = [(k, want[k][1], meta[k]["asr"], round(score(meta[k]), 2)) for k in want if k in meta and score(meta[k]) >= 1]
print("剩余", len(todo), "未达标", len(bad))
for b in bad[:40]:
    print("  ", *b)
