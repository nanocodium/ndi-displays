"""Generates the desk gear: NDI router, computer, web terminal and ultrawide monitor.

Run from the repository root:  python tools/gen_desk_gear.py

Units are pixels (1/16 block). Everything is authored facing north: the front is -z, so someone
looking at it has +x on their left. The screens drawn by ComputerRenderer, WebTerminalRenderer and
UltrawideRenderer must match the glass below; tools/check_screen_planes.py checks the flat ones.
"""
import json
import math
import os
import random
import sys

from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, os.path.dirname(__file__))
from gen_bumper_assets import MESHES, MODELS, ROOT, TEX, Mesh, box, ccw, cylinder, extrude, rounded_rect  # noqa: E402

SIZE = 256
REG = {
    "black": (0, 0, 64, 64), "alu": (64, 0, 128, 64), "glass": (128, 0, 192, 64), "key": (192, 0, 224, 32),
    "accent": (224, 0, 256, 32), "cloth": (192, 32, 224, 64), "brass": (224, 32, 256, 64),
    "router_front": (0, 64, 128, 104), "router_back": (128, 64, 256, 104), "router_top": (192, 104, 256, 168),
    "pc_front": (0, 104, 64, 256), "pc_side": (64, 104, 192, 232), "pc_back": (192, 168, 240, 256),
    "led_blue": (64, 232, 80, 248), "led_green": (80, 232, 96, 248), "lens": (96, 232, 112, 248),
}

# ultrawide: 32:9 along the curve, one block high
CURVE_R, CURVE_Z = 44.8, 11.6           # radius, and how deep the middle of the glass sits
HALF = 0.545                            # half the angle the picture covers
UW_Y0 = 1.84
UW_Y1 = UW_Y0 + 2 * HALF * CURVE_R * 9 / 32


def decal(m, name, side, x0, y0, z0, x1, y1, z1):
    others = {"up", "down", "north", "south", "west", "east"} - {side}
    part = Mesh()
    box(part, name, x0, y0, z0, x1, y1, z1, skip=others)
    for mat, pts, n, _ in part.faces:
        m.faces.append((mat, pts, n, "decal"))


# ------------------------------------------------------------------ models
def router():
    m = Mesh()
    mid = (8, 0, 8)
    for x in (5.2, 10.8):
        for z in (5.2, 10.8):
            cylinder(m, "cloth", "y", (x, 0, z), 0.45, 0, 0.3, n=10)
    extrude(m, "alu", rounded_rect(4.0, 4.0, 0.8, 4), "y", mid, 0.3, 2.9)
    extrude(m, "black", rounded_rect(3.85, 3.85, 0.7, 4), "y", mid, 2.9, 3.05)
    decal(m, "router_top", "up", 4.9, 3, 4.9, 11.1, 3.06, 11.1)
    box(m, "black", 4.75, 0.55, 3.9, 11.25, 2.65, 4.1)
    decal(m, "router_front", "north", 4.85, 0.6, 3.88, 11.15, 2.6, 4)
    box(m, "black", 4.75, 0.55, 11.9, 11.25, 2.65, 12.1)
    decal(m, "router_back", "south", 4.85, 0.6, 12, 11.15, 2.6, 12.12)
    for x in (9.0, 10.3):                # BNC
        cylinder(m, "brass", "z", (x, 1.55, 0), 0.38, 12.1, 12.55, n=12)
        cylinder(m, "brass", "z", (x, 1.55, 0), 0.26, 12.55, 12.9, n=12)
    return m


def keyboard(m, x0, x1, z0, z1, rows=5, cols=14):
    """A wedge with real keycaps; the space bar is in the row nearest the user."""
    low, high = 0.3, 0.62
    extrude(m, "black", ccw([(0.05, z0), (0.05, z1), (high, z1), (low, z0)]), "x", (0, 0, 0), x0, x1)
    w, d = (x1 - x0 - 0.3) / cols, (z1 - z0 - 0.3) / rows
    for r in range(rows):
        z = z0 + 0.15 + r * d
        y = low + (high - low) * (z - z0) / (z1 - z0)
        c = 0
        while c < cols:
            span = 6 if r == 0 and c == 4 else 1
            x = x0 + 0.15 + c * w
            accent = (r == rows - 1 and c == cols - 1) or (r == 2 and c == 0)
            box(m, "accent" if accent else "key", x + 0.04, y, z + 0.04, x + span * w - 0.04, y + 0.2, z + d - 0.04, skip=("down",))
            c += span


def foot(m, x, z0, z1, w, neck_z, top):
    extrude(m, "alu", rounded_rect((z1 - z0) / 2, w / 2, 0.5, 4), "y", (x, 0, (z0 + z1) / 2), 0, 0.3)
    extrude(m, "alu", rounded_rect(0.3, 0.75, 0.25, 3), "y", (x, 0, neck_z), 0.3, top)


def computer():
    m = Mesh()
    # tower, on the user's left, its glass side outwards
    x0, x1, z0, z1 = 12.1, 15.7, 4.0, 14.2
    for x in (x0 + 0.7, x1 - 0.7):
        for z in (z0 + 1.2, z1 - 1.2):
            cylinder(m, "cloth", "y", (x, 0, z), 0.4, 0, 0.35, n=8)
    box(m, "black", x0, 0.35, z0 + 0.25, x1 - 0.12, 9.6, z1)
    box(m, "black", x0 + 0.12, 0.5, z0, x1 - 0.24, 9.45, z0 + 0.25)
    decal(m, "pc_front", "north", x0 + 0.2, 0.6, z0 - 0.02, x1 - 0.32, 9.35, z0)
    decal(m, "pc_side", "east", x1 - 0.1, 0.65, z0 + 0.55, x1 - 0.02, 9.3, z1 - 0.3)
    decal(m, "pc_back", "south", x0 + 0.15, 0.6, z1, x1 - 0.3, 9.4, z1 + 0.02)
    for x, y, z in ((x1 - 0.12, 0.35, z0 + 0.25), (x1 - 0.12, 9.3, z0 + 0.25)):
        box(m, "black", x, y, z, x1, y + 0.3, z1)
    for z in (z0 + 0.25, z1 - 0.3):
        box(m, "black", x1 - 0.12, 0.65, z, x1, 9.3, z + 0.3)
    cylinder(m, "alu", "y", (x1 - 1.0, 0, z0 + 1.0), 0.28, 9.6, 9.7, n=12)
    cylinder(m, "led_blue", "y", (x1 - 1.0, 0, z0 + 1.0), 0.14, 9.7, 9.72, n=8)
    for k in range(7):                                     # roof grille
        box(m, "cloth", x0 + 0.6, 9.6, 6.0 + k, x1 - 0.7, 9.68, 6.5 + k, skip=("down",))
    # monitor: 16:9 glass, thin frame, a slim box of electronics behind
    box(m, "black", 0.2, 2.6, 10.0, 11.7, 9.35, 10.35)
    decal(m, "glass", "north", 0.4, 2.93, 9.98, 11.5, 9.17375, 10.0)
    extrude(m, "black", rounded_rect(3.2, 2.0, 0.6), "z", (5.95, 5.7, 0), 10.35, 11.1)
    box(m, "led_green", 0.7, 2.7, 9.97, 0.95, 2.78, 10.0)
    foot(m, 5.95, 8.6, 12.4, 5.0, 11.3, 6.2)
    keyboard(m, 2.7, 9.9, 3.3, 5.9)
    # mouse on its mat, at the user's right hand
    extrude(m, "cloth", rounded_rect(1.9, 1.05, 0.2), "y", (1.35, 0, 4.6), 0, 0.06)
    extrude(m, "key", rounded_rect(0.95, 0.55, 0.45, 4), "y", (1.35, 0, 4.6), 0.06, 0.42)
    extrude(m, "key", rounded_rect(0.78, 0.42, 0.36, 4), "y", (1.35, 0, 4.7), 0.42, 0.58)
    box(m, "accent", 1.29, 0.42, 3.85, 1.41, 0.66, 4.2)
    return m


def web_terminal():
    """An all-in-one touch kiosk: one slab on a heavy stand, a keyboard in front."""
    m = Mesh()
    extrude(m, "black", rounded_rect(7.5, 4.6, 0.5, 4), "z", (8, 8.6, 0), 8.0, 8.5)
    extrude(m, "alu", rounded_rect(7.3, 4.4, 0.45, 4), "z", (8, 8.6, 0), 8.5, 9.1)
    decal(m, "glass", "north", 0.9, 4.75, 7.98, 15.1, 12.7375, 8.0)
    cylinder(m, "lens", "z", (8, 12.97, 0), 0.12, 7.97, 8.0, n=10)
    box(m, "led_blue", 7.6, 4.35, 7.97, 8.4, 4.45, 8.0)
    extrude(m, "black", rounded_rect(2.6, 1.8, 0.4), "z", (8, 7.6, 0), 9.1, 9.9)
    foot(m, 8, 7.4, 13.4, 8.0, 10.4, 8.6)
    box(m, "alu", 7.25, 6.6, 9.9, 8.75, 8.6, 10.4)
    keyboard(m, 4.2, 11.8, 3.4, 6.2)
    return m


def arc(t, back=0.0):
    r = CURVE_R + back
    return 8 + r * math.sin(t), CURVE_Z - CURVE_R + r * math.cos(t)


def ultrawide():
    """The whole monitor as three meshes, one per block: by x, right to left of the viewer."""
    cells = [Mesh(), Mesh(), Mesh()]
    edge = HALF + 0.009
    cut = math.asin(8 / CURVE_R)
    y0, y1 = UW_Y0 - 0.28, UW_Y1 + 0.28
    for m, (a, b) in zip(cells, ((-edge, -cut), (-cut, cut), (cut, edge))):
        n = 8
        for k in range(n):
            t0, t1 = a + (b - a) * k / n, a + (b - a) * (k + 1) / n

            def thick(t):                   # thin at the ends, deeper in the middle
                return 0.55 + 1.0 * max(0.0, 1 - (t / 0.4) ** 2)
            f0, f1 = arc(t0), arc(t1)
            g0, g1 = arc(t0, thick(t0)), arc(t1, thick(t1))
            q = lambda p, y: (p[0], y, p[1])
            m.poly("black", [q(f1, y0), q(f0, y0), q(f0, y1), q(f1, y1)])
            m.poly("alu", [q(g0, y0), q(g1, y0), q(g1, y1), q(g0, y1)])
            m.poly("black", [q(f0, y1), q(g0, y1), q(g1, y1), q(f1, y1)])
            m.poly("black", [q(f0, y0), q(f1, y0), q(g1, y0), q(g0, y0)])
            s0, s1 = max(t0, -HALF), min(t1, HALF)
            p0, p1 = arc(s0, -0.02), arc(s1, -0.02)
            m.poly("glass", [q(p1, UW_Y0), q(p0, UW_Y0), q(p0, UW_Y1), q(p1, UW_Y1)])
            if t0 == -edge:
                m.poly("black", [q(f0, y0), q(g0, y0), q(g0, y1), q(f0, y1)])
            if k == n - 1 and b == edge:
                m.poly("black", [q(g1, y0), q(f1, y0), q(f1, y1), q(g1, y1)])
    mid = cells[1]
    extrude(mid, "black", rounded_rect(3.4, 2.4, 0.6), "z", (8, 8.6, 0), 12.6, 13.9)
    cylinder(mid, "alu", "z", (8, 8.6, 0), 1.2, 13.9, 14.3, n=16)
    extrude(mid, "alu", rounded_rect(0.45, 1.1, 0.35), "y", (8, 0, 14.7), 0.3, 10.2)
    extrude(mid, "alu", rounded_rect(0.75, 1.0, 0.4), "y", (8, 0, 14.5), 0, 0.4)
    for s in (-1, 1):                       # two long legs, spread towards the user
        legs = [(14.9, 8 + s * 0.2), (14.3, 8 + s * 1.2), (6.2, 8 + s * 7.6), (5.8, 8 + s * 6.8)]
        extrude(mid, "alu", ccw(legs), "y", (0, 0, 0), 0, 0.4)
    box(mid, "led_blue", 7.8, UW_Y0 - 0.2, 11.55, 8.2, UW_Y0 - 0.12, 11.6)
    return cells


# ------------------------------------------------------------------ writing
def uv(mat, p, n):
    x0, y0, x1, y1 = REG[mat]
    ax = max(range(3), key=lambda i: abs(n[i]))
    a, b = ((p[2], p[1]), (p[0], p[2]), (p[0], p[1]))[ax]
    return (x0 + 1 + (a + 17) / 50 * (x1 - x0 - 2), y1 - 1 - (b + 1) / 18 * (y1 - y0 - 2))


def write_obj(name, mesh, scale=1.0, shift=(0, 0, 0)):
    out = ["mtllib desk_gear.mtl", "o " + name, "usemtl atlas"]
    count = 0
    for k, (mat, pts, n, mode) in enumerate(mesh.faces, 1):
        x0, y0, x1, y1 = REG[mat]
        corners = [(x0, y1), (x1, y1), (x1, y0), (x0, y0)]
        for i, p in enumerate(pts):
            u, v = corners[i] if mode == "decal" else uv(mat, p, n)
            out.append("v %.5f %.5f %.5f" % tuple(((c - 8) * scale + 8 + s) / 16 for c, s in zip(p, shift)))
            out.append("vt %.5f %.5f" % (u / SIZE, 1 - v / SIZE))
        out.append("vn %.4f %.4f %.4f" % n)
        ids = range(count + 1, count + len(pts) + 1)
        faces = [list(ids)] if len(pts) == 4 else [[ids[0], ids[i], ids[i + 1], ids[i + 1]] for i in range(1, len(pts) - 1)]
        out += ["f " + " ".join("%d/%d/%d" % (i, i, k) for i in f) for f in faces]
        count += len(pts)
    with open(os.path.join(MESHES, name + ".obj"), "w", newline="\n") as fh:
        fh.write("\n".join(out) + "\n")


def write_model(name, mesh, gui=0.62):
    write_json(os.path.join(MODELS, name + ".json"), {
        "parent": "minecraft:block/block",
        "loader": "forge:obj", "model": "ndidisplays:meshes/%s.obj" % mesh, "flip_v": True, "automatic_culling": False,
        "textures": {"atlas": "ndidisplays:block/desk_gear_atlas", "particle": "ndidisplays:block/camera_dark"},
        "display": {
            "gui": {"rotation": [25, 205, 0], "scale": [gui] * 3},
            "fixed": {"rotation": [0, 180, 0], "scale": [0.8] * 3},
            "head": {"scale": [0.6] * 3},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375] * 3},
            "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4] * 3}}})


def write_json(path, data):
    with open(path, "w", newline="\n") as fh:
        json.dump(data, fh, indent=2)
        fh.write("\n")


# ------------------------------------------------------------------ textures
def atlas():
    rnd = random.Random(11)
    img = Image.new("RGB", (SIZE, SIZE), (20, 20, 22))
    d = ImageDraw.Draw(img)
    font = ImageFont.load_default()

    def grain(name, colour, noise, streak=0):
        x0, y0, x1, y1 = REG[name]
        for y in range(y0, y1):
            row = rnd.randint(-streak, streak)
            for x in range(x0, x1):
                g = row + rnd.randint(-noise, noise)
                img.putpixel((x, y), tuple(max(0, min(255, c + g)) for c in colour))
    grain("black", (40, 41, 46), 2)
    grain("alu", (128, 132, 140), 2, 4)
    grain("key", (62, 64, 71), 2)
    grain("accent", (232, 112, 38), 3)
    grain("cloth", (24, 24, 27), 3)
    grain("brass", (196, 188, 160), 5)
    grain("led_blue", (70, 160, 255), 0)
    grain("led_green", (70, 235, 120), 0)
    grain("lens", (10, 12, 24), 0)
    x0, y0, x1, y1 = REG["glass"]
    for y in range(y0, y1):
        for x in range(x0, x1):
            shine = 10 if 0 < (x - x0) + (y - y0) * 0.6 - 14 < 12 else 0
            img.putpixel((x, y), (12 + shine, 14 + shine, 19 + shine))

    def at(name):
        x0, y0, x1, y1 = REG[name]
        return x0, y0, x1 - x0, y1 - y0
    # router front: a small display, eight lit ports, a knob
    x, y, w, h = at("router_front")
    d.rectangle([x, y, x + w, y + h], fill=(26, 27, 31))
    d.rectangle([x + 6, y + 7, x + 49, y + 31], fill=(6, 26, 36), outline=(70, 74, 82))
    d.text((x + 10, y + 8), "IN > OUT", fill=(90, 215, 255), font=font)
    for k in range(5):
        d.rectangle([x + 10 + k * 7, y + 22, x + 14 + k * 7, y + 27], fill=(60, 220, 120) if k < 4 else (235, 180, 50))
    for k in range(8):
        px, py = x + 56 + k % 4 * 12, y + 7 + k // 4 * 13
        d.rectangle([px, py, px + 9, py + 10], fill=(70, 235, 130) if k in (0, 1, 2, 5) else (250, 160, 60) if k == 3 else (72, 76, 84))
        d.rectangle([px + 1, py + 1, px + 8, py + 3], fill=(200, 255, 220) if k in (0, 1, 2, 5) else (255, 220, 160) if k == 3 else (96, 100, 108))
    d.ellipse([x + 107, y + 10, x + 125, y + 28], fill=(90, 94, 102), outline=(150, 154, 162))
    d.line([x + 116, y + 19, x + 116, y + 11], fill=(240, 240, 240), width=2)
    # router back: two network sockets, power; the BNCs are modelled, seen mirrored from behind
    x, y, w, h = at("router_back")
    d.rectangle([x, y, x + w, y + h], fill=(26, 27, 31))
    for k in (0, 1):
        d.rectangle([x + 8 + k * 26, y + 8, x + 28 + k * 26, y + 28], fill=(150, 154, 160))
        d.rectangle([x + 11 + k * 26, y + 13, x + 25 + k * 26, y + 28], fill=(8, 8, 10))
        d.rectangle([x + 11 + k * 26, y + 9, x + 14 + k * 26, y + 11], fill=(90, 240, 120))
    d.ellipse([x + 60, y + 13, x + 72, y + 25], fill=(8, 8, 10), outline=(150, 154, 160))
    d.text((x + 80, y + 28), "SDI 1 2", fill=(170, 174, 182), font=font)
    x, y, w, h = at("router_top")
    d.rectangle([x, y, x + w, y + h], fill=(40, 41, 46))
    d.rectangle([x + 6, y + 48, x + 24, y + 51], fill=(232, 112, 38))
    d.text((x + 6, y + 34), "ROUTER", fill=(205, 208, 215), font=font)
    for k in range(6):
        d.rectangle([x + 8, y + 6 + k * 4, x + 55, y + 7 + k * 4], fill=(18, 18, 20))

    def fan(cx, cy, r, colour):
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(14, 14, 17), outline=colour, width=2)
        for k in range(7):
            a = k * 2 * math.pi / 7
            d.line([cx, cy, cx + (r - 4) * math.cos(a), cy + (r - 4) * math.sin(a)], fill=(52, 54, 62), width=3)
        d.ellipse([cx - 4, cy - 4, cx + 4, cy + 4], fill=(70, 72, 80))
    x, y, w, h = at("pc_front")
    d.rectangle([x, y, x + w, y + h], fill=(30, 31, 35))
    for k, colour in enumerate(((70, 190, 255), (130, 130, 255), (215, 100, 255))):
        fan(x + w // 2, y + 28 + k * 48, 21, colour)
    for yy in range(y, y + h, 3):
        d.line([x, yy, x + w, yy], fill=(26, 27, 31))
    # through the glass: board, cooler, memory, graphics card, power supply shroud
    x, y, w, h = at("pc_side")
    d.rectangle([x, y, x + w, y + h], fill=(17, 18, 23))
    d.rectangle([x + 34, y + 10, x + 112, y + 92], fill=(26, 34, 44))
    for k in range(6):
        d.line([x + 38, y + 16 + k * 12, x + 108, y + 16 + k * 12], fill=(33, 46, 60))
    fan(x + 74, y + 34, 17, (110, 150, 255))
    for k in range(4):
        d.rectangle([x + 46 - k * 4, y + 16, x + 47 - k * 4, y + 52], fill=((255, 90, 150), (200, 100, 255), (110, 140, 255), (80, 210, 255))[k])
    d.rectangle([x + 28, y + 62, x + 112, y + 78], fill=(58, 60, 68), outline=(98, 102, 112))
    d.rectangle([x + 34, y + 68, x + 78, y + 70], fill=(120, 220, 255))
    fan(x + 14, y + 22, 11, (70, 190, 255))
    fan(x + 14, y + 48, 11, (130, 130, 255))
    fan(x + 14, y + 74, 11, (215, 100, 255))
    d.rectangle([x, y + 98, x + w, y + h], fill=(36, 37, 42))
    d.rectangle([x + 84, y + 108, x + 116, y + 112], fill=(232, 112, 38))
    x, y, w, h = at("pc_back")
    d.rectangle([x, y, x + w, y + h], fill=(44, 45, 50))
    d.rectangle([x + 4, y + 4, x + 15, y + 38], fill=(120, 124, 132))
    for k, c in enumerate(((60, 120, 240), (60, 120, 240), (20, 20, 22), (20, 20, 22), (230, 60, 60))):
        d.rectangle([x + 6, y + 6 + k * 6, x + 13, y + 9 + k * 6], fill=c)
    fan(x + 32, y + 18, 12, (90, 94, 102))
    for k in range(5):
        d.rectangle([x + 5, y + 43 + k * 4, x + 42, y + 44 + k * 4], fill=(110, 114, 122))
    d.rectangle([x + 5, y + 66, x + 42, y + 84], fill=(24, 25, 28))
    d.rectangle([x + 28, y + 70, x + 39, y + 80], fill=(8, 8, 10), outline=(120, 124, 132))
    img.save(os.path.join(TEX, "desk_gear_atlas.png"))


def main():
    with open(os.path.join(MESHES, "desk_gear.mtl"), "w", newline="\n") as fh:
        fh.write("newmtl atlas\nKd 1.0 1.0 1.0\nmap_Kd #atlas\n")
    atlas()
    for name, mesh, gui in (("ndi_router", router(), 1.1), ("computer", computer(), 0.75), ("web_terminal", web_terminal(), 0.75)):
        write_obj(name, mesh)
        write_model(name, name, gui)
    whole = Mesh()
    parts = ultrawide()
    for part, mesh, shift in zip(("right", "center", "left"), parts, (16, 0, -16)):
        write_obj("ultrawide_monitor_" + part, mesh, shift=(shift, 0, 0))
        write_model("ultrawide_monitor_" + part, "ultrawide_monitor_" + part)
        whole.extend(mesh)
    write_obj("ultrawide_monitor", whole, scale=0.4)
    write_model("ultrawide_monitor", "ultrawide_monitor", 0.8)
    write_json(os.path.join(ROOT, "models", "item", "ultrawide_monitor.json"), {"parent": "ndidisplays:block/ultrawide_monitor"})
    variants = {}
    for facing, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for part in ("left", "center", "right"):
            variants["facing=%s,part=%s" % (facing, part)] = dict({"model": "ndidisplays:block/ultrawide_monitor_" + part}, **({"y": y} if y else {}))
    write_json(os.path.join(ROOT, "blockstates", "ultrawide_monitor.json"), {"variants": variants})


if __name__ == "__main__":
    main()
