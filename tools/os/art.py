"""Draws the computer's icons, wallpapers and font definitions. Run: python3 tools/os/art.py"""
import json
import math
import os

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ASSETS = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets", "ndidisplays")
OUT = os.path.join(ASSETS, "textures", "os")
S = 8          # supersampling
CELL = 96
GRID = 8       # cells per side; order must match OsUi.Icon
W = (255, 255, 255, 255)


class Pen:
    """Draws on a 96 unit square."""

    def __init__(self):
        self.im = Image.new("RGBA", (CELL * S, CELL * S))
        self.d = ImageDraw.Draw(self.im)

    def n(self, *v):
        return [x * S for x in v]

    def box(self, x0, y0, x1, y1, r=0, c=W):
        self.d.rounded_rectangle(self.n(x0, y0, x1, y1), r * S, fill=c)

    def ring(self, x0, y0, x1, y1, r, w, c=W):
        self.d.rounded_rectangle(self.n(x0, y0, x1, y1), r * S, outline=c, width=int(w * S))

    def disc(self, x, y, r, c=W):
        self.d.ellipse(self.n(x - r, y - r, x + r, y + r), fill=c)

    def circle(self, x, y, r, w, c=W):
        self.d.ellipse(self.n(x - r, y - r, x + r, y + r), outline=c, width=int(w * S))

    def oval(self, x, y, rx, ry, w, c=W):
        self.d.ellipse(self.n(x - rx, y - ry, x + rx, y + ry), outline=c, width=int(w * S))

    def arc(self, x, y, r, a, b, w, c=W):
        self.d.arc(self.n(x - r, y - r, x + r, y + r), a, b, fill=c, width=int(w * S))

    def poly(self, pts, c=W):
        self.d.polygon([(x * S, y * S) for x, y in pts], fill=c)

    def line(self, pts, w, c=W):
        self.d.line([(x * S, y * S) for x, y in pts], fill=c, width=int(w * S), joint="curve")
        for x, y in pts:
            self.disc(x, y, w / 2, c)

    def done(self):
        return self.im.resize((CELL, CELL), Image.LANCZOS)


def tile(top, bottom, draw):
    """An app icon: a rounded square, lighter at the top, with a white sign on it."""
    p = Pen()
    k = CELL * S
    t = np.linspace(0, 1, k)[:, None, None]
    grad = (np.array(top)[None, None] * (1 - t) + np.array(bottom)[None, None] * t) * np.ones((1, k, 1))
    mask = Image.new("L", (k, k))
    ImageDraw.Draw(mask).rounded_rectangle([4 * S, 4 * S, 92 * S, 92 * S], 21 * S, fill=255)
    p.im.paste(Image.fromarray(grad.astype(np.uint8), "RGB").convert("RGBA"), (0, 0), mask)
    p.d.rounded_rectangle([4 * S, 4 * S, 92 * S, 92 * S], 21 * S, outline=(255, 255, 255, 50), width=int(1.2 * S))
    over = Pen()
    draw(over)
    soft = Image.new("RGBA", (k, k))
    soft.paste((0, 0, 0, 70), (0, int(2 * S)), over.im.getchannel("A"))
    p.im = Image.alpha_composite(p.im, soft.filter(ImageFilter.GaussianBlur(2 * S)))
    p.im = Image.alpha_composite(p.im, over.im)
    return p.done()


def sign(draw):
    p = Pen()
    draw(p)
    return p.done()


def browser(p):
    p.circle(48, 48, 26, 5)
    p.oval(48, 48, 12, 26, 4)
    p.line([(23, 48), (73, 48)], 4)


def notes(p):
    p.box(26, 20, 70, 76, 7)
    for i, w in enumerate((32, 32, 26, 30, 16)):
        p.box(32, 31 + i * 8.5, 32 + w, 34 + i * 8.5, 1.5, (214, 150, 20, 255))


def files(p):
    p.box(20, 28, 48, 50, 6, (255, 255, 255, 200))
    p.box(20, 35, 76, 72, 6)


def paint(p):
    p.disc(46, 50, 26)
    p.disc(60, 62, 9, (224, 70, 120, 255))
    for x, y, c in ((34, 44, (240, 80, 80, 255)), (46, 35, (250, 190, 40, 255)), (60, 41, (60, 150, 240, 255)), (33, 58, (50, 190, 110, 255))):
        p.disc(x, y, 5, c)
    p.line([(74, 22), (60, 46)], 6)


def images(p):
    p.ring(20, 25, 76, 71, 7, 5)
    p.disc(36, 40, 5.5)
    p.poly([(26, 66), (42, 49), (51, 57), (61, 43), (72, 59), (72, 66)])


def music(p):
    p.disc(35, 66, 9)
    p.disc(63, 60, 9)
    p.box(39, 28, 44, 66, 0)
    p.box(67, 22, 72, 60, 0)
    p.poly([(39, 28), (72, 21), (72, 33), (39, 40)])


def monitor(p):
    p.ring(18, 24, 78, 64, 6, 5)
    p.box(36, 70, 60, 75, 2.5)
    p.poly([(41, 34), (41, 54), (58, 44)])


def terminal(p):
    p.line([(26, 34), (40, 47), (26, 60)], 6)
    p.box(46, 57, 70, 63, 3)


def gear(p, hole=(90, 98, 112, 255)):
    for i in range(8):
        a = math.radians(i * 45)
        c, s = math.cos(a), math.sin(a)
        p.poly([(48 + c * 17 - s * 7, 48 + s * 17 + c * 7), (48 + c * 28 - s * 5, 48 + s * 28 + c * 5),
                (48 + c * 28 + s * 5, 48 + s * 28 - c * 5), (48 + c * 17 + s * 7, 48 + s * 17 - c * 7)])
    p.disc(48, 48, 21)
    p.disc(48, 48, 9, hole)


def calculator(p):
    p.ring(27, 18, 69, 78, 8, 4.5)
    p.box(34, 26, 62, 37, 2)
    for i in range(3):
        for j in range(3):
            p.disc(37 + i * 11, 47 + j * 11, 3.6)


def timer(p):
    p.circle(48, 52, 25, 5)
    p.box(42, 15, 54, 21, 2.5)
    p.line([(48, 52), (48, 37)], 5)
    p.line([(48, 52), (58, 58)], 5)


def prompter(p):
    p.box(22, 26, 74, 31, 2.5, (255, 255, 255, 130))
    p.box(22, 38, 74, 46, 3)
    p.box(22, 52, 62, 60, 3)
    p.box(22, 67, 70, 72, 2.5, (255, 255, 255, 130))


def search(p):
    p.circle(42, 42, 22, 7)
    p.line([(59, 59), (76, 76)], 8)


def start(p):
    for x in (18, 51):
        for y in (18, 51):
            p.box(x, y, x + 27, y + 27, 6)


def cross(p):
    p.line([(28, 28), (68, 68)], 7)
    p.line([(68, 28), (28, 68)], 7)


def arrow(dx):
    return lambda p: p.line([(48 - dx * 12, 24), (48 + dx * 12, 48), (48 - dx * 12, 72)], 8)


def up(p):
    p.line([(24, 60), (48, 36), (72, 60)], 8)


def down(p):
    p.line([(24, 36), (48, 60), (72, 36)], 8)


def reload(p):
    p.arc(48, 48, 28, 20, 310, 7)
    p.poly([(62, 12), (80, 34), (54, 36)])


def play(p):
    p.poly([(32, 22), (32, 74), (74, 48)])


def pause(p):
    p.box(28, 24, 42, 72, 3)
    p.box(54, 24, 68, 72, 3)


def stop(p):
    p.box(26, 26, 70, 70, 5)


def skip(flip):
    def draw(p):
        f = (lambda x: 96 - x) if flip else (lambda x: x)
        p.poly([(f(24), 24), (f(24), 72), (f(62), 48)])
        p.box(min(f(64), f(72)), 24, max(f(64), f(72)), 72, 2)
    return draw


def bin_(p):
    p.box(22, 26, 74, 33, 3)
    p.box(39, 18, 57, 26, 3)
    p.box(29, 38, 67, 78, 6)
    for x in (39, 48, 57):
        p.box(x - 1.5, 45, x + 1.5, 70, 1.5, (0, 0, 0, 0))


def plus(p):
    p.line([(48, 22), (48, 74)], 8)
    p.line([(22, 48), (74, 48)], 8)


def minus(p):
    p.line([(26, 48), (70, 48)], 7)


def tick(p):
    p.line([(22, 50), (40, 68), (74, 30)], 9)


def air(p):
    p.disc(48, 48, 8)
    for r in (20, 33):
        p.arc(48, 48, r, -50, 50, 6)
        p.arc(48, 48, r, 130, 230, 6)


def lock(p):
    p.box(24, 44, 72, 78, 7)
    p.arc(48, 42, 17, 180, 360, 7)
    p.box(31, 40, 38, 48, 0)
    p.box(58, 40, 65, 48, 0)


def power(p):
    p.arc(48, 52, 27, -50, 230, 7)
    p.line([(48, 18), (48, 48)], 7)


def page(p):
    p.poly([(26, 16), (56, 16), (72, 32), (72, 80), (26, 80)])
    p.poly([(56, 16), (72, 32), (56, 32)], (170, 180, 195, 255))
    for i in range(3):
        p.box(34, 44 + i * 10, 64, 48 + i * 10, 2, (150, 160, 178, 255))


def picture(p):
    p.box(16, 24, 80, 72, 5)
    p.box(21, 29, 75, 67, 2, (90, 170, 235, 255))
    p.disc(34, 40, 5, (255, 225, 120, 255))
    p.poly([(21, 67), (40, 46), (50, 56), (60, 44), (75, 62), (75, 67)], (70, 170, 110, 255))


def pointer(p):
    pts = [(10, 4), (10, 74), (27, 58), (39, 86), (52, 80), (40, 53), (63, 53)]
    p.line(pts + [pts[0]], 7, (0, 0, 0, 255))
    p.poly(pts)


def full(p):
    p.ring(26, 26, 70, 70, 6, 7)


def restore(p):
    p.ring(22, 34, 62, 74, 6, 7)
    p.line([(38, 24), (72, 24), (72, 58)], 7)


def brush(p):
    p.line([(74, 18), (46, 52)], 9)
    p.disc(35, 64, 14)
    p.poly([(22, 60), (16, 82), (38, 78)])


def rubber(p):
    p.poly([(54, 18), (80, 44), (50, 74), (24, 48)])
    p.poly([(20, 52), (46, 78), (30, 78), (14, 62)], (255, 255, 255, 170))


def bucket(p):
    p.poly([(44, 18), (74, 48), (46, 76), (16, 46)])
    p.disc(80, 66, 8)


def shadow():
    """A black square of 32 with everything around it fading out: cut in nine by OsUi.shadow."""
    im = Image.new("L", (CELL, CELL))
    ImageDraw.Draw(im).rounded_rectangle([28, 28, 67, 67], 6, fill=255)
    im = im.filter(ImageFilter.GaussianBlur(9))
    out = Image.new("RGBA", (CELL, CELL))
    out.putalpha(im)
    return out


CELLS = [
    tile((86, 170, 255), (30, 96, 232), browser), tile((255, 214, 92), (240, 160, 20), notes),
    tile((92, 208, 250), (24, 138, 214), files), tile((255, 130, 170), (214, 48, 116), paint),
    tile((110, 226, 160), (24, 158, 98), images), tile((190, 140, 255), (116, 62, 220), music),
    tile((255, 110, 100), (204, 36, 44), monitor), tile((74, 82, 96), (24, 28, 36), terminal),
    tile((150, 160, 176), (84, 92, 108), gear), tile((255, 170, 90), (232, 100, 24), calculator),
    tile((92, 224, 224), (14, 146, 158), timer), tile((130, 144, 255), (64, 70, 206), prompter),
    sign(search), sign(start), sign(cross), sign(arrow(-1)),
    sign(arrow(1)), sign(up), sign(down), sign(reload), sign(play), sign(pause), sign(stop), sign(skip(False)),
    sign(skip(True)), sign(bin_), sign(plus), sign(minus), sign(tick), sign(air), sign(lock), sign(power),
    sign(lambda p: gear(p, (0, 0, 0, 0))), sign(page), sign(picture), sign(pointer), sign(full), sign(restore), sign(brush), sign(rubber),
    sign(bucket), sign(lambda p: p.disc(48, 48, 44)), shadow(),
]


def smooth(a):
    return a * a * (3 - 2 * a)


def mix(a, b, t):
    return np.array(a, float) * (1 - t[..., None]) + np.array(b, float) * t[..., None]


def wallpaper(kind, w=1280, h=720):
    y, x = np.mgrid[0:h, 0:w]
    u, v = x / w, y / h
    if kind == "aurora":
        c = mix((8, 12, 30), (20, 34, 66), v)
        for k, (col, at, amp) in enumerate((((40, 220, 170), 0.46, 0.10), ((60, 130, 255), 0.36, 0.08), ((170, 80, 240), 0.58, 0.12))):
            line = at + amp * np.sin(u * 5.1 + k * 1.9) + 0.04 * np.sin(u * 13 + k)
            d = v - line
            glow = np.where(d < 0, np.exp(d * 7), np.exp(-d * 26)) * (0.65 + 0.35 * np.sin(u * 41 + 9 * np.sin(u * 3 + k)))
            c += np.array(col, float) * glow[..., None] * 0.75
        ridge = 0.84 + 0.05 * np.sin(u * 9) + 0.025 * np.sin(u * 23 + 1)
        c *= np.where(v > ridge, 0.14, 1.0)[..., None]
    elif kind == "stage":
        c = mix((10, 8, 22), (26, 14, 44), v)
        for at, lean, col in ((0.08, 0.35, (255, 70, 130)), (0.27, 0.18, (90, 110, 255)), (0.5, 0.0, (240, 240, 255)), (0.73, -0.18, (60, 210, 255)), (0.92, -0.35, (190, 80, 255))):
            mid = at + lean * v
            wide = 0.012 + 0.10 * v
            c += np.array(col, float) * (np.exp(-((u - mid) / wide) ** 2) * (1.05 - v) ** 1.2)[..., None] * 0.7
        crowd = 0.90 - 0.022 * np.abs(np.sin(u * 61)) - 0.018 * np.abs(np.sin(u * 37 + 1))
        c *= np.where(v > crowd, 0.12, 1.0)[..., None]
    elif kind == "dunes":
        c = mix((255, 176, 112), (206, 84, 110), v * 1.6 - 0.1)
        c += np.array((255, 220, 170)) * np.exp(-(((u - 0.7) * 1.78) ** 2 + (v - 0.34) ** 2) * 60)[..., None] * 0.6
        for k in range(5):
            edge = 0.50 + k * 0.10 + 0.05 * np.sin(u * (4 + k) + k * 2.2) + 0.02 * np.sin(u * 11 + k)
            col = mix((190, 76, 104), (44, 20, 62), np.full_like(u, k / 4)) * (1.12 - 0.5 * np.clip(v - edge, 0, 1))[..., None]
            c = np.where((v > edge)[..., None], col, c)
    elif kind == "waves":
        c = mix((14, 60, 110), (6, 22, 52), v)
        for k in range(7):
            edge = 0.30 + k * 0.10 + 0.07 * np.sin(u * 3.4 + k * 0.8) + 0.02 * np.sin(u * 8 - k)
            col = mix((36, 170, 204), (8, 34, 84), np.full_like(u, k / 6))
            lit = 0.8 + 0.5 * np.exp(-np.clip(v - edge, 0, 1) * 22)
            c = np.where((v > edge)[..., None], col * lit[..., None], c)
    elif kind == "pixels":
        c = mix((16, 18, 26), (12, 12, 18), v)
        n = 20
        gx, gy = np.floor(x / n), np.floor(y / n)
        a = (gx + 0.5) * n / w
        b = (gy + 0.5) * n / h
        glow = np.exp(-((a - 0.5) ** 2 * 3 + (b - 0.5 - 0.22 * np.sin(a * 7)) ** 2 * 14))
        r = np.hypot((x % n) - n / 2 + 0.5, (y % n) - n / 2 + 0.5)
        dot = np.clip(6.5 - r, 0, 1)
        hue = np.stack([127 + 127 * np.sin(a * 5 + p) for p in (0.4, 2.4, 4.4)], -1)
        c += hue * (dot * (0.08 + glow))[..., None]
    else:
        c = mix((44, 50, 62), (20, 23, 30), smooth(np.clip((u + v) / 2, 0, 1)))
    Image.fromarray(np.clip(c, 0, 255).astype(np.uint8), "RGB").resize((960, 540), Image.LANCZOS).save(
        os.path.join(OUT, "wallpaper_%s.png" % kind), optimize=True)


def main():
    os.makedirs(OUT, exist_ok=True)
    sheet = Image.new("RGBA", (CELL * GRID, CELL * GRID))
    for i, im in enumerate(CELLS):
        sheet.paste(im, (i % GRID * CELL, i // GRID * CELL))
    sheet.save(os.path.join(OUT, "icons.png"), optimize=True)
    small = Image.new("RGBA", (CELL // 2 * GRID, CELL // 2 * GRID))
    for i, im in enumerate(CELLS):
        small.paste(im.resize((CELL // 2, CELL // 2), Image.LANCZOS), (i % GRID * CELL // 2, i // GRID * CELL // 2))
    small.save(os.path.join(OUT, "icons_small.png"), optimize=True)
    names = ["icons", "icons_small"]
    for kind in ("aurora", "stage", "dunes", "waves", "pixels", "graphite"):
        wallpaper(kind)
        names.append("wallpaper_" + kind)
    for n in names:
        with open(os.path.join(OUT, n + ".png.mcmeta"), "w") as fh:
            fh.write('{"texture": {"blur": true, "clamp": true}}\n')
    # one definition for each size text can end up at on the output, so it is always drawn 1:1
    for density in (1, 2, 3, 4, 6, 8, 9, 12, 18):
        with open(os.path.join(ASSETS, "font", "os_%d.json" % density), "w") as fh:
            json.dump({"providers": [
                {"type": "ttf", "file": "ndidisplays:roboto_medium.ttf", "shift": [0.0, 1.5], "size": 9.0, "oversample": float(density)},
                {"type": "reference", "id": "minecraft:default"}]}, fh, indent=2)
            fh.write("\n")


main()
