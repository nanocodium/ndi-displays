"""Desk gear: NDI router, computer, web terminal."""
import math

from lib import Model, model_json


def keyboard(m, x0, x1, z0, z1, rows=5, cols=14):
    low, high = 0.28, 0.55
    m.prism("alu_dark", "x", [(0.06, z0), (low, z0), (high, z1), (0.06, z1)], x0, x1, 0.07)
    w, d = (x1 - x0 - 0.36) / cols, (z1 - z0 - 0.36) / rows
    legends = ["^<>v", "ZXCVBNM", "ASDFGHJKL", "QWERTYUIOP", "1234567890"]
    for r in range(rows):
        z, c = z0 + 0.18 + r * d, 0
        y = low + (high - low) * (z - z0) / (z1 - z0) - 0.02
        while c < cols:
            span = 6 if r == 0 and c == 4 else 1
            x = x0 + 0.18 + c * w
            accent = (r == rows - 1 and c == cols - 1) or (r == 2 and c == 0)
            top = [(y, z + 0.03), (y + 0.17, z + 0.07), (y + 0.19, z + d - 0.07), (y, z + d - 0.03)]
            m.prism("orange" if accent else "plastic_grey", "x", top, x + 0.03, x + span * w - 0.03, 0.035, 1)
            mark = cols - 2 - c
            if span == 1 and not accent and 0 <= mark < len(legends[r]) and r:
                m.text("print", legends[r][mark], (x + w / 2, y + 0.195, z + d / 2), 0.2, "up")
            c += span


def router():
    m = Model("ndi_router")
    for x in (5.1, 10.9):
        for z in (5.1, 10.9):
            m.cyl("rubber", "y", (x, 0, z), 0.5, 0, 0.32, 20)
    m.slab("alu_dark", "y", (8, 8), 8, 8, 0.9, 0.3, 2.75, 0.10, 6)
    m.slab("powder", "y", (8, 8), 7.7, 7.7, 0.8, 2.72, 3.0, 0.10, 6)
    with m.details():                                           # lid seam, vents, badge
        m.slab("void", "y", (8, 8), 8.03, 8.03, 0.92, 2.66, 2.72, 0, 6)
    for row in range(4):
        m.slots("void", "up", (5.6, 3.0, 8.4 + row * 0.62), 0.5, 0.2, 9, 0.6)
    m.text("print", "NDI ROUTER", (8, 3.0, 6.2), 0.72, "up")
    m.text("print", "SOURCE BRIDGE", (8, 3.0, 5.4), 0.46, "up")
    for x in (4.7, 11.3):
        for z in (4.7, 11.3):
            m.screw((x, 3.0, z), "y", 1, 0.17)
    # front
    m.slab("plastic", "z", (8, 1.55), 6.7, 1.95, 0.16, 3.84, 4.1, 0.05)
    m.slab("gloss", "z", (9.75, 1.6), 2.6, 1.35, 0.1, 3.78, 3.9, 0.03)
    for k in range(8):
        x, y = 7.95 - k % 4 * 0.62, 1.98 - k // 4 * 0.72
        m.box("plastic_white", x - 0.24, y - 0.24, 3.70, x + 0.24, y + 0.24, 3.9, 0.06)
        m.text("void", str(k + 1), (x, y, 3.70), 0.3, "north")
    m.lathe("alu", "z", (5.3, 1.6, 0), [(0.62, 3.9), (0.60, 3.5), (0.54, 3.36), (0.0001, 3.36)], 36, False)
    with m.details():
        for k in range(36):
            a = 2 * math.pi * k / 36
            m.cyl("alu_dark", "z", (5.3 + 0.61 * math.cos(a), 1.6 + 0.61 * math.sin(a), 0), 0.02, 3.5, 3.86, 6, 0)
        m.box("orange", 5.27, 1.8, 3.35, 5.33, 2.12, 3.37, 0)
        m.ring("print_dim", "z", (5.3, 1.6, 0), 0.74, 0.77, 3.83, 3.85, 36, 0)
    # back
    m.slab("plastic", "z", (8, 1.55), 6.7, 1.95, 0.16, 11.9, 12.16, 0.05)
    for x in (9.4, 10.6):
        m.lathe("gold", "z", (x, 1.6, 0), [(0.42, 12.1), (0.42, 12.24), (0.34, 12.27), (0.34, 12.8), (0.29, 12.84), (0.22, 12.84), (0.22, 12.4), (0.0001, 12.4)], 24, False)
        for s in (-1, 1):
            m.cyl("gold", "y", (x, 0, 12.66), 0.06, 1.6 + s * 0.32, 1.6 + s * 0.46, 8, 0)
        m.text("print", "SDI %d" % (1 if x > 10 else 2), (x, 0.84, 12.16), 0.36, "south")
    for x in (5.6, 7.0):
        m.box("steel", x - 0.55, 1.1, 12.1, x + 0.55, 2.14, 12.3, 0.05)
        with m.details():
            m.box("void", x - 0.42, 1.16, 12.29, x + 0.42, 1.86, 12.31, 0)
            for k in range(8):
                m.box("gold", x - 0.32 + k * 0.085, 1.62, 12.3, x - 0.28 + k * 0.085, 1.84, 12.32, 0)
            m.box("glow_green", x - 0.46, 1.95, 12.3, x - 0.3, 2.06, 12.32, 0)
            m.box("glow_amber", x + 0.3, 1.95, 12.3, x + 0.46, 2.06, 12.32, 0)
        m.text("print", "LAN %d" % (1 if x < 6 else 2), (x, 0.84, 12.16), 0.36, "south")
    m.cyl("gold", "z", (8.2, 1.6, 0), 0.2, 12.1, 12.3, 16)
    m.hdmi((8.2, 2.16, 12.16), 0.8)
    m.text("print", "12V", (8.2, 0.84, 12.16), 0.36, "south")
    m.finish()
    model_json("ndi_router", gui=1.15, lift=3.5)


def fan(m, axis, c, r, at, way, glow):
    """A cased fan seen through its grille: frame, lit ring, hub, swept blades."""
    pos = lambda a: at + way * a
    m.ring("plastic", axis, c, r * 0.93, r * 1.04, pos(-0.02), pos(0.05), 40)
    with m.details():
        m.cyl("void", axis, c, r * 0.93, pos(-0.03), pos(0.002), 40, 0)
        m.ring(glow, axis, c, r * 0.80, r * 0.91, pos(0.0), pos(0.02), 40, 0.004)
        i, j = [k for k in range(3) if "xyz"[k] != axis]
        for b in range(9):
            a0 = 2 * math.pi * b / 9
            line = []
            for side, sweep in ((0, 0.0), (1, 0.42)):
                steps = range(6) if side == 0 else reversed(range(6))
                for s in steps:
                    rad = r * (0.25 + 0.53 * s / 5)
                    a = a0 + sweep + 0.5 * (s / 5) ** 1.5
                    line.append((c[i] + rad * math.cos(a), c[j] + rad * math.sin(a)))
            m.prism("plastic_grey", axis, line, pos(0.0), pos(0.012), 0)
        m.cyl("plastic", axis, c, r * 0.27, pos(0), pos(0.03), 24, 0.005)
        m.cyl("print_dim", axis, c, r * 0.12, pos(0.02), pos(0.034), 24, 0)


def stand(m, x, z0, z1, w, neck, back, top, vesa):
    m.slab("alu", "y", (x, (z0 + z1) / 2), w, z1 - z0, 0.7, 0.04, 0.30, 0.10, 7)
    m.slab("rubber", "y", (x, (z0 + z1) / 2), w - 0.5, z1 - z0 - 0.5, 0.5, 0.0, 0.06, 0)
    m.prism("alu", "x", [(0.25, neck - 0.28), (0.25, neck + 0.42), (top, neck + 0.22), (top, neck - 0.18)], x - 0.75, x + 0.75, 0.12)
    m.slab("plastic", "z", (x, top - 0.7), 1.7, 1.7, 0.25, back, neck, 0.08)
    for dx in (-0.6, 0.6):
        for dy in (-0.6, 0.6):
            m.screw((x + dx, vesa + dy, back), "z", 1, 0.12)


def computer():
    m = Model("computer", 2048)
    x0, x1, z0, z1 = 12.0, 15.8, 3.9, 14.2
    for x in (x0 + 0.6, x1 - 0.6):
        for z in (z0 + 1.2, z1 - 1.2):
            m.lathe("alu", "y", (x, 0, z), [(0.34, 0.05), (0.42, 0.35)], 20)
            m.cyl("rubber", "y", (x, 0, z), 0.36, 0, 0.08, 20)
    # frame: floor, roof, inner wall, front pillar, back plate
    m.box("powder", x0, 0.35, z0 + 0.3, x1, 0.75, z1, 0.12)
    m.box("powder", x0, 9.3, z0 + 0.3, x1, 9.7, z1, 0.12)
    m.box("powder", x0, 0.6, z0 + 0.3, x0 + 0.18, 9.45, z1, 0.05)
    m.box("powder", x0 + 0.05, 0.6, z1 - 0.2, x1 - 0.1, 9.45, z1 - 0.02, 0.05)
    m.box("plastic", x0 + 0.06, 0.45, z0, x1 - 0.06, 9.6, z0 + 0.7, 0.16, 3)
    # front: three lit fans behind a mesh
    fx = (x0 + x1) / 2
    for k, glow in enumerate(("glow_violet", "glow_blue", "glow_cyan")):
        fan(m, "z", (fx, 1.95 + k * 2.95, 0), 1.36, z0, -1, glow)
    with m.details():
        for k in range(5):
            m.cyl("glow_white" if k == 0 else "void", "y", (x1 - 0.9 - k * 0.45, 0, z0 + 1.2), 0.16, 9.69, 9.715, 16, 0)
        for k in range(16):
            for j in range(5):
                m.box("void", x0 + 0.55 + j * 0.58, 9.69, 6.3 + k * 0.42, x0 + 0.98 + j * 0.58, 9.71, 6.56 + k * 0.42, 0)
    # inside, seen through the glass: board, cooler, memory, graphics card, shroud
    m.box("pcb", x0 + 0.25, 3.0, 6.6, x0 + 0.4, 9.2, 13.2, 0.03)
    with m.details():
        for k in range(46):
            a, b = (k * 37 % 61) / 61, (k * 23 % 53) / 53
            y, z = 3.2 + a * 5.7, 6.8 + b * 6.1
            m.box(("steel", "plastic", "gold", "plastic_grey")[k % 4], x0 + 0.38, y, z, x0 + 0.45, y + 0.14 + (k % 3) * 0.12, z + 0.16 + (k % 5) * 0.1, 0)
        for k in range(12):
            m.box("copper", x0 + 0.395, 3.2 + k * 0.5, 6.8, x0 + 0.405, 3.22 + k * 0.5, 13, 0)
    m.box("plastic", x0 + 0.2, 0.7, 5.0, x1 - 0.35, 2.4, z1 - 0.2, 0.10)
    m.text("orange", "STAGE//1", (x1 - 0.35, 1.5, 9.0), 0.8, "east")
    m.slab("alu", "x", (7.1, 10.2), 2.3, 2.3, 0.3, x0 + 0.4, x0 + 1.4, 0.06)
    fan(m, "x", (0, 7.1, 10.2), 0.98, x0 + 1.4, 1, "glow_cyan")
    for k in range(4):
        z = 8.1 - k * 0.32
        m.box("plastic", x0 + 0.4, 5.7, z, x0 + 1.5, 8.5, z + 0.16, 0.03)
        m.box(("glow_pink", "glow_violet", "glow_blue", "glow_cyan")[k], x0 + 1.5, 5.7, z, x0 + 1.62, 8.5, z + 0.16, 0.02)
    m.box("plastic_grey", x0 + 0.4, 3.5, 6.4, x0 + 2.7, 4.75, z1 - 0.25, 0.12)
    m.box("alu", x0 + 0.5, 4.75, 6.5, x0 + 2.6, 4.85, z1 - 0.3, 0.03)
    with m.details():
        m.box("glow_violet", x0 + 2.69, 4.45, 6.8, x0 + 2.71, 4.53, 13.4, 0)
    m.text("print", "RTX STUDIO", (x0 + 2.7, 4.05, 10), 0.55, "east")
    for k in range(3):
        m.tube("rubber", [(x0 + 1.9, 4.8, 8.6 + k * 0.28), (x0 + 1.7, 5.6, 8.9 + k * 0.3), (x0 + 0.5, 5.4, 9.2 + k * 0.3)], 0.10, 8)
    # the case's inner back fan and the glass itself: a frame with a tinted edge, left open to look in
    fan(m, "z", (x0 + 1.55, 7.2, 0), 1.2, z1 - 0.2, -1, "glow_cyan")
    for y in (0.72, 9.06):
        m.box("gloss", x1 - 0.12, y, z0 + 0.7, x1, y + 0.26, z1 - 0.02, 0.04)
    for z in (z0 + 0.7, z1 - 0.28):
        m.box("gloss", x1 - 0.12, 0.8, z, x1, 9.2, z + 0.26, 0.04)
    for y in (0.85, 9.19):
        for z in (z0 + 0.83, z1 - 0.15):
            m.screw((x1, y, z), "x", 1, 0.12)
    # back
    with m.details():
        m.box("steel", x0 + 0.35, 5.0, z1 - 0.03, x0 + 1.15, 9.1, z1 + 0.01, 0)
        for k, c in enumerate(("blue", "blue", "void", "void", "red", "red", "green", "void")):
            m.box(c, x0 + 0.5, 5.2 + k * 0.48, z1, x0 + 1.0, 5.45 + k * 0.48, z1 + 0.02, 0)
        for k in range(7):
            m.box("steel", x0 + 0.4, 2.75 + k * 0.28, z1 - 0.03, x1 - 0.5, 2.93 + k * 0.28, z1 + 0.01, 0)
        m.box("void", x0 + 0.6, 0.95, z1 - 0.03, x1 - 0.7, 2.35, z1 + 0.01, 0)
        m.box("plastic_grey", x0 + 0.8, 1.15, z1, x0 + 1.7, 2.1, z1 + 0.02, 0)
    fan(m, "z", (x0 + 2.4, 7.3, 0), 1.05, z1 - 0.02, 1, "steel")
    m.box("steel", x0 + 1.3, 2.75, z1 - 0.1, x0 + 2.9, 3.75, z1 + 0.02, 0.02)
    m.hdmi((x0 + 2.1, 3.38, z1 + 0.02), 0.9, word="HDMI")
    # monitor
    m.slab("plastic", "z", (5.95, 6.0), 11.5, 6.75, 0.12, 10.0, 10.22, 0.05)
    m.slab("alu_dark", "z", (5.95, 6.0), 11.42, 6.67, 0.14, 10.2, 10.5, 0.10)
    m.box("screen", 0.4, 2.93, 9.98, 11.5, 9.17375, 10.05, 0)
    m.slab("plastic", "z", (5.95, 5.6), 5.6, 3.6, 0.5, 10.45, 10.95, 0.16)
    m.slots("void", "south", (3.8, 7.0, 10.95), 0.28, 0.08, 14, 0.33)
    m.text("print_dim", "ProView 27", (5.95, 2.79, 10.0), 0.2, "north")
    with m.details():
        m.box("glow_green", 0.7, 2.74, 9.99, 0.9, 2.79, 10.01, 0)
    m.hdmi((4.1, 4.7, 10.95), 0.9, word="HDMI")
    stand(m, 5.95, 8.6, 12.6, 4.8, 11.5, 10.9, 6.6, 5.6)
    m.tube("rubber", [(7.2, 4.4, 11.0), (7.4, 2.2, 12.2), (8.6, 0.4, 12.9), (11.2, 0.15, 13.4), (12.6, 1.3, 14.3)], 0.10, 8)
    keyboard(m, 2.75, 10.0, 3.3, 5.9)
    m.tube("rubber", [(6.4, 0.3, 5.9), (6.6, 0.12, 7.2), (8.8, 0.1, 8.1), (11.4, 0.1, 9.6), (12.1, 0.15, 12.0)], 0.07, 6)
    # mouse on its mat
    m.slab("cloth", "y", (1.35, 4.6), 2.3, 3.5, 0.2, 0, 0.07, 0.02)
    body = [(0.07, 3.75), (0.32, 3.72), (0.50, 4.05), (0.62, 4.6), (0.56, 5.1), (0.34, 5.48), (0.07, 5.5)]
    m.prism("plastic", "x", body, 0.86, 1.84, 0.2, 3, 60)
    m.cyl("rubber", "x", (0, 0.46, 4.1), 0.14, 1.28, 1.42, 16)
    with m.details():
        m.box("void", 1.34, 0.3, 3.7, 1.36, 0.6, 4.55, 0)
        m.box("glow_cyan", 1.30, 0.585, 4.75, 1.40, 0.63, 4.85, 0)
    m.finish()
    model_json("computer", gui=0.78, lift=1.5)


def web_terminal():
    """An all-in-one touch kiosk."""
    m = Model("web_terminal")
    m.slab("gloss", "z", (8, 8.6), 15.0, 9.2, 0.5, 8.0, 8.22, 0.06, 7)
    m.slab("alu", "z", (8, 8.6), 14.94, 9.14, 0.5, 8.2, 8.85, 0.16, 7)
    m.box("screen", 0.9, 4.75, 7.98, 15.1, 12.7375, 8.05, 0)
    with m.details():
        m.cyl("void", "z", (8, 12.97, 0), 0.12, 7.99, 8.01, 20, 0)
        m.cyl("lens", "z", (8, 12.97, 0), 0.08, 7.985, 8.0, 20, 0)
        m.cyl("glow_green", "z", (7.6, 12.97, 0), 0.025, 7.99, 8.005, 10, 0)
        m.slab("print_dim", "z", (8, 4.38), 0.5, 0.06, 0.03, 7.99, 8.01, 0)
    m.slab("alu_dark", "z", (8, 7.9), 5.2, 3.8, 0.4, 8.8, 9.35, 0.14)
    m.slots("void", "south", (4.2, 12.4, 8.85), 0.34, 0.1, 18, 0.43)
    m.text("print_dim", "WEB TERMINAL", (8, 10.6, 8.85), 0.5, "south")
    with m.details():
        for k in range(5):
            m.box("void", 9.2 + k * 0.5, 6.25, 9.34, 9.55 + k * 0.5, 6.45, 9.37, 0)
    m.hdmi((6.5, 6.75, 9.35), 0.9, word="HDMI")
    stand(m, 8, 7.0, 13.2, 7.0, 10.3, 9.3, 8.8, 7.9)
    m.tube("rubber", [(9.8, 6.3, 9.3), (9.6, 3.0, 10.7), (8.9, 0.9, 11.0), (8.4, 0.35, 13.3)], 0.09, 8)
    keyboard(m, 4.2, 11.8, 3.3, 6.1)
    m.finish()
    model_json("web_terminal", gui=0.72, lift=0.5)


def switcher():
    """A production switcher: source rows, transition keys, T-bar, joystick, displays."""
    m = Model("vision_switcher")
    for x in (2.8, 13.2):
        for z in (6.0, 10.0):
            m.cyl("rubber", "y", (x, 0, z), 0.32, 0, 0.2, 16)
    m.slab("powder", "y", (8, 8), 12.8, 5.9, 0.45, 0.14, 0.95, 0.12)
    m.slab("alu_dark", "y", (8, 8), 12.5, 5.6, 0.4, 0.9, 1.32, 0.10)
    top = 1.32

    def key(x, z, w, d, colour, word=None, h=0.16):
        m.box(colour, x - w / 2, top - 0.05, z - d / 2, x + w / 2, top + h, z + d / 2, 0.05)
        if word:
            m.text("void", word, (x, top + h, z), min(w, d) * 0.55, "up")
    # the user stands at -z: program and preview rows nearest, +x on their left
    # what is lit and shown is drawn live by ControlFaces.java, which knows these places too
    for z in (5.75, 6.45):
        for k in range(10):
            key(13.75 - k * 0.66, z, 0.56, 0.56, "plastic_white", ("1", "2", "3", "4", "5", "6", "7", "8", None, "BK")[k])
    for k, word in enumerate(("MIX", "DIP", "WIPE", None, "0.5", "1.0", "2.0", None, None, "AIR")):
        key(13.75 - k * 0.66, 7.45, 0.56, 0.5, "plastic_white" if word else "plastic_grey")
        if word:
            m.text("void", word, (13.75 - k * 0.66, top + 0.16, 7.45), 0.2, "up")
        key(13.75 - k * 0.66, 8.07, 0.56, 0.5, "plastic_grey")
    for k, (word, colour) in enumerate((("CUT", "plastic_white"), ("AUTO", "plastic_white"), ("FTB", "plastic_white"))):
        key(6.35 - k * 0.0, 5.75 + k * 0.72, 0.95, 0.58, colour, None)
        m.text("void", word, (6.35, top + 0.16, 5.75 + k * 0.72), 0.3, "up")
    for k in range(3):
        for j in range(2):
            key(6.6 - j * 0.6, 8.0 + k * 0.6, 0.5, 0.48, "plastic_grey")
    # T-bar in its slot
    m.slab("plastic", "y", (4.45, 7.0), 1.3, 3.2, 0.12, top - 0.04, top + 0.08, 0.04)
    with m.details():
        for s in (-1, 1):
            m.box("void", 4.45 + s * 0.38 - 0.06, top + 0.07, 5.65, 4.45 + s * 0.38 + 0.06, top + 0.1, 8.35, 0)
        for k in range(9):
            m.box("print", 3.86, top + 0.07, 5.7 + k * 0.32, 3.98, top + 0.095, 5.73 + k * 0.32, 0)
    for s in (-1, 1):
        m.box("steel", 4.45 + s * 0.38 - 0.05, top, 6.0, 4.45 + s * 0.38 + 0.05, top + 0.95, 6.2, 0.03)
    m.cyl("plastic", "x", (0, top + 1.0, 6.1), 0.17, 3.75, 5.15, 20, 0.07)
    # joystick
    m.slab("plastic", "y", (2.6, 6.2), 1.5, 1.5, 0.3, top - 0.04, top + 0.06, 0.03)
    m.lathe("rubber", "y", (2.6, 0, 6.2), [(0.58, top), (0.52, top + 0.14), (0.36, top + 0.26), (0.24, top + 0.42)], 24)
    m.lathe("alu", "y", (2.6, 0, 6.2), [(0.16, top + 0.4), (0.15, top + 0.75), (0.27, top + 0.82), (0.29, top + 1.1), (0.2, top + 1.2), (0.0001, top + 1.2)], 24, False)
    for k in range(3):
        m.lathe("alu", "y", (2.05 + k * 0.62, 0, 7.6), [(0.22, top), (0.20, top + 0.34), (0.15, top + 0.38), (0.0001, top + 0.38)], 20, False)
        with m.details():
            m.box("orange", 2.04 + k * 0.62, top + 0.37, 7.42, 2.06 + k * 0.62, top + 0.4, 7.6, 0)
    # displays along the back, tipped towards the user
    m.prism("plastic", "x", [(top - 0.1, 9.35), (top + 0.12, 9.4), (top + 0.75, 10.2), (top + 0.7, 10.6), (top - 0.1, 10.6)], 2.0, 14.0, 0.06)
    with m.details():
        for k in range(6):
            x = 13.75 - k * 2.0
            face = [(top + 0.185, 9.46), (top + 0.205, 9.45), (top + 0.715, 10.10), (top + 0.695, 10.11)]
            m.prism("screen", "x", face, x - 1.7, x, 0)
    m.text("print", "VISION 10", (13.1, top, 8.9), 0.36, "up")
    for k in range(8):
        m.ring("gold", "z", (13.2 - k * 0.8, 0.6, 0), 0.12, 0.2, 10.9, 11.25, 14, 0.02)
    m.hdmi((6.4, 0.6, 10.95), 0.7)
    for x in (3.0, 4.2):
        m.box("steel", x, 0.35, 10.9, x + 0.8, 0.85, 11.05, 0.03)
        with m.details():
            m.box("void", x + 0.1, 0.42, 11.03, x + 0.7, 0.75, 11.06, 0)
    m.finish()
    model_json("vision_switcher", gui=0.95, lift=3.5, rotation=(40, 200, 0))


def pro_monitor():
    """Faces +z, like the monitors already placed in worlds. The glass is ProMonitorRenderer's SCR_*."""
    m = Model("pro_monitor")
    lean = math.degrees(math.atan2(0.600262 - 0.550850, 0.758614 - 0.192103))
    y0, y1 = 0.192103 * 16, 0.758614 * 16
    z0 = 0.600262 * 16
    h = (y1 - y0) / math.cos(math.radians(lean))
    with m.at((0, y0, z0), "x", -lean):
        m.box("plastic", 0.016, -0.36, -0.32, 15.984, h + 0.12, -0.012, 0.05)
        m.box("screen", 0.075, 0, -0.10, 15.925, h, 0.0, 0)
        m.box("alu_dark", 0.05, -0.33, -0.95, 15.95, h + 0.08, -0.30, 0.14)
        m.slab("plastic", "z", (8, h * 0.42), 8.0, 5.2, 0.5, -1.55, -0.9, 0.16)
        m.slots("void", "south", (4.6, -0.18, -0.01), 0.2, 0.05, 1, 1)
        m.text("print", "PRO", (8, -0.18, -0.012), 0.2, "south")
        with m.details():
            m.box("glow_green", 0.5, -0.21, -0.02, 0.62, -0.15, 0.0, 0)
            for k in range(22):
                m.box("void", 3.7 + k * 0.4, h - 0.75, -0.965, 3.98 + k * 0.4, h - 0.6, -0.94, 0)
                m.box("void", 3.7 + k * 0.4, h - 1.05, -0.965, 3.98 + k * 0.4, h - 0.9, -0.94, 0)
            for k in range(8):
                m.box("steel", 5.0 + k * 0.75, 0.0, -1.57, 5.5 + k * 0.75, 0.28, -1.54, 0)
                m.box("void", 5.06 + k * 0.75, 0.05, -1.58, 5.44 + k * 0.75, 0.22, -1.55, 0)
        m.text("print_dim", "PRO MONITOR", (8, h - 1.6, -0.95), 0.42, "north")
        for x in (0.5, 15.5):
            for y in (0.2, h - 0.5):
                m.screw((x, y, -0.95), "z", -1, 0.14)
    m.slab("alu_dark", "y", (8, 7.9), 6.0, 4.5, 0.6, 0.05, 0.32, 0.10, 7)
    m.slab("rubber", "y", (8, 7.9), 5.5, 4.0, 0.5, 0.0, 0.07, 0)
    m.prism("alu", "x", [(0.28, 6.5), (0.28, 7.4), (7.9, 7.15), (7.9, 6.6)], 7.3, 8.7, 0.14)
    m.slab("plastic", "z", (8, 6.6), 2.5, 2.5, 0.25, 7.0, 8.05, 0.08)
    for x in (7.1, 8.9):
        for y in (5.7, 7.5):
            m.screw((x, y, 7.0), "z", -1, 0.15)
    m.ring("gold", "z", (5.28, 3.52, 0), 0.14, 0.3, 7.44, 7.8, 20, 0.02)
    m.box("plastic", 4.6, 3.0, 7.74, 5.96, 4.04, 9.0, 0.08)
    m.box("plastic", 10.04, 3.0, 7.74, 11.4, 4.04, 9.0, 0.08)
    m.hdmi((10.72, 3.66, 7.74), 0.9, "north", "HDMI")
    m.tube("rubber", [(6.2, 4.0, 7.6), (6.0, 2.3, 6.6), (6.9, 0.8, 6.1), (7.4, 0.15, 5.3)], 0.11, 8)
    m.finish()
    model_json("pro_monitor", gui=0.75, lift=1.0, rotation=(25, 25, 0))


def wedge_monitor():
    """A screen in a floor wedge, facing +z. The glass is ProMonitorRenderer's WDG_*."""
    m = Model("wedge_monitor")
    lean, h = 50, 15 * 9 / 16
    m.prism("plastic", "x", [(0.25, 2.2), (4.2, 2.2), (7.2, 5.0), (7.334, 6.616), (0.906, 14.277), (0.25, 14.2)], 0.0, 16.0, 0.12)
    with m.at((0, 1.5, 13.6), "x", -lean):
        m.box("screen", 0.5, 0, -0.10, 15.5, h, 0.0, 0)
        # A raised steel lip round the glass.
        for x0, y0, x1, y1 in ((0.15, -0.5, 15.85, -0.02), (0.15, h + 0.02, 15.85, h + 0.5),
                               (0.15, -0.02, 0.48, h + 0.02), (15.52, -0.02, 15.85, h + 0.02)):
            m.box("alu_dark", x0, y0, -0.1, x1, y1, 0.08, 0.04)
        m.text("print", "STAGE", (8, -0.26, 0.082), 0.2, "south")
        with m.details():
            m.box("glow_green", 15.0, -0.3, 0.06, 15.14, -0.22, 0.09, 0)
        for x in (0.6, 15.4):
            m.screw((x, h + 0.26, 0.08), "z", 1, 0.12)
    for x in (1.0, 13.0):
        m.box("rubber", x, 0.0, 3.0, x + 2.0, 0.3, 4.2, 0.04)
        m.box("rubber", x, 0.0, 12.2, x + 2.0, 0.3, 13.4, 0.04)
    # The back: connector plate, vents and a carry handle.
    m.slab("alu_dark", "z", (5.8, 2.2), 4.2, 2.2, 0.15, 2.08, 2.3, 0.04)
    m.ring("gold", "z", (5.0, 2.2, 0), 0.14, 0.3, 1.8, 2.12, 20, 0.02)
    m.text("print", "SDI", (5.0, 2.85, 2.08), 0.25, "north")
    m.hdmi((6.8, 2.2, 2.08), 0.9, "north")
    m.text("print", "HDMI", (6.8, 2.85, 2.08), 0.25, "north")
    with m.details():
        for k in range(12):
            m.box("void", 9.2 + k * 0.45, 1.2, 2.18, 9.45 + k * 0.45, 3.4, 2.22, 0)
    m.finish()
    model_json("wedge_monitor", gui=0.75, lift=3.0, rotation=(25, 25, 0))


# 32:9 along the curve, one block high. UltrawideRenderer uses the same numbers.
CURVE_R, CURVE_Z, HALF, UW_Y0 = 44.8, 11.6, 0.545, 1.84
UW_Y1 = UW_Y0 + 2 * HALF * CURVE_R * 9 / 32


def ultrawide():
    m = Model("ultrawide_monitor")

    def arc(t, back):
        r = CURVE_R + back
        return 8 + r * math.sin(t), CURVE_Z - CURVE_R + r * math.cos(t)

    def band(mat, a, b, front, back, y0, y1, bevel, n=10):
        """A curved slab between two angles; back may depend on the angle."""
        ts = [a + (b - a) * k / n for k in range(n + 1)]
        deep = back if callable(back) else lambda t: back
        m.prism(mat, "y", [arc(t, front) for t in ts] + [arc(t, deep(t)) for t in reversed(ts)], y0, y1, bevel, 2, 40)
    edge = HALF + 0.0095
    cut = math.asin(8 / CURVE_R)
    for name, a, b in (("right", -edge, -cut), ("center", -cut, cut), ("left", cut, edge)):
        m.part(name)
        end_a, end_b = name == "right", name == "left"
        band("plastic", a, b, 0.0, 0.36, UW_Y0 - 0.30, UW_Y1 + 0.26, 0.0)
        band("alu_dark", a, b, 0.34, lambda t: 0.6 + 1.1 * max(0.0, 1 - (t / 0.4) ** 2) ** 0.7, UW_Y0 - 0.26, UW_Y1 + 0.22, 0.0)
        band("screen", max(a, -HALF), min(b, HALF), -0.02, 0.1, UW_Y0, UW_Y1, 0)
    m.part("center")
    m.text("print_dim", "ULTRA 49", (8, UW_Y0 - 0.15, 11.6), 0.2, "north")
    m.ring("glow_cyan", "z", (8, 8.6, 0), 1.75, 1.9, 13.2, 13.5, 48, 0.03)
    m.cyl("plastic", "z", (8, 8.6, 0), 2.2, 12.9, 13.35, 48, 0.12)
    m.cyl("alu", "z", (8, 8.6, 0), 1.1, 13.3, 14.3, 32, 0.1)
    m.hdmi((9.37, 8.6, 13.35), 0.48)
    for y in (10.9, 11.5, 12.1):
        with m.details():
            for k in range(13):
                m.box("void", 5.0 + k * 0.47, y, 13.22, 5.33 + k * 0.47, y + 0.2, 13.36, 0)
    m.prism("alu", "x", [(0.3, 14.1), (0.3, 15.4), (9.9, 15.1), (9.9, 14.2)], 7.1, 8.9, 0.2)
    m.slab("alu", "y", (8, 14.6), 3.0, 2.2, 0.7, 0.05, 0.42, 0.12)
    for s in (-1, 1):
        legs = [(8 + s * 0.2, 15.2), (8 + s * 1.5, 14.8), (8 + s * 7.7, 6.0), (8 + s * 7.3, 5.6), (8 + s * 6.8, 5.8), (8 + s * 0.2, 13.4)]
        m.prism("alu", "y", legs if s < 0 else legs[::-1], 0.05, 0.36, 0.1)
        m.slab("rubber", "y", (8 + s * 7.2, 6.2), 0.5, 0.5, 0.2, 0, 0.07, 0)
    m.tube("rubber", [(8.8, 6.6, 13.3), (9.4, 4.2, 14.2), (9.3, 1.8, 15.2), (9.1, 0.4, 15.7)], 0.12, 8)
    for part in ("left", "right"):
        m.part(part)
    m.finish(outputs={"ultrawide_monitor_left": (["left"], (-1, 0, 0), 1), "ultrawide_monitor_center": (["center"], (0, 0, 0), 1),
                      "ultrawide_monitor_right": (["right"], (1, 0, 0), 1),
                      "ultrawide_monitor": (["left", "center", "right"], (0, 0, 0), 0.4)})
    for part in ("", "_left", "_center", "_right"):
        model_json("ultrawide_monitor" + part, atlas="ultrawide_monitor_atlas", gui=0.85)


def rack_router():
    """The router as a RackWorks 1U rack unit (RackRouters.java has the same numbers, from RackWorks' own units):
    the panel 0.2784..15.7216 wide and 1.3968 tall from y 0, its ears' backs on the rails at z 3.31, the front at -z,
    and powerCON in and thru with the SDI sockets on the rear at z 13."""
    m = Model("ndi_router_1u")
    m.slab("powder", "z", (8, 0.6984), 15.4432, 1.3968, 0.06, 3.182, 3.31, 0.03)
    m.slab("powder", "z", (8, 0.6984), 13.9, 1.32, 0.05, 3.3, 12.87, 0.04)
    for s in (-1, 1):
        for y in (0.19, 1.206):
            m.screw((8 + s * 7.44, y, 3.182), "z", -1, 0.14)
        m.tube("alu", [(8 + s * 6.75, 0.25, 3.2), (8 + s * 6.75, 0.25, 2.8), (8 + s * 6.75, 1.15, 2.8), (8 + s * 6.75, 1.15, 3.2)], 0.07, 10, 3)
    m.text("print", "NDI ROUTER", (12.9, 0.86, 3.182), 0.36, "north")
    m.text("print_dim", "1U SOURCE BRIDGE", (12.9, 0.45, 3.182), 0.22, "north")
    m.slab("plastic", "z", (9.5, 0.70), 3.3, 1.04, 0.08, 3.08, 3.2, 0.03)
    m.slab("gloss", "z", (9.5, 0.70), 3.1, 0.86, 0.05, 3.04, 3.1, 0.02)
    for k in range(8):
        x = 7.2 - k * 0.56
        m.box("plastic_white", x - 0.22, 0.48, 2.98, x + 0.22, 0.92, 3.2, 0.05)
        m.text("void", str(k + 1), (x, 0.70, 2.98), 0.26, "north")
    m.lathe("alu", "z", (2.25, 0.70, 0), [(0.40, 3.18), (0.38, 2.86), (0.34, 2.8), (0.0001, 2.8)], 32, False)
    with m.details():
        m.box("orange", 2.22, 0.8, 2.79, 2.28, 1.04, 2.81, 0)
        for side in (-1, 1):
            for k in range(14):
                m.box("void", 8 + side * 6.95 - 0.01, 0.35, 4.6 + k * 0.5, 8 + side * 6.95 + 0.01, 1.05, 4.8 + k * 0.5, 0)
    # the rear: SDI, network, mains
    for x, words in ((1.824, "IN 1"), (2.592, "IN 2"), (3.744, "OUT")):
        m.ring("gold", "z", (x, 0.6984, 0), 0.13, 0.22, 12.6, 13.0, 24, 0.02)
        m.cyl("gold", "z", (x, 0.6984, 0), 0.035, 12.6, 12.9, 10, 0.005)
        m.text("print", words, (x, 1.14, 12.87), 0.2, "south")
    m.hdmi((4.85, 0.6984, 12.87), 0.8)
    m.text("print", "HDMI", (4.85, 1.14, 12.87), 0.2, "south")
    m.text("print_dim", "SDI", (2.79, 0.24, 12.87), 0.2, "south")
    for x in (6.4, 7.8):
        m.box("steel", x - 0.5, 0.25, 12.84, x + 0.5, 1.15, 12.92, 0.03)
        with m.details():
            m.box("void", x - 0.36, 0.34, 12.91, x + 0.36, 0.95, 12.93, 0)
    m.text("print_dim", "NETWORK", (9.5, 0.6984, 12.87), 0.2, "south")
    for x, mat in ((13.088, "blue"), (13.952, "plastic_white")):
        m.slab("plastic", "z", (x, 0.6984), 0.78, 0.94, 0.12, 12.8, 12.95, 0.03)
        m.ring(mat, "z", (x, 0.6984, 0), 0.24, 0.33, 12.85, 13.0, 28, 0.02)
        m.cyl("void", "z", (x, 0.6984, 0), 0.24, 12.86, 12.9, 24, 0)
    m.text("print_dim", "AC IN", (12.2, 0.6984, 12.87), 0.2, "south")
    m.finish()
    model_json("ndi_router_1u", gui=0.95, rotation=(20, 205, 0))


MODELS = {"ndi_router": router, "ndi_router_1u": rack_router, "computer": computer, "web_terminal": web_terminal, "vision_switcher": switcher,
          "pro_monitor": pro_monitor, "ultrawide_monitor": ultrawide,
          "wedge_monitor": wedge_monitor}
