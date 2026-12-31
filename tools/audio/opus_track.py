"""人声轨编码。

libopus 在人声之后会停留在 SILK 模式，数字静默也要占约 12 kbps；冥想音轨八成以上是静默，这部分很浪费。
这里先正常编码，再把"前后都是纯静默"的数据包替换为 CELT 静默包（约 1.4 kbps）。含人声的数据包一个字节都不改。
"""
import struct, subprocess
import numpy as np

SR, FRAME, PRE = 48000, 2880, 312


def _crc_table():
    t = []
    for i in range(256):
        r = i << 24
        for _ in range(8):
            r = ((r << 1) ^ 0x04C11DB7) & 0xFFFFFFFF if r & 0x80000000 else (r << 1) & 0xFFFFFFFF
        t.append(r)
    return t


_T = _crc_table()


def crc(b):
    r = 0
    for x in b:
        r = ((r << 8) & 0xFFFFFFFF) ^ _T[(r >> 24) ^ x]
    return r


def packets(b):
    """返回 (数据包列表, 末尾 granule)。"""
    out, cur, i, gran = [], b"", 0, 0
    while i < len(b):
        assert b[i:i + 4] == b"OggS"
        g = struct.unpack_from("<q", b, i + 6)[0]
        n = b[i + 26]
        lace = b[i + 27:i + 27 + n]
        j = i + 27 + n
        for L in lace:
            cur += b[j:j + L]
            j += L
            if L < 255:
                out.append(cur)
                cur = b""
        if g >= 0:
            gran = g
        i = j
    return out, gran


def mux(pk, total):
    """重新封装。约每 1 秒一页，便于拖动定位。"""
    pages, serial = [], 0x47584F50

    def page(ps, g, flag):
        lace = b"".join(bytes([255] * (len(p) // 255) + [len(p) % 255]) for p in ps)
        h = bytearray(b"OggS" + struct.pack("<BBqIIIB", 0, flag, g, serial, len(pages), 0, len(lace)) + lace)
        body = b"".join(ps)
        struct.pack_into("<I", h, 22, crc(bytes(h) + body))
        pages.append(bytes(h) + body)

    page([pk[0]], 0, 2)
    page([pk[1]], 0, 0)
    audio, buf, seg, g = pk[2:], [], 0, 0
    for i, p in enumerate(audio):
        need = len(p) // 255 + 1
        if buf and (len(buf) >= 17 or seg + need > 255):
            page(buf, g, 0)
            buf, seg = [], 0
        buf.append(p)
        seg += need
        g += FRAME
    page(buf, total, 4)
    return b"".join(pages)


def _ffmpeg(pcm, rate, app="audio"):
    p = subprocess.run(["ffmpeg", "-v", "error", "-f", "s16le", "-ar", str(SR), "-ac", "1", "-i", "-", "-c:a", "libopus", "-b:a", rate, "-vbr", "on",
                        "-frame_duration", "60", "-application", app, "-map_metadata", "-1", "-fflags", "+bitexact", "-f", "opus", "-"], input=pcm.tobytes(), capture_output=True)
    assert p.returncode == 0, p.stderr
    return p.stdout


_SIL = None


def encode(pcm, path, rate="28k"):
    global _SIL
    if _SIL is None:
        _SIL = packets(_ffmpeg(np.zeros(SR, np.int16), "28k"))[0][8]
    pk, total = packets(_ffmpeg(pcm, rate))
    # 每个样点之前的非零样点数，用来 O(1) 判断一段是否全零
    nz = np.concatenate([[0], np.cumsum(pcm != 0)])
    N, swapped = len(pcm), 0
    for i in range(2, len(pk) - 1):
        k = i - 2
        s = max(0, k * FRAME - PRE - 7200)                   # 人声之后保留 150 ms 原始数据包
        e = min(N, (k + 1) * FRAME - PRE + 7200)             # 人声之前同样保留 150 ms，让解码器先就位
        if e > s and nz[e] == nz[s] and k > 0:
            pk[i] = _SIL
            swapped += 1
    with open(path, "wb") as f:
        f.write(mux(pk, total))
    return swapped, len(pk) - 2
