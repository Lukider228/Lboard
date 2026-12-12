#!/usr/bin/env python3
"""Иконка Lboard: буква L из пяти золотых клавиш на чёрном. Пишет res/mipmap-*."""
import os
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'res')
S = 1728                      # рисуем крупно (108 dp * 16), потом уменьшаем
U = S / 108.0                 # точек на dp
CELLS = [(0, 0), (0, 1), (0, 2), (1, 2), (2, 2)]
COLORS = [(255, 216, 122), (247, 198, 94), (234, 178, 72), (216, 154, 54), (192, 130, 42)]   # от шампанского к тёмному золоту

def lerp(a, b, t): return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(len(a)))

def background():
    im = Image.new('RGB', (S, S))
    px = im.load()
    top, bot = (24, 20, 13), (4, 3, 2)
    for y in range(S):
        for x in range(0, S, 1):
            t = min(1.0, max(0.0, (x * 0.35 + y * 0.65) / S))
            px[x, y] = lerp(top, bot, t)
    glow = Image.new('L', (S, S), 0)
    d = ImageDraw.Draw(glow)
    r = 34 * U
    d.ellipse([S / 2 - r, S / 2 - r, S / 2 + r, S / 2 + r], fill=58)
    glow = glow.filter(ImageFilter.GaussianBlur(14 * U))
    im = Image.composite(Image.new('RGB', (S, S), (214, 156, 56)), im, glow)
    return im

def keys(mono=False):
    im = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    grid = 46 * U
    cell = grid / 3
    gap = 2.4 * U
    rad = 3.6 * U
    # L тяжелее слева снизу: сдвиг вправо и вверх, чтобы на глаз стояла посередине
    ox = S / 2 - grid / 2 + 0.22 * cell
    oy = S / 2 - grid / 2 - 0.22 * cell
    if not mono:
        sh = Image.new('L', (S, S), 0)
        ds = ImageDraw.Draw(sh)
        for cx, cy in CELLS:
            x0, y0 = ox + cx * cell + gap / 2, oy + cy * cell + gap / 2
            ds.rounded_rectangle([x0, y0 + 1.6 * U, x0 + cell - gap, y0 + cell - gap + 1.6 * U], rad, fill=150)
        sh = sh.filter(ImageFilter.GaussianBlur(1.8 * U))
        im.paste(Image.new('RGBA', (S, S), (0, 0, 0, 255)), (0, 0), sh)
    for i, (cx, cy) in enumerate(CELLS):
        x0, y0 = ox + cx * cell + gap / 2, oy + cy * cell + gap / 2
        w = cell - gap
        box = [int(x0), int(y0), int(x0 + w), int(y0 + w)]
        mask = Image.new('L', (S, S), 0)
        ImageDraw.Draw(mask).rounded_rectangle(box, rad, fill=255)
        if mono:
            im.paste((255, 255, 255, 255), (0, 0), mask)
            continue
        c = COLORS[i]
        tile = Image.new('RGBA', (S, S), (0, 0, 0, 0))
        dt = ImageDraw.Draw(tile)
        for k in range(box[1], box[3] + 1):          # сверху светлее, снизу глубже
            t = (k - box[1]) / max(1, box[3] - box[1])
            dt.line([(box[0], k), (box[2], k)], fill=lerp(tuple(min(255, v + 22) for v in c) + (255,), tuple(int(v * 0.6) for v in c) + (255,), t))
        im.paste(tile, (0, 0), mask)
        # блик: стекло на верхней половине клавиши
        gl = Image.new('L', (S, S), 0)
        ImageDraw.Draw(gl).rounded_rectangle([box[0] + 0.9 * U, box[1] + 0.8 * U, box[2] - 0.9 * U, box[1] + w * 0.48], rad * 0.8, fill=95)
        gl = Image.composite(gl, Image.new('L', (S, S), 0), mask)
        im.paste((255, 255, 255, 255), (0, 0), gl)
        # тонкая светлая кромка
        edge = Image.new('L', (S, S), 0)
        de = ImageDraw.Draw(edge)
        de.rounded_rectangle(box, rad, outline=110, width=max(2, int(0.45 * U)))
        im.paste((255, 255, 255, 255), (0, 0), edge)
    return im

def save(img, name, dp):
    for dens, k in (('mdpi', 1), ('hdpi', 1.5), ('xhdpi', 2), ('xxhdpi', 3), ('xxxhdpi', 4)):
        d = os.path.join(ROOT, 'mipmap-' + dens)
        os.makedirs(d, exist_ok=True)
        n = int(round(dp * k))
        img.resize((n, n), Image.LANCZOS).save(os.path.join(d, name + '.png'))

bg = background()
fg = keys()
save(bg, 'ic_launcher_background', 108)
save(fg, 'ic_launcher_foreground', 108)
save(keys(mono=True), 'ic_launcher_monochrome', 108)

# старые лаунчеры: скруглённый квадрат 48 dp с тем же рисунком (вырезаем середину 72 dp из 108)
full = bg.convert('RGBA')
full.alpha_composite(fg)
c0, c1 = int(18 * U), int(90 * U)
legacy = full.crop((c0, c0, c1, c1))
m = Image.new('L', legacy.size, 0)
ImageDraw.Draw(m).rounded_rectangle([0, 0, legacy.size[0] - 1, legacy.size[1] - 1], int(legacy.size[0] * 0.23), fill=255)
leg = Image.new('RGBA', legacy.size, (0, 0, 0, 0))
leg.paste(legacy, (0, 0), m)
save(leg, 'ic_launcher', 48)
full.convert('RGB').resize((512, 512), Image.LANCZOS).save(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'icon-preview.png'))

anydpi = os.path.join(ROOT, 'mipmap-anydpi-v26')
os.makedirs(anydpi, exist_ok=True)
with open(os.path.join(anydpi, 'ic_launcher.xml'), 'w') as f:
    f.write('<?xml version="1.0" encoding="utf-8"?>\n'
            '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
            '    <background android:drawable="@mipmap/ic_launcher_background"/>\n'
            '    <foreground android:drawable="@mipmap/ic_launcher_foreground"/>\n'
            '    <monochrome android:drawable="@mipmap/ic_launcher_monochrome"/>\n'
            '</adaptive-icon>\n')
print('иконка записана')
