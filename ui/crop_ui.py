# ui/crop_ui.py — 由 capture_ui.js 调用：把 _raw 中的原始截图按手机边框自动裁剪到 ui/muN.png
# 原理：画布外为纯白(255,255,255)，手机（含 1px 边框 #c4ccd6 与 #f5f7fa 背景）为非白 → 包围盒即手机矩形
import os
import sys
from PIL import Image

UI = os.path.dirname(os.path.abspath(__file__))
RAW = os.path.join(UI, '_raw')
EXPECT = (750, 1624)  # 375x812 @2x


def is_nonwhite(p):
    r, g, b = p[0], p[1], p[2]
    return r < 248 or g < 248 or b < 248


def crop_box(im):
    px = im.load()
    w, h = im.size
    left = right = top = bottom = None
    for y in range(h):
        row = [x for x in range(w) if is_nonwhite(px[x, y])]
        if row:
            if top is None:
                top = y
            bottom = y
            r0, r1 = row[0], row[-1]
            if left is None or r0 < left:
                left = r0
            if right is None or r1 > right:
                right = r1
    return (left, top, right + 1, bottom + 1)


ok = True
for i in range(1, 8):
    raw_p = os.path.join(RAW, f'mu{i}.png')
    im = Image.open(raw_p).convert('RGB')
    box = crop_box(im)
    out = im.crop(box)
    dw, dh = out.size[0] - EXPECT[0], out.size[1] - EXPECT[1]
    good = abs(dw) <= 6 and abs(dh) <= 6
    out.save(os.path.join(UI, f'mu{i}.png'))
    print(f'[OK]  ui/mu{i}.png  {out.size[0]}x{out.size[1]} (expect {EXPECT[0]}x{EXPECT[1]}, delta {dw:+d}/{dh:+d})' if good else
          f'[BAD] ui/mu{i}.png  {out.size[0]}x{out.size[1]} (expect {EXPECT[0]}x{EXPECT[1]}, delta {dw:+d}/{dh:+d})')
    if not good:
        ok = False

for f in os.listdir(RAW):
    os.remove(os.path.join(RAW, f))
os.rmdir(RAW)
if not ok:
    print('警告：存在尺寸异常的截图，请检查')
    sys.exit(1)
print('完成：7 张 UI 截图已裁剪并写入 ui/ 目录（设计说明书 5.1 节插图）')
