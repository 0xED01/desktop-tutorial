"""把思源宋体裁剪为应用实际用到的字，体积从 24MB 降到几百 KB。未收录的字由系统字体自动补上。
用法: python make_font.py <NotoSerifSC-Regular.ttf> <NotoSerifSC-Medium.ttf>"""
import glob, os, subprocess, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
text = "".join(open(f, encoding="utf-8").read() for p in ("app/src/main/java/**/*.kt", "content/**/*.txt", "content/*.txt", "tools/voice/voices.json", "app/src/main/assets/sounds.json")
               for f in glob.glob(f"{ROOT}/{p}", recursive=True))
# 昵称常用字也收进来
text += "".join(chr(c) for c in range(32, 127)) + "小阿子宝晨雨雪林海风星月云安宁静心明雅文思佳欣怡婷丽芳娜敏洁琳玲娟燕霞莉萍红梅兰竹菊一二三四五六七八九十百千∞·–—“”‘’…，。、；：？！（）《》"
chars = "".join(sorted(set(text) - set("\n\r\t")))
os.makedirs(f"{ROOT}/app/src/main/res/font", exist_ok=True)
for src, out in zip(sys.argv[1:3], ("gx_serif", "gx_serif_medium")):
    o = f"{ROOT}/app/src/main/res/font/{out}.ttf"
    subprocess.run([sys.executable, "-m", "fontTools.subset", src, f"--text={chars}", f"--output-file={o}", "--layout-features=kern,liga,palt,halt", "--no-hinting", "--desubroutinize"], check=True)
    print(out, len(chars), "字", os.path.getsize(o) // 1024, "KB")
