"""课程文案解析器：content/courses/*.txt → 结构化课程与分段时间轴。

文案格式（详见 docs/课程编辑与新增说明.md）
  === 编号 | 标题 | 时长[,时长…]          时长单位为分钟，可写多个版本
  键: 值                                   课程元数据
  ---                                      以下为正文
  [段落]                                   段落标记（只影响分段显示与统计，不改变语气，不会被朗读）
  {10,15} / {all}                          其后内容只出现在指定时长的版本里
  文本 |秒                                 一个语音片段 + 其后的静默
"""
import glob, hashlib, os, re

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PARTS = [("intro", "正念入门", "七天，从认识呼吸开始"), ("breath", "呼吸训练", "长短不一的呼吸练习"),
         ("body", "身体扫描", "一寸一寸，回到身体"), ("emotion", "情绪管理", "陪情绪坐一会儿"),
         ("sleep", "睡眠辅助", "慢慢地，走进夜里"), ("daily", "日常正念", "种在生活里的练习"),
         ("advanced", "进阶训练", "话少一些，待久一些"), ("plan", "30天计划", "每天一小步")]
FILES = {"01": "intro", "02": "breath", "03": "body", "04": "emotion", "05": "sleep", "06": "daily",
         "07": "advanced", "08": "plan", "09": "plan"}


def clip_key(text):
    """同一句话只有一条录音：整节课用同一种语气，段落标记不影响声音。"""
    return hashlib.sha1(f"steady|{text}".encode()).hexdigest()[:12]


def parse(files=None):
    courses = []
    for f in files or sorted(glob.glob(f"{ROOT}/content/courses/*.txt")):
        part = FILES.get(os.path.basename(f)[:2], "")
        cur, body, emo, only = None, False, "welcome", None
        for n, raw in enumerate(open(f, encoding="utf-8"), 1):
            l = raw.strip()
            if not l:
                continue
            if l.startswith("==="):
                cid, title, mins = [x.strip() for x in l.strip("= ").split("|")]
                cur = dict(id=cid, title=title, minutes=[int(x) for x in mins.split(",")], part=part, meta={}, lines=[])
                courses.append(cur)
                body, emo, only = False, "welcome", None
            elif not body:
                if l == "---":
                    body = True
                    continue
                k, v = l.split(":", 1)
                cur["meta"][k.strip()] = v.strip()
            elif l[0] == "[":
                emo = l.strip("[]")
            elif l[0] == "{":
                x = l.strip("{}")
                only = None if x == "all" else {int(i) for i in x.split(",")}
            else:
                m = re.match(r"^(.*?)\s*\|(\d+(?:\.\d+)?)$", l)
                assert m, f"{f}:{n} 缺少静默时长: {l}"
                assert "[" not in m[1] and "]" not in m[1], f"{f}:{n} 文本中含有舞台指令: {l}"
                cur["lines"].append(dict(emotion=emo, text=m[1], pause=float(m[2]), only=only, key=clip_key(m[1])))
    return courses


def audition():
    return parse([f"{ROOT}/content/audition.txt"])[0]


def versions(c):
    """展开为各时长版本：(session_id, minutes, lines)"""
    for m in c["minutes"]:
        sid = c["id"] if len(c["minutes"]) == 1 else f"{c['id']}_{m}"
        yield sid, m, [l for l in c["lines"] if l["only"] is None or m in l["only"]]


def ambience(c):
    out = []
    for x in c["meta"].get("amb", "").split(","):
        if x.strip():
            k, v = x.split()
            out.append((k, float(v)))
    return out


if __name__ == "__main__":
    cs = parse()
    clips = {l["key"]: l for c in cs for l in c["lines"]}
    chars = sum(len(re.sub(r"[^\u4e00-\u9fff]", "", l["text"])) for l in clips.values())
    ns = sum(len(c["minutes"]) for c in cs)
    print(f"课程 {len(cs)}，含时长版本共 {ns} 节，去重语音片段 {len(clips)}，汉字 {chars}")
    from collections import Counter
    print(Counter(l["emotion"] for l in clips.values()))
    for c in cs:
        for sid, m, ls in versions(c):
            sp = sum(len(re.sub(r"[^\u4e00-\u9fff]", "", l["text"])) / 3.6 + .3 for l in ls)
            fix = sum(l["pause"] for l in ls if l["pause"] < 8); el = sum(l["pause"] for l in ls if l["pause"] >= 8)
            f = (m * 60 - 14 - sp - fix) / max(el, 1)
            print(f"{sid:20s} {m:3d}分 语音{sp:5.0f}s 占比{sp/m/60:4.0%} 弹性系数 {f:4.2f}", "  <<<" if not .7 <= f <= 1.6 else "")
