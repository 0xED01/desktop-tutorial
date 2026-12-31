"""《观息》场景画：全部由代码绘制的分层山水，用于首页、播放页背景与课程封面。

每个场景由天空、光源、云、远近山脊、水面与点景组成；同一场景换一个种子，就是一张构图不同的封面。
用法: python render.py            生成全部背景与封面到 assets
      python render.py --sheet x.jpg 只生成一张总览图供检查
"""
import argparse, os, sys, zlib
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path.insert(0, f"{ROOT}/tools")


def C(h):
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], np.float32) / 255


def up(g, w, h):
    return np.asarray(Image.fromarray(g.astype(np.float32), "F").resize((w, h), Image.BICUBIC))


class Scene:
    def __init__(s, w, h, seed):
        s.w, s.h, s.r = w, h, np.random.default_rng(seed)
        s.y, s.x = np.mgrid[0:h, 0:w].astype(np.float32)
        s.y /= h
        s.x /= w
        s.asp = w / h
        s.im = np.zeros((h, w, 3), np.float32)

    def fbm(s, sx, sy, octv=4, gain=.5):
        o, a, t = 0, 1, 0
        for i in range(octv):
            g = s.r.standard_normal((max(4, int(sy * 2 ** i) + 3), max(4, int(sx * 2 ** i) + 3)))
            o, t, a = o + a * up(g, s.w, s.h), t + a, a * gain
        return o / t

    def line(s, freq, octv=6, gain=.5):
        o, a, t = np.zeros(s.w), 1, 0
        for i in range(octv):
            n = int(freq * 2 ** i) + 4
            g = s.r.standard_normal(n)
            x = np.linspace(0, freq * 2 ** i, s.w) + 1
            j = x.astype(int)
            u = x - j
            u = u * u * (3 - 2 * u)
            o += a * (g[np.minimum(j, n - 1)] * (1 - u) + g[np.minimum(j + 1, n - 1)] * u)
            t, a = t + a, a * gain
        return o / t

    def mix(s, col, m):
        s.im += (col - s.im) * m[..., None]

    def sky(s, *stops):
        ps = [p for p, _ in stops]
        cs = np.array([C(c) for _, c in stops])
        warp = s.y + s.fbm(1.2, 2, 2) * .025
        s.im = np.stack([np.interp(warp, ps, cs[:, i]) for i in range(3)], -1).astype(np.float32)

    def dist(s, x, y):
        return np.sqrt(((s.x - x) * s.asp) ** 2 + (s.y - y) ** 2)

    def glow(s, x, y, r, col, k, p=1.6):
        # 滤色叠加：亮部自然收敛，不会过曝成一片白
        g = C(col) * (k * 1.5 * np.exp(-(s.dist(x, y) / r) ** p))[..., None]
        s.im = np.maximum(s.im, 1 - (1 - np.minimum(s.im, 1)) * (1 - np.minimum(g, 1)))

    def disc(s, x, y, r, col, soft=.0022, k=1.0):
        s.mix(C(col), k * np.clip((r - s.dist(x, y)) / soft, 0, 1))

    def moon(s, x, y, r, col="f1ead6"):
        s.glow(x, y, r * 6, col, .16, 1.1)
        s.glow(x, y, r * 2.2, col, .22, 1.4)
        tex = s.fbm(14 / s.asp * s.asp, 14, 4) * .06
        m = np.clip((r - s.dist(x, y)) / .002, 0, 1)
        s.im += (C(col) * (1 - np.clip(tex, -.02, .1)[..., None] * 1.6) - s.im) * m[..., None]

    def stars(s, n, top=.62, k=.9):
        L = np.zeros((s.h, s.w), np.float32)
        q = s.w / 1080
        for _ in range(int(n)):
            x, y = s.r.integers(1, s.w - 2), int(s.r.beta(1, 1.7) * top * s.h) + 1
            b = s.r.pareto(2.6) * .22 + .1
            L[y, x] += min(b, 1)
            if b > .55:
                L[y - 1:y + 2, x - 1:x + 2] += .22 * min(b, 1)
        L = np.asarray(Image.fromarray((np.clip(L, 0, 1) * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(.75 * q + .15)), np.float32) / 255 * (2.1 * q + .7)
        s.im += C("dfe6f5") * (np.clip(L, 0, 1) * k)[..., None]

    def milky(s, col, k):
        d = (s.y - .30) + (s.x - .5) * .55 + s.fbm(2, 3, 4) * .10
        band = np.exp(-(d / .12) ** 2) * np.clip(.6 + s.fbm(5, 9, 5) * 1.1, 0, 1.4)
        s.im += C(col) * (band * k)[..., None]

    def clouds(s, y0, y1, col, k, sx=1.6, sy=7, cut=.0, soft=.55):
        n = s.fbm(sx, sy, 6, .55)
        m = np.clip((n - cut) / soft, 0, 1) ** 1.3
        env = np.exp(-(((s.y - (y0 + y1) / 2) / ((y1 - y0) / 2 + 1e-6)) ** 2) * 1.2)
        s.mix(C(col), np.clip(m * env * k, 0, 1))

    def mist(s, y, th, col, k):
        n = np.clip(.75 + s.fbm(1.6, 8, 4) * .8, 0, 1.5)
        s.mix(C(col), np.clip(k * n * np.exp(-((s.y - y) / th) ** 2), 0, 1))

    def ridge(s, base, amp, col, haze, freq=1.4, fall=.16, kind="mt", tree=.03, dens=60, k=1.0):
        """山脊：轮廓由分形噪声生成，自峰顶向下渐入雾色。"""
        if kind == "mt":
            n = s.line(freq, 8, .47)
            n = n * .75 + (1 - np.abs(s.line(freq * 1.4, 7, .5)) * 1.6) * .4
        else:
            n = s.line(freq * .8, 3 if kind == "hill" else 5, .38)
        top = base - amp * (n - n.mean())
        base_top = top.astype(np.float32)[None]
        if kind == "tree":
            dens = int(dens * 1.7)
            xs = np.arange(s.w) / s.w
            prof = np.zeros(s.w)
            for _ in range(dens):
                cx, hh = s.r.uniform(-.02, 1.02), tree * s.r.uniform(.45, 1.15)
                wd = hh * s.r.uniform(.11, .17) / s.asp
                u = np.abs(xs - cx) / wd
                step = 1 - u + .11 * np.abs(((u * 6.5 + s.r.uniform(0, 1)) % 1) - .5) * (u < 1)
                prof = np.maximum(prof, hh * np.clip(step, 0, 1.05))
            top = top - prof - np.abs(s.line(90, 2)) * tree * .06
        d = s.y - top.astype(np.float32)[None]
        m = np.clip(d * s.h * .9 + .5, 0, 1) * k
        g = np.clip((s.y - base_top + (tree * .5 if kind == "tree" else 0)) / (fall + (tree * .5 if kind == "tree" else 0)), 0, 1) ** (1.3 if kind == "tree" else .8)
        shade = C(col) * (1 - g[..., None]) + C(haze) * g[..., None]
        if kind == "mt":
            shade = shade * (1 + np.clip(s.fbm(9, 16, 4), -1, 1)[..., None] * .045)
        s.im += (shade - s.im) * m[..., None]
        return top

    def water(s, y0, col, k=.45, glint=None, rip=1.0):
        """水面：翻转上方画面作倒影，并按远近施加横向波纹位移。"""
        H = int(y0 * s.h)
        n = s.h - H
        depth = np.linspace(0, 1, n) ** .8
        src = np.clip(H - 1 - (np.arange(n) * (H / max(n, 1)) * .72).astype(int), 0, H - 1)
        refl = s.im[src]
        nz = np.asarray(Image.fromarray(s.r.standard_normal((max(8, int(n / 5)), 7)).astype(np.float32), "F").resize((s.w, n), Image.BICUBIC))
        off = nz * (2 + 26 * depth[:, None]) * s.w / 1080 * rip
        xi = np.clip(np.arange(s.w)[None] + off, 0, s.w - 1).astype(int)
        refl = refl[np.arange(n)[:, None], xi]
        refl = np.asarray(Image.fromarray((np.clip(refl, 0, 1) * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2.2 * s.w / 1080)), np.float32) / 255
        c = refl * (1 - k) + C(col) * k
        c *= (1 - .22 * depth)[:, None, None]
        c += (nz * .018 * (.3 + depth[:, None]))[..., None]
        if glint:
            gx, gc, gk = glint
            sp = np.clip(nz * .9 + np.asarray(Image.fromarray(s.r.standard_normal((max(8, n // 3), 40)).astype(np.float32), "F").resize((s.w, n), Image.BICUBIC)) * .7 - .35, 0, 1.4)
            col_w = np.exp(-((s.x[H:] - gx) / (.03 + .13 * depth[:, None])) ** 2)
            c += C(gc) * (sp * col_w * gk)[..., None]
        s.im[H:] = c
        s.mix(C("ffffff") * .5 + s.im[H - 2].mean(0) * .5, .35 * np.exp(-(np.abs(s.y - y0) / .0025) ** 2))

    def rain(s, n, col="dfe8ee", k=.16, slant=.05):
        q = s.w / 1080
        L = Image.new("L", (s.w, s.h))
        d = ImageDraw.Draw(L)
        for _ in range(int(n)):
            x, y, l = s.r.uniform(-.05, 1.05) * s.w, s.r.uniform(-.05, 1) * s.h, s.r.uniform(.018, .06) * s.h
            d.line((x, y, x - l * slant, y + l), fill=int(s.r.uniform(60, 255)), width=max(1, round(1.5 * q)))
        L = np.asarray(L.filter(ImageFilter.GaussianBlur(.9 * q)), np.float32) / 255
        s.mix(C(col), L * k)

    def flakes(s, n, col="ffffff", k=.8, big=5, y0=0, y1=1.0):
        q = s.w / 1080
        for lay in range(3):
            L = Image.new("L", (s.w, s.h))
            d = ImageDraw.Draw(L)
            for _ in range(int(n / 3)):
                r = s.r.uniform(.6, 1.2) * big * q * (.35 + lay * .4)
                x, y = s.r.uniform(0, 1) * s.w, s.r.uniform(y0, y1) * s.h
                d.ellipse((x - r, y - r, x + r, y + r), fill=int(s.r.uniform(90, 255)))
            L = np.asarray(L.filter(ImageFilter.GaussianBlur((.6 + lay * 1.5) * q)), np.float32) / 255
            s.mix(C(col), np.clip(L * k * (1 - lay * .22), 0, 1))

    def bamboo(s, n, col, haze, k, wide=.03, leaf=1.0):
        q = s.w / 1080
        img = Image.new("L", (s.w, s.h))
        nodes = Image.new("L", (s.w, s.h))
        d, e = ImageDraw.Draw(img), ImageDraw.Draw(nodes)
        for _ in range(n):
            x, w0, lean = s.r.uniform(-.05, 1.05) * s.w, wide * s.r.uniform(.55, 1.15) * s.w, s.r.uniform(-.05, .05) * s.w
            d.polygon([(x - w0 / 2, s.h), (x + w0 / 2, s.h), (x + lean + w0 * .42, 0), (x + lean - w0 * .42, 0)], fill=255)
            y = s.h * s.r.uniform(.9, 1)
            while y > 0:
                cx = x + lean * (1 - y / s.h)
                e.rounded_rectangle((cx - w0 * .56, y - 2.6 * q, cx + w0 * .56, y + 2.6 * q), radius=2 * q, fill=255)
                if s.r.random() < .55 * leaf:
                    sg = s.r.choice([-1, 1])
                    for j in range(s.r.integers(3, 7)):
                        a, l = s.r.uniform(.15, 1.15), s.r.uniform(60, 150) * q * (.6 + wide * 14)
                        bx, by = cx + sg * (w0 * .5 + j * 20 * q), y + j * 13 * q
                        ex, ey = bx + sg * np.cos(a) * l, by + np.sin(a) * l
                        nx, ny = -np.sin(a) * l * .07 * sg, np.cos(a) * l * .07
                        mx, my = bx + (ex - bx) * .4, by + (ey - by) * .4
                        d.polygon([(bx, by), (mx + nx, my + ny), (ex, ey), (mx - nx, my - ny)], fill=255)
                y -= s.h * s.r.uniform(.085, .125)
        m = np.asarray(img.filter(ImageFilter.GaussianBlur(.8 * q)), np.float32) / 255
        nd = np.asarray(nodes.filter(ImageFilter.GaussianBlur(1.2 * q)), np.float32) / 255
        g = np.clip(s.y * 1.1, 0, 1)[..., None]
        shade = C(col) * (1 - g * .6) + C(haze) * g * .6
        s.im += (shade - s.im) * (m * k)[..., None]
        s.im *= 1 - (nd * m * .22 * k)[..., None]

    def lanterns(s, n, y0, y1, big=.05):
        for _ in range(n):
            x, y, r = s.r.uniform(.12, .88), s.r.uniform(y0, y1), big * s.r.uniform(.35, 1)
            s.glow(x, y, r * 2.6, "e8a268", .42, 1.3)
            dx, dy = (s.x - x) * s.asp / r, (s.y - y) / (r * 1.2)
            m = np.clip((1 - (np.abs(dx) ** 2.6 + np.abs(dy) ** 2.6)) * r * 90, 0, 1)
            s.im += (C("f6c98f") * (1.02 - .25 * np.clip(np.abs(dx), 0, 1)[..., None] - .12 * np.clip(dy, -1, 1)[..., None]) - s.im) * (m * .95)[..., None]

    def bokeh(s, n, y0, y1, cols, r0=.008, r1=.035, k=.3):
        for _ in range(n):
            x, y, r = s.r.uniform(0, 1), s.r.uniform(y0, y1), s.r.uniform(r0, r1)
            m = np.clip((r - s.dist(x, y)) / (r * .22), 0, 1)
            s.im += C(cols[s.r.integers(len(cols))]) * (m * k * s.r.uniform(.3, 1))[..., None]

    def done(s, grain=.008, vig=.16, exp=1.0):
        im = s.im * exp
        small = Image.fromarray((np.clip(im, 0, 1) * 255).astype(np.uint8)).resize((max(8, s.w // 8), max(8, s.h // 8)), Image.BILINEAR)
        bl = np.asarray(small.filter(ImageFilter.GaussianBlur(s.w / 8 * .05)).resize((s.w, s.h), Image.BICUBIC), np.float32) / 255
        im = 1 - (1 - np.clip(im, 0, 1)) * (1 - bl * .13)                       # 柔光
        im = im * .985 - .012
        im *= (1 - vig * np.clip(s.dist(.5, .5) / .72, 0, 1) ** 2.2)[..., None]
        im += s.r.standard_normal((s.h, s.w, 1)).astype(np.float32) * grain
        return Image.fromarray((np.clip(im, 0, 1) * 255).astype(np.uint8))


def j(s, v, a=.06):
    return v + s.r.uniform(-a, a)


# ---------------------------------------------------------------- 场景
def dawn(s):
    lx, ly = j(s, .62, .2), j(s, .43, .03)
    s.sky((0, "8fa5b8"), (.22, "b9c3c8"), (.42, "ead9c3"), (.55, "f3dfc6"), (1, "e9d9c6"))
    s.glow(lx, ly, .30, "f4c79a", .24); s.glow(lx, ly, .09, "fff0d6", .35)
    s.clouds(.08, .4, "f7ebdc", .55, 1.3, 9, .1)
    s.disc(lx, ly, .024, "fff6e6", .004, .95)
    s.ridge(.52, .05, "b7b9b9", "e9dccb", 1.3); s.ridge(.60, .06, "94a19f", "e2d8c8", 1.6); s.ridge(.70, .06, "718680", "d3cfc0", 1.8, .18)
    s.mist(.74, .05, "efe5d6", .6); s.ridge(.84, .035, "4f675f", "8d9d90", 1.6, .22, "tree", .055, 90)


def morning_sky(s):
    s.sky((0, "7f9fb6"), (.35, "b6c8cd"), (.62, "e7dfcf"), (1, "efe4d2"))
    s.clouds(.1, .55, "f8f3ea", .8, 1.2, 6, -.05, .7); s.ridge(.80, .05, "93a9a5", "dfdccd", 1.3); s.ridge(.90, .04, "6f8a80", "a9b7a6", 1.4, .2, "hill")


def sky_(s):
    s.sky((0, "6f93b0"), (.4, "a5bfcb"), (.75, "dfe2d9"), (1, "ece4d6"))
    s.clouds(.05, .5, "fbf8f1", .9, 1.1, 5, -.02, .6); s.clouds(.45, .8, "f6efe4", .7, 1.4, 9, 0, .6)
    s.ridge(.90, .035, "8aa4a8", "cfd6cd", 1.2)


def forest(s):
    s.sky((0, "a9bfb6"), (.4, "d5dcc9"), (1, "c9d3bd"))
    s.glow(j(s, .5, .3), .1, .5, "f7efcf", .3)
    s.ridge(.42, .05, "a3b7a6", "ccd6c2", 1.4, .2, "tree", .07, 70); s.ridge(.55, .05, "7f9a86", "b9c8b0", 1.5, .2, "tree", .11, 60)
    s.mist(.60, .06, "dfe5d3", .65); s.ridge(.72, .05, "597763", "93a98f", 1.5, .22, "tree", .17, 42)
    s.mist(.78, .05, "cdd8c2", .45); s.ridge(.92, .04, "34503f", "4d6a53", 1.4, .2, "tree", .26, 26)


def mountain(s):
    s.sky((0, "7a9bab"), (.35, "b3c8c9"), (.6, "e0e3d6"), (1, "dbe0d2"))
    s.clouds(.1, .4, "f3f4ec", .6, 1.4, 7, .05)
    s.ridge(.45, .09, "9db2b7", "d6ddd4", 1.5, .2); s.ridge(.56, .09, "7c9998", "c3d0c5", 1.8, .2); s.mist(.60, .05, "e6eae0", .6)
    s.ridge(.70, .07, "5d7f74", "a3b8a5", 1.8, .2); s.ridge(.86, .05, "3f6152", "6c8a72", 1.5, .2, "tree", .06, 90)


def river(s):
    s.sky((0, "8dabb5"), (.3, "c6d5d2"), (.5, "e9e5d5"), (1, "e9e5d5"))
    lx = j(s, .5, .25); s.glow(lx, .38, .3, "f6e3c0", .22)
    s.ridge(.44, .07, "a3b8b8", "dee1d5", 1.5); s.ridge(.52, .06, "7d9a94", "c4d1c4", 1.7); s.ridge(.58, .035, "587a6c", "9db29f", 1.5, .12, "tree", .05, 100)
    s.water(.60, "a9bfbd", .42, (lx, "fff3da", .25)); s.mist(.605, .02, "eef0e6", .6)


def water(s):
    lx = j(s, .5, .2)
    s.sky((0, "a7bcc6"), (.45, "e3ddd2"), (1, "e3ddd2")); s.glow(lx, .40, .26, "f8dfbf", .28); s.disc(lx, .36, .022, "fffaf0", .004)
    s.ridge(.465, .02, "a2b3b7", "d5d6ce", 1.4, .06); s.water(.47, "9fb5bd", .38, (lx, "fff1d9", .5), 1.3)


def sea(s):
    lx = j(s, .5, .3)
    s.sky((0, "7d9fb4"), (.3, "b9ccd0"), (.46, "ece3d3"), (1, "ece3d3")); s.clouds(.08, .4, "f8f4ec", .7, 1.3, 9, .05)
    s.water(.46, "6f97a4", .55, (lx, "fff6e2", .45), 1.8)
    for y, k in ((.70, .28), (.80, .4), (.90, .6)):
        n = s.line(1.4, 5) * .018; d = s.y - (y + n)[None].astype(np.float32)
        s.mix(C("f4f1e8"), k * np.exp(-(d / .006) ** 2) * np.clip(.6 + s.fbm(10, 30, 3), 0, 1.2)); s.mix(C("dfe6e0"), .25 * k * np.exp(-np.clip(d, 0, 1) / .03) * (d > 0))


def bamboo(s):
    s.sky((0, "c9d6bd"), (.5, "dfe5cd"), (1, "b9caa9")); s.glow(j(s, .5, .25), .28, .42, "fbf6da", .3)
    s.bamboo(16, "a9bd9a", "c5d2b4", .75, .02); s.mist(.7, .25, "dbe4ca", .4)
    s.bamboo(8, "7d9a72", "9db38c", .9, .032); s.bamboo(3, "4e6e4b", "64845c", .95, .055, .8)


def mist(s):
    s.sky((0, "9fb0ba"), (.4, "cdd3d3"), (1, "dcdcd6")); s.glow(j(s, .5, .3), .3, .35, "f4ede0", .18)
    for y, c in ((.42, "b3bfc3"), (.54, "9cadb0"), (.67, "839897"), (.81, "687f7d")):
        s.ridge(y, .06, c, "d5d8d3", 1.5, .15); s.mist(y + .085, .05, "e2e3de", .75)


def garden(s):
    s.sky((0, "b7c8b4"), (.45, "e7e6d2"), (1, "d5dcc0")); s.glow(.3, .15, .5, "fbf0d0", .28)
    s.bokeh(40, .1, .7, ["f7eccb", "d6e2bf", "f0d8c0"], .012, .05, .13)
    s.ridge(.72, .035, "9db38f", "c0ceac", 1.2, .16, "hill"); s.ridge(.84, .035, "73906b", "93ab82", 1.3, .2, "hill"); grass(s, .93, "4d6d4c")
    s.flakes(46, "f3d9c4", .85, 9, .84, .97); s.flakes(26, "f6efd8", .9, 8, .85, .97)


def grass(s, y, col, h=.10, n=420, k=1.0):
    q = s.w / 1080
    L = Image.new("L", (s.w, s.h)); d = ImageDraw.Draw(L)
    for _ in range(n):
        x, hh, b = s.r.uniform(-.02, 1.02) * s.w, h * s.r.uniform(.3, 1) * s.h, s.r.normal(0, .035) * s.w
        yb = (y + .08) * s.h
        pts = [(x + b * t * t, yb - hh * t) for t in np.linspace(0, 1, 7)]
        w = [(1 - t) * 3.6 * q + .6 for t in np.linspace(0, 1, 7)]
        d.polygon([(p[0] - a, p[1]) for p, a in zip(pts, w)] + [(p[0] + a, p[1]) for p, a in zip(pts[::-1], w[::-1])], fill=255)
    d.rectangle((0, min((y + .075) * s.h, s.h), s.w, s.h), fill=255)
    s.mix(C(col), np.asarray(L.filter(ImageFilter.GaussianBlur(.8 * q)), np.float32) / 255 * k)


def hill(s):
    s.sky((0, "8fb0bd"), (.4, "cfdcd5"), (.65, "efe8d6"), (1, "efe8d6")); s.clouds(.08, .45, "faf7ef", .75, 1.2, 6)
    s.ridge(.60, .05, "adc0b0", "dbe0cc", 1.1, .2, "hill"); s.ridge(.70, .05, "8ea98d", "c0cda9", 1.2, .2, "hill"); s.ridge(.82, .05, "6d8d6c", "9ab086", 1.1, .25, "hill"); grass(s, .95, "4a6b4c", .07)


def path(s):
    s.sky((0, "9db7b6"), (.35, "d6decf"), (.6, "ece6d2"), (1, "ece6d2")); s.glow(j(s, .5, .2), .34, .4, "f8e9c6", .2); s.clouds(.08, .4, "f7f5ec", .6, 1.2, 7)
    s.ridge(.48, .05, "a9bdb0", "d8decb", 1.4); s.ridge(.57, .03, "82a08a", "b7c6a8", 1.3, .14, "tree", .06, 80); s.ridge(.63, .02, "93ae85", "8aa87b", 1.0, .5, "hill")
    y = np.clip((s.y - .645) / .355, 0, 1); ph = s.r.uniform(0, 6)
    cx = .5 + .17 * np.sin(y ** .6 * 6 + ph) * (1 - y * .55)
    m = np.clip((.006 + .17 * y ** 1.5 - np.abs(s.x - cx)) / (.004 + .02 * y), 0, 1) * (s.y > .645)
    s.mix(C("e3dbc2"), m * .85); s.mix(C("55734f"), .35 * y * (1 - m)); grass(s, .99, "3f5f45", .07, 160)


def city(s):
    s.sky((0, "56667f"), (.4, "96929f"), (.62, "d6ae97"), (1, "cfae9c")); s.clouds(.1, .5, "c9b3ad", .5, 1.4, 9)
    for y, c, hz_, n in ((.66, "8b8795", "b7a3a2", 26), (.74, "5f6479", "8f8791", 18), (.84, "3b4359", "565a6d", 12)):
        top = np.full(s.w, 1.0); b = np.zeros((s.h, s.w), np.float32)
        for _ in range(n):
            x, w, h = s.r.uniform(-.05, 1), s.r.uniform(.05, .13), s.r.uniform(.03, .17)
            top[int(max(0, x) * s.w):int(min(1, x + w) * s.w)] = np.minimum(top[int(max(0, x) * s.w):int(min(1, x + w) * s.w)], y - h)
        d = s.y - np.minimum(top, y + .02)[None].astype(np.float32); m = np.clip(d * s.h, 0, 1); g = np.clip(d / .25, 0, 1)[..., None]
        s.im += ((C(c) * (1 - g) + C(hz_) * g) - s.im) * m[..., None]
        gx, gy = int(150), int(150 / s.asp * .55); L = (s.r.random((gy, gx)) > .955).astype(np.uint8) * 255
        L = np.asarray(Image.fromarray(L).resize((s.w, s.h), Image.NEAREST), np.float32) / 255
        s.mix(C("f5cf97"), L * m * (d > .012) * (d < .3) * .5)
    s.mist(.98, .08, "4a4f63", .5)


def dusk(s):
    lx = j(s, .5, .25)
    s.sky((0, "5f6d88"), (.25, "9a90a2"), (.45, "d9a78c"), (.56, "ecc4a0"), (1, "e6c3a5")); s.glow(lx, .5, .32, "f0a878", .22)
    s.clouds(.08, .46, "e3b7a2", .6, 1.2, 9, .02)
    s.ridge(.57, .05, "a78f98", "deb9a5", 1.4); s.ridge(.66, .06, "7d7488", "bf9f9b", 1.7); s.ridge(.76, .055, "585a72", "8f8290", 1.7); s.ridge(.90, .04, "343d55", "4c5068", 1.4, .2, "tree", .06, 80)


def sunset(s):
    lx, ly = j(s, .5, .22), j(s, .47, .02)
    s.sky((0, "6e7a94"), (.22, "ae9aa4"), (.42, "e4a982"), (.54, "f2c89c"), (1, "efc9a4")); s.glow(lx, ly, .3, "f2a06c", .26); s.glow(lx, ly, .1, "ffe3b5", .3)
    s.clouds(.06, .42, "eab79c", .7, 1.1, 10, .0); s.disc(lx, ly, .036, "ffe9c8", .003, .96)
    s.ridge(.56, .03, "b88f8c", "e8bb9d", 1.3, .1); s.ridge(.63, .035, "8b7484", "c79c94", 1.5, .12); s.water(.68, "a98790", .4, (lx, "ffdcae", .6)); s.ridge(.97, .03, "3b3c52", "3b3c52", 1.2, .2, "hill")


def night(s):
    s.sky((0, "0d1526"), (.45, "1c2a44"), (.72, "3a4a66"), (1, "3a4a66")); s.milky("7d8fb8", .16); s.stars(900); s.moon(j(s, .74, .06), j(s, .31, .03), .028)
    s.ridge(.70, .06, "2c3b56", "3b4c69", 1.4); s.ridge(.80, .055, "1d2a42", "2b3a55", 1.7); s.ridge(.92, .035, "0f1829", "152036", 1.4, .2, "tree", .055, 90)


def moon(s):
    x, y = j(s, .5, .16), j(s, .27, .03)
    s.sky((0, "111b30"), (.5, "2c3c59"), (.75, "4b5b76"), (1, "4b5b76")); s.stars(420, .5, .6); s.moon(x, y, .062); s.clouds(.24, .5, "8391a8", .45, 1.2, 10, .12)
    s.ridge(.66, .05, "33435f", "4d5e79", 1.4); s.ridge(.735, .03, "1f2c45", "2f3e58", 1.5, .08); s.water(.75, "26354f", .4, (x, "e8e2cf", .45))


def night_cloud(s):
    s.sky((0, "121b30"), (.5, "25334f"), (1, "44536f")); s.stars(500, .5, .7); s.moon(j(s, .35, .15), .17, .024)
    s.clouds(.3, .75, "6f7f9c", .8, 1.0, 6, -.05, .7); s.clouds(.55, .95, "8b98b1", .7, 1.2, 7, -.05, .7); s.ridge(.95, .03, "1c2740", "1c2740", 1.3)


def night_rain(s):
    s.sky((0, "18222f"), (.5, "2e3d4d"), (1, "42525f")); s.clouds(.02, .4, "4d5d6c", .6, 1.1, 5, -.1)
    s.ridge(.55, .05, "3a4b59", "4a5b68", 1.4, .2, "tree", .08, 60); s.ridge(.70, .05, "28384a", "3a4b5a", 1.5, .2, "tree", .13, 45); s.mist(.75, .06, "5a6b77", .4)
    s.ridge(.90, .04, "142029", "1e2c37", 1.4, .2, "tree", .2, 30); s.rain(620, k=.24)


def sea_night(s):
    x = j(s, .6, .2)
    s.sky((0, "0f182b"), (.3, "20304c"), (.48, "46587a"), (1, "46587a")); s.stars(600, .42, .75); s.moon(x, .19, .03); s.clouds(.25, .47, "6d7d9b", .4, 1.3, 12, .1)
    s.water(.48, "1b2c47", .5, (x, "dcd8c8", .55), 1.7)


def snow(s):
    s.sky((0, "3a475c"), (.45, "6b7a8f"), (.7, "a5b0bc"), (1, "b4bdc6")); s.clouds(.05, .5, "8c99a9", .5, 1.2, 6)
    s.ridge(.56, .07, "8693a4", "b3bcc6", 1.6); s.ridge(.68, .045, "6d7c8e", "a9b4bf", 1.5, .16, "tree", .07, 60); s.ridge(.80, .04, "cfd6dc", "dfe3e6", 1.1, .2, "hill"); s.ridge(.845, .02, "5b6a79", "c3ccd3", 1.4, .03, "tree", .09, 12)
    s.ridge(.92, .035, "dfe4e8", "eceef0", 1.0, .2, "hill"); s.flakes(420, big=5, k=.75)


def lantern(s):
    s.sky((0, "141c30"), (.5, "2a3550"), (.8, "5a5468"), (1, "5a5468")); s.stars(420, .5, .6)
    s.ridge(.70, .05, "303b55", "4c4f66", 1.4); s.ridge(.76, .03, "202a42", "363e57", 1.5, .08); s.lanterns(9, .14, .62, .034); s.water(.79, "283349", .35, None, 1.2)


def fire(s):
    x = j(s, .5, .1)
    s.sky((0, "161a2a"), (.5, "2a2634"), (1, "3a2a30")); s.stars(350, .45, .5); s.ridge(.66, .05, "231f2d", "2f2630", 1.4, .2, "tree", .15, 40)
    s.glow(x, .80, .34, "d9824e", .42, 1.2); s.glow(x, .81, .11, "f2b071", .5, 1.4); s.ridge(.86, .012, "1a1620", "2a1f25", 1.1, .2, "hill")
    for i in range(9):
        fx, fh, fw = x + s.r.normal(0, .035), s.r.uniform(.05, .13), s.r.uniform(.012, .026)
        t = np.clip((.86 - s.y) / fh, 0, 1); sway = np.sin(t * 5 + i) * .010 * t
        m = np.clip((fw * np.clip(np.sin(np.pi * np.clip(t, 0, 1) ** .55), 0, 1) ** .9 * (1 - t * .55) - np.abs(s.x - fx - sway)) / .008, 0, 1) * (s.y < .86)
        s.mix(C(["f0a45e", "f7c784", "fbe3b4"][i % 3]), m * [.5, .55, .6][i % 3])
    s.flakes(70, "f4b678", .7, 3, .3, .85)


SCENES = dict(dawn=dawn, water=water, river=river, bamboo=bamboo, mist=mist, sea=sea, garden=garden, forest=forest, dusk=dusk, mountain=mountain,
              night=night, night_rain=night_rain, night_cloud=night_cloud, hill=hill, moon=moon, lantern=lantern, fire=fire, sky=sky_, sunset=sunset,
              sea_night=sea_night, snow=snow, city=city, path=path, morning=morning_sky)


def render(name, seed, w, h, grain=.008):
    s = Scene(w, h, seed)
    SCENES[name](s)
    return s.done(grain)


def seed_of(t):
    return zlib.crc32(t.encode()) % 100000


def one(job):
    name, seed, w, h, out, q = job
    render(name, seed, w, h).save(out, quality=q, method=5)
    return out


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--sheet", default="")
    ap.add_argument("--jobs", type=int, default=2)
    a = ap.parse_args()
    if a.sheet:
        W, H = 180, 390
        S = Image.new("RGB", (W * 12, H * 2))
        for i, k in enumerate(SCENES):
            S.paste(render(k, seed_of(k), W * 2, H * 2).resize((W, H), Image.LANCZOS), (i % 12 * W, i // 12 * H))
        S.save(a.sheet, quality=90)
    else:
        from multiprocessing import Pool
        from content_parser import parse
        A = f"{ROOT}/app/src/main/assets"
        os.makedirs(f"{A}/scenes", exist_ok=True); os.makedirs(f"{A}/covers", exist_ok=True)
        jobs = [(k, seed_of(k), 1080, 2340, f"{A}/scenes/{k}.webp", 80) for k in SCENES]
        for c in parse():
            k = c["meta"]["cover"]
            jobs.append((k, seed_of(c["id"] + c["title"]), 720, 900, f"{A}/covers/{c['id']}.webp", 80))
        jobs.append(("mist", 5, 512, 512, f"{A}/covers/default.webp", 80))
        with Pool(a.jobs) as P:
            for n, o in enumerate(P.imap_unordered(one, jobs), 1):
                if n % 20 == 0 or n == len(jobs):
                    print(n, "/", len(jobs), flush=True)
