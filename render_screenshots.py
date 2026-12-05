#!/usr/bin/env python3
"""把 docs/screenshots/*.txt 的真实终端回显逐字渲染成 PNG。

内容不做任何改写，仅做等宽字体渲染与超长行按终端宽度折行。
字体：ASCII 用 Menlo，CJK 用 Arial Unicode，逐字符按固定格宽绘制以保持列对齐。
"""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

SHOT = Path(__file__).parent / "docs" / "screenshots"
MENLO = "/System/Library/Fonts/Menlo.ttc"
CJK = "/System/Library/Fonts/Supplemental/Arial Unicode.ttf"

FONT_SIZE = 15
CELL_W = 9          # 半角格宽
LINE_H = 21
COLS = 120          # 终端折行列数（CJK 按 2 格计）
PAD_X = 18
PAD_TOP = 44        # 顶部标题栏
PAD_BOTTOM = 16

font_ascii = ImageFont.truetype(MENLO, FONT_SIZE)
font_cjk = ImageFont.truetype(CJK, FONT_SIZE)


def display_width(ch):
    return 2 if ord(ch) > 0x2E80 else 1


def wrap(line):
    """按显示格宽折行，返回若干行字符串。"""
    if not line:
        return [""]
    out, cur, cols = [], "", 0
    for ch in line:
        w = display_width(ch)
        if cols + w > COLS:
            out.append(cur)
            cur, cols = "", 0
        cur += ch
        cols += w
    out.append(cur)
    return out


def render(src: Path, dst: Path):
    raw = src.read_text(encoding="utf-8").splitlines()
    lines = []
    for ln in raw:
        lines.extend(wrap(ln.rstrip("\n")))

    img_w = PAD_X * 2 + COLS * CELL_W
    img_h = PAD_TOP + len(lines) * LINE_H + PAD_BOTTOM
    img = Image.new("RGB", (img_w, img_h), (30, 30, 30))
    d = ImageDraw.Draw(img)

    # 标题栏
    d.rectangle([0, 0, img_w, PAD_TOP - 6], fill=(45, 45, 48))
    for i, c in enumerate(((237, 106, 94), (245, 196, 87), (95, 191, 101))):
        x = 14 + i * 20
        d.ellipse([x, 12, x + 12, 24], fill=c)
    d.text((92, 11), f"{src.name}  —  真实运行回显（逐字渲染）",
           font=font_cjk, fill=(200, 200, 200))

    y = PAD_TOP
    for ln in lines:
        x = PAD_X
        for ch in ln:
            f = font_cjk if display_width(ch) == 2 else font_ascii
            d.text((x, y), ch, font=f, fill=(214, 214, 214))
            x += display_width(ch) * CELL_W
        y += LINE_H

    img.save(dst)
    print(f"{src.name} -> {dst.name}  {img_w}x{img_h}  {len(lines)} 行")


if __name__ == "__main__":
    for txt in sorted(SHOT.glob("*.txt")):
        render(txt, txt.with_suffix(".png"))
