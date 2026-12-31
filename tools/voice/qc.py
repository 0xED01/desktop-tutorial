"""语音质检：ASR 回读字错率、声纹相似度、基频/语速/停顿统计、削波与爆音检测、音频美学评分。"""
import re, os
import numpy as np, librosa, torch, torchaudio

MODELS = os.environ.get("GUANXI_MODELS", "/root/work/models")
_asr = _spk = _aes = None
_DIG = str.maketrans("0123456789", "零一二三四五六七八九")


def norm(t):
    t = re.sub(r"<\|.*?\|>", "", t).translate(_DIG)
    t = re.sub(r"[^\u4e00-\u9fff]", "", t)
    # 同音异写不计为错误
    for a, b in (("她", "他"), ("它", "他"), ("地", "的"), ("得", "的"), ("做", "作"), ("哪", "那"), ("儿", ""),
                 ("您", "你"), ("唿", "呼"), ("徐徐", "续续")):
        t = t.replace(a, b)
    return t


def _py(t):
    from pypinyin import lazy_pinyin
    return lazy_pinyin(t)


def cer(ref, hyp, pinyin=True):
    a, b = norm(ref), norm(hyp)
    if pinyin:
        a, b = _py(a), _py(b)
    d = np.arange(len(b) + 1)
    for i, x in enumerate(a, 1):
        p, d[0] = d[0], i
        for j, y in enumerate(b, 1):
            p, d[j] = d[j], min(d[j] + 1, d[j - 1] + 1, p + (x != y))
    return d[-1] / max(1, len(a))


def asr(wavs, sr):
    global _asr
    if _asr is None:
        from funasr import AutoModel
        _asr = AutoModel(model=f"{MODELS}/SenseVoiceSmall", device="cpu", disable_update=True, disable_pbar=True, log_level="ERROR")
    out = []
    for w in wavs:
        x = librosa.resample(w.astype(np.float32), orig_sr=sr, target_sr=16000)
        r = _asr.generate(input=x, fs=16000, language="zh", use_itn=False, disable_pbar=True)
        out.append(r[0]["text"])
    return out


def spk(w, sr):
    global _spk
    if _spk is None:
        from funasr.models.campplus.model import CAMPPlus
        _spk = CAMPPlus(feat_dim=80, embedding_size=192)
        _spk.load_state_dict(torch.load(f"{MODELS}/campplus/campplus_cn_common.bin", map_location="cpu"), strict=False)
        _spk.eval()
    x = torch.from_numpy(librosa.resample(w.astype(np.float32), orig_sr=sr, target_sr=16000))[None]
    f = torchaudio.compliance.kaldi.fbank(x * 32768, num_mel_bins=80, sample_frequency=16000)
    f = f - f.mean(0, keepdim=True)
    with torch.no_grad():
        e = _spk(f[None])
    e = e[0] if isinstance(e, (tuple, list)) else e
    e = e.flatten().numpy()
    return e / np.linalg.norm(e)


def aes(wavs, sr):
    """audiobox-aesthetics：PQ=制作质量, CE=内容愉悦度, PC=复杂度, CU=可用性（1-10）。"""
    global _aes
    if _aes is None:
        from audiobox_aesthetics.infer import initialize_predictor
        _aes = initialize_predictor(ckpt=f"{MODELS}/audiobox-aesthetics/checkpoint.pt")
    return _aes.forward([{"path": torch.from_numpy(np.atleast_2d(w).astype(np.float32)), "sample_rate": sr} for w in wavs])


def prosody(w, sr):
    x = librosa.resample(w.astype(np.float32), orig_sr=sr, target_sr=16000)
    f0 = librosa.yin(x, fmin=65, fmax=420, sr=16000, frame_length=1024, hop_length=160)
    rms = librosa.feature.rms(y=x, frame_length=1024, hop_length=160)[0][: len(f0)]
    f0 = f0[: len(rms)]
    db = 20 * np.log10(rms + 1e-7)
    act = db > max(db.max() - 32, -55)
    v = f0[act & (f0 > 70) & (f0 < 400)]
    st = 12 * np.log2(v / np.median(v)) if len(v) else np.zeros(1)
    st = st[np.abs(st) < 11]
    return dict(f0=float(np.median(v)) if len(v) else 0, f0_sd=float(st.std()), voiced=float(act.mean()),
                dur=len(w) / sr, act=float(act.sum() * .01), peak=float(np.abs(w).max()),
                centroid=float(np.median(librosa.feature.spectral_centroid(y=x, sr=16000)[0][: len(act)][act[: len(librosa.feature.spectral_centroid(y=x, sr=16000)[0])]])))
