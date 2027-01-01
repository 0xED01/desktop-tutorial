"""VoxCPM2 批量推理引擎（CPU / GPU 通用）。

官方实现一次只能合成一句，且每一步都对 8192 长度的静态 KV 缓存做注意力。
这里改为：共享参考音色前缀 + 左填充批处理 + 说完即移出批次，权重与数学过程保持不变。
"""
import math
import torch
import torch.nn.functional as F
from voxcpm.modules.minicpm4.model import apply_rotary_pos_emb


class LMCache:
    """批量因果语言模型缓存。布局为 [共享前缀 | 左填充 | 文本 | 生成…]，填充位通过掩码屏蔽。"""

    def __init__(self, lm, total):
        self.lm, self.total, self.len, self.pre = lm, total, 0, 0
        self.pad = torch.zeros(1, dtype=torch.long)
        a = lm.layers[0].self_attn
        self.a, self.dt = a, a.q_proj.weight.dtype
        self.k, self.v = self._alloc(1, total), self._alloc(1, total)

    def _alloc(self, B, n):
        a = self.a
        return [torch.empty(B, a.num_key_value_heads, n, a.head_dim, dtype=self.dt) for _ in self.lm.layers]

    def expand(self, pad, total):
        """把单条前缀缓存复制给整个批次，之后的文本按 pad 左填充。"""
        c = LMCache.__new__(LMCache)
        c.lm, c.a, c.dt, c.total, c.len, c.pre, c.pad = self.lm, self.a, self.dt, total, self.len, self.len, pad
        B = pad.size(0)
        c.k, c.v = c._alloc(B, total), c._alloc(B, total)
        for i in range(len(c.k)):
            c.k[i][:, :, :self.len] = self.k[i][:, :, :self.len]
            c.v[i][:, :, :self.len] = self.v[i][:, :, :self.len]
        return c

    def select(self, idx):
        self.pad = self.pad[idx]
        for i in range(len(self.k)):
            self.k[i], self.v[i] = self.k[i][idx], self.v[i][idx]

    @torch.inference_mode()
    def forward(self, x):
        lm, (B, Q, _) = self.lm, x.shape
        s, e = self.len, self.len + Q
        idx = torch.arange(s, e)
        pos = torch.where(idx[None] < self.pre, idx[None], (idx[None] - self.pad[:, None]).clamp(min=self.pre))
        emb = None
        if lm.rope_emb is not None:
            cos, sin = lm.rope_emb(pos)
            emb = (cos[:, None], sin[:, None])
        keys = torch.arange(e)[None]
        valid = (keys < self.pre) | (keys >= self.pre + self.pad[:, None])            # B,e
        if Q == 1 and bool((self.pad == 0).all()):
            mask = None
        else:
            mask = (keys[None] <= idx[None, :, None]) & valid[:, None]
            mask = (mask | (keys[None] == idx[None, :, None]))[:, None]              # 填充位至少看到自己，避免 NaN
        for i, l in enumerate(lm.layers):
            a = l.self_attn
            r = x
            h = l.input_layernorm(x)
            q = a.q_proj(h).view(B, Q, a.num_heads, a.head_dim).transpose(1, 2)
            k = a.k_proj(h).view(B, Q, a.num_key_value_heads, a.head_dim).transpose(1, 2)
            v = a.v_proj(h).view(B, Q, a.num_key_value_heads, a.head_dim).transpose(1, 2)
            if emb is not None:
                q, k = _rope(q, k, *emb)
            self.k[i][:, :, s:e], self.v[i][:, :, s:e] = k, v
            K, V = self.k[i][:, :, :e], self.v[i][:, :, :e]
            g = a.num_heads // a.num_key_value_heads
            if g > 1:
                K, V = K.repeat_interleave(g, 1), V.repeat_interleave(g, 1)
            o = F.scaled_dot_product_attention(q, K, V, attn_mask=mask)
            o = a.o_proj(o.transpose(1, 2).reshape(B, Q, -1))
            sc = l.scale_depth / math.sqrt(l.num_hidden_layers) if l.use_mup else 1.0
            x = r + o * sc
            x = x + l.mlp(l.post_attention_layernorm(x)) * sc
        self.len = e
        return lm.norm(x)


def _rope(q, k, cos, sin):
    def rot(t):
        a, b = t.chunk(2, -1)
        return torch.cat((-b, a), -1)
    dq = q.dtype
    q, k = q.float(), k.float()
    return ((q * cos + rot(q) * sin).to(dq), (k * cos + rot(k) * sin).to(dq))


def _solve(cfm, mu, cond, steps, cfg, temperature):
    """欧拉求解器（CFG-Zero*），与官方实现等价。曾试过在后半程沿用引导差值来提速，音质评分明显下降，已放弃。"""
    est, b = cfm.estimator, mu.size(0)
    x = torch.randn((b, cfm.in_channels, cond.size(2)), dtype=mu.dtype) * temperature
    ts = torch.linspace(1, 0, steps + 1, dtype=mu.dtype)
    ts = ts + (torch.cos(torch.pi / 2 * ts) - 1 + ts)
    z2, mu2, c2 = torch.zeros(2 * b, dtype=mu.dtype), torch.cat((mu, torch.zeros_like(mu))), torch.cat((cond, cond))
    for i in range(1, steps):                                     # 第 0 步按 CFG-Zero* 置零
        t, dt = ts[i], ts[i] - ts[i + 1]
        v, u = est(torch.cat((x, x)), mu2, t.expand(2 * b), c2, z2).split(b)
        p, n = v.reshape(b, -1), u.reshape(b, -1)
        st = ((p * n).sum(1) / ((n ** 2).sum(1) + 1e-8)).view(b, 1, 1)
        x = x - dt * (u * st + cfg * (v - u * st))
    return x


def _embed(m, tok, ft, tm, am):
    fe = m.enc_to_lm_proj(getattr(m, "_feat_encoder_raw", m.feat_encoder)(ft))
    se = m.config.lm_config.scale_emb if m.config.lm_config.use_mup else 1.0
    return tm * m.base_lm.embed_tokens(tok) * se + am * fe, fe


def _run(m, base, res, tok, ft, tm, am):
    x, fe = _embed(m, tok, ft, tm, am)
    enc = base.forward(x)
    enc = m.fsq_layer(enc) * am + enc * tm
    return enc, res.forward(m.fusion_concat_proj(torch.cat((enc, am * fe), -1)))


@torch.inference_mode()
def make_prefix(m, ref_feat):
    """参考音色前缀只需计算一次，所有批次共享。"""
    dt = m._dtype()
    tok, ft, tm, am = m._make_ref_prefix(ref_feat, torch.device("cpu"))
    n = len(tok)
    base, res = LMCache(m.base_lm, n), LMCache(m.residual_lm, n)
    _run(m, base, res, tok[None], ft[None].to(dt), tm[None, :, None], am[None, :, None])
    return base, res


@torch.inference_mode()
def synth_batch(m, items, prefix, steps=8, cfg=2.0, seed=0, temperature=1.0, max_ratio=6.0, extra_patches=0, prompt=None):
    """items: 文本列表（可带 "(风格描述)" 前缀）。返回波形列表，以及是否正常停止的标记。

    prompt=(文字, 特征): 续写模式。每一句都当作从同一段固定录音接着说下去，音色、音高、语气因此保持一致。
    """
    torch.manual_seed(seed)
    P, D, dt = m.patch_size, m.audio_vae.latent_dim, m._dtype()
    pt, pf0 = prompt or ("", torch.zeros(0, P, D))
    L = len(pf0)
    ids = [list(m.text_tokenizer(pt + t)) + [m.audio_start_token] for t in items]
    B, T = len(ids), max(map(len, ids))
    pad = torch.tensor([T - len(i) for i in ids])
    tok = torch.tensor([[0] * (T - len(i)) + i for i in ids], dtype=torch.int32)
    caps = torch.tensor([int(len(m.text_tokenizer(t.split(")", 1)[1] if t.startswith("(") else t)) * max_ratio + 10) + extra_patches
                         for t in items])
    maxlen = int(caps.max())
    n0 = prefix[0].len
    base, res = (c.expand(pad, n0 + T + L + maxlen + 1) for c in prefix)
    tok = F.pad(tok, (0, L))
    ft = torch.cat((torch.zeros(B, T, P, D, dtype=dt), pf0.to(dt)[None].expand(B, -1, -1, -1)), 1)
    tm = (torch.arange(T + L) < T).int()[None, :, None].expand(B, -1, -1)
    enc, r = _run(m, base, res, tok, ft, tm, 1 - tm)
    lh, rh, cond = enc[:, -1], r[:, -1], ft[:, -1]
    alive = torch.arange(B)
    lat, ok = [[] for _ in range(B)], [True] * B
    for i in range(maxlen):
        mu = torch.cat((m.lm_to_dit_proj(lh), m.res_to_dit_proj(rh)), -1)
        pf = _solve(m.feat_decoder, mu, cond.transpose(1, 2).contiguous(), steps, cfg, temperature).transpose(1, 2)
        for j, b in enumerate(alive.tolist()):
            lat[b].append(pf[j])
        stop = (m.stop_head(m.stop_actn(m.stop_proj(lh))).argmax(-1) == 1) & (i > 2)
        full = (i + 1 >= caps[alive]) & ~stop
        for j in full.nonzero().flatten().tolist():
            ok[int(alive[j])] = False
        keep = (~(stop | full)).nonzero().flatten()
        if not len(keep):
            break
        if len(keep) < len(alive):                         # 说完的句子立刻移出批次
            alive, lh, pf = alive[keep], lh[keep], pf[keep]
            base.select(keep)
            res.select(keep)
        cond = pf
        ce = m.enc_to_lm_proj(m.feat_encoder(pf.unsqueeze(1)))
        lh = m.fsq_layer(base.forward(ce)[:, 0])
        rh = res.forward(m.fusion_concat_proj(torch.cat((lh, ce[:, 0]), -1)).unsqueeze(1))[:, 0]
    wavs, c = [], min(L, 3)                                       # 解码时带上前文的最后几帧，开头才不会有接缝
    for z in lat:
        z = torch.cat((pf0[L - c:].to(dt), torch.stack(z))).reshape(1, (c + len(z)) * P, D).transpose(1, 2).float()
        w = m.audio_vae.decode(z).squeeze().float().cpu().numpy()
        wavs.append(w[len(w) * c // (z.size(2) // P):])
    return wavs, ok


@torch.inference_mode()
def encode_prompt(m, path):
    """编码续写用的前文录音。"""
    return m._encode_wav(path, padding_mode="left").clone()


@torch.inference_mode()
def encode_ref(m, path):
    """编码参考音色，并释放官方实现预分配的 8192 长度静态缓存。"""
    m.base_lm.kv_cache = m.residual_lm.kv_cache = None
    return m._encode_wav(path).clone()
