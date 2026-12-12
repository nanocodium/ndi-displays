"""Camera rigs, drawn by their renderers: modelled in centimetres, front +z, the origin at the foot.

Part names matter: the renderers turn, light and stretch parts by name.
"""
import math

from lib import Model, model_json

CM = 0.16       # a model of one unit to the centimetre, brought to blocks


def front(m):
    """Work with the front at +z and the origin in the middle of the foot."""
    return m.at((8, 0, 8), "y", 180)


def drawn(parts=None):
    return parts, (0, 0.5 * CM - 0.5, 0), CM, True


def held(scale, middle, parts=None):
    """The item: the point at that height (cm) lands in the middle of the slot."""
    k = CM * scale
    return parts, (0, (0.5 - middle / 16) * k, 0), k, False


def lens(m, at, r, length, teeth=True, red=False):
    """A long zoom or cine lens along +z from at: rings, gear teeth, scale marks, coated front glass."""
    x, y, z = at
    c = (x, y, 0)
    m.lathe("plastic", "z", c, [(r * 0.86, z), (r * 0.94, z + length * 0.06), (r * 0.94, z + length * 0.72),
                                (r * 1.06, z + length * 0.80), (r * 1.06, z + length), (r * 0.94, z + length),
                                (r * 0.88, z + length * 0.94)], 48, False)
    for k, (a, b) in enumerate(((0.12, 0.28), (0.36, 0.52), (0.60, 0.70))):
        m.ring("rubber", "z", c, r * 0.92, r * 1.04, z + length * a, z + length * b, 48, 0.05)
        with m.details():
            if teeth:
                for i in range(52):
                    t = 2 * math.pi * i / 52
                    m.cyl("plastic_grey", "z", (x + r * 1.04 * math.cos(t), y + r * 1.04 * math.sin(t), 0), r * 0.018,
                          z + length * (a + 0.012), z + length * (b - 0.012), 5, 0)
            for i in range(16):
                t = 2 * math.pi * i / 16
                p = (x + r * 0.945 * math.cos(t), y + r * 0.945 * math.sin(t), 0)
                m.cyl("print" if i % 4 else "orange", "z", p, r * 0.012, z + length * (b + 0.015), z + length * (b + 0.05), 5, 0)
    if red:
        with m.details():
            m.ring("red", "z", c, r * 1.04, r * 1.075, z + length * 0.83, z + length * 0.85, 48, 0)
    end = z + length * 0.94
    m.lathe("lens", "z", c, [(r * 0.90, end - 0.02 * r), (r * 0.66, end + 0.02 * r), (r * 0.33, end + 0.045 * r), (0.0001, end + 0.05 * r)], 48, False)
    with m.details():
        for rad, coat in ((0.80, "lens_coat"), (0.60, "blue"), (0.40, "lens_coat"), (0.22, "void")):
            m.ring(coat, "z", c, r * (rad - 0.035), r * rad, end - 0.02 * r, end + 0.052 * r, 48, 0)


def wrapped(m, mat, words, r, y, size):
    """Lettering round a drum, read from +z."""
    step = size * 0.66
    for i, letter in enumerate(words):
        with m.at((0, 0, 0), "y", math.degrees((i - (len(words) - 1) / 2) * step / r)):
            m.text(mat, letter, (0, y, r - 0.02), size, "south", depth=0.16)


def cine_head(m, scale, part="head_camera", tally="head_tally"):
    """A compact cinema camera on a remote head, 17 cm wide; the tilt axis passes through the origin."""
    with m.at(scale=scale):
        m.part(part, 300)
        m.slab("powder", "z", (0, 0), 15.6, 14.0, 1.2, -13.5, 9.0, 0.35)
        m.slab("alu_dark", "z", (0, 0), 16.2, 14.6, 1.4, -8.6, -7.4, 0.2)
        m.slab("plastic", "z", (0, 0), 13.6, 12.4, 1.0, -15.8, -13.3, 0.3)            # battery plate
        m.slab("plastic_grey", "z", (0, -0.6), 11.0, 9.6, 0.8, -18.2, -15.7, 0.4)
        m.text("print", "14.8V 98Wh", (0, -0.6, -18.2), 1.3, "north")
        with m.details():
            for k in range(4):
                m.box("glow_green", -2.2 + k * 1.1, 3.0, -18.24, -1.6 + k * 1.1, 3.4, -18.1, 0)
        for s, face in ((-1, "west"), (1, "east")):
            m.slots("void", face, (s * 7.8, -3.6, -5.6), 1.2, 5.4, 8, 1.55)
            m.text("print", "CINE 4K", (s * 7.8, 3.6, 2.4), 1.7, face)
        m.ring("steel", "z", (0, 0, 0), 4.3, 5.6, 8.6, 10.3, 44, 0.12)
        for k in range(4):
            a = math.pi * (k + 0.5) / 2
            m.screw((6.3 * math.cos(a) * 1.02, 6.0 * math.sin(a) * 0.95, 9.0), "z", 1, 0.45)
        lens(m, (0, 0, 9.8), 4.7, 13.0, True, True)
        m.box("alu_dark", -2.2, 7.0, -10.5, 2.2, 8.1, 4.5, 0.25)                     # cheese plate
        with m.details():
            for k in range(6):
                m.cyl("void", "y", (0, 0, -9 + k * 2.5), 0.42, 8.0, 8.15, 14, 0)
        m.tube("rubber", [(-4, 4.2, -15.9), (-6.6, 6.6, -17.6), (-9.0, 4.0, -15.0), (-8.6, -1.0, -10.0)], 0.4, 7)
        # focus motor on a rod
        m.cyl("steel", "z", (6.2, -8.0, 0), 0.75, 3.0, 21.5, 16)
        m.cyl("steel", "z", (-6.2, -8.0, 0), 0.75, 3.0, 21.5, 16)
        m.slab("alu_dark", "z", (0, -8.0), 15.0, 2.4, 0.8, 6.0, 8.2, 0.2)
        m.slab("powder_grey", "y", (6.4, 15.6), 3.4, 5.4, 0.8, -7.6, -1.2, 0.25)
        m.cyl("orange", "z", (5.4, 0.2, 0), 1.3, 14.2, 15.6, 24, 0.1)
        m.part(tally, 300)
        m.slab("glow_red", "z", (0, 8.7), 5.0, 1.8, 0.6, -8.2, -6.4, 0.3)


def broadcast():
    m = Model("broadcast_camera", 2048, cm=True)
    with front(m):
        # --- tripod: carbon legs, floor spreader; the column stands on z -2.15
        zc = -2.15
        for i in range(3):
            with m.at((0, 0, zc), "y", 120 * i):
                m.part("tripod")
                for s in (-1, 1):
                    m.tube("plastic", [(s * 1.9, 72.5, 5.2), (s * 1.9, 33.0, 29.5)], 1.15, 14, 0)
                    with m.details():
                        m.tube("print", [(s * 1.9, 66.0, 9.2), (s * 1.9, 65.4, 9.57)], 1.19, 14, 0)
                m.tube("alu", [(0, 44.0, 22.7), (0, 4.0, 47.3)], 1.1, 14, 0)
                for y, z in ((71.8, 5.6), (36.2, 27.5)):
                    m.box("alu_dark", -3.6, y - 2.6, z - 2.2, 3.6, y + 2.6, z + 2.2, 0.7)
                m.cyl("plastic", "x", (0, 36.2, 30.4), 1.3, -1.7, 1.7, 18)
                m.box("orange", -0.8, 33.2, 30.6, 0.8, 36.0, 31.8, 0.3)
                m.cyl("steel", "x", (0, 72.6, 5.4), 1.0, -4.1, 4.1, 18)
                m.lathe("rubber", "y", (0, 0, 48.0), [(3.5, 0), (3.7, 0.7), (3.1, 2.2), (1.5, 4.2)], 24)
                m.part("spreader")
                m.box("alu_dark", -1.0, 11.8, 1.0, 1.0, 13.6, 25.0, 0.3)
                m.box("alu", -0.6, 12.1, 22.0, 0.6, 13.3, 42.6, 0.2)
                m.cyl("plastic", "y", (0, 0, 24.0), 1.5, 11.2, 14.4, 18, 0.2)
                m.box("alu_dark", -1.8, 10.8, 41.0, 1.8, 14.6, 43.6, 0.4)
        m.part("spreader")
        m.cyl("alu_dark", "y", (0, 0, zc), 3.4, 11.0, 14.4, 28, 0.4)
        m.part("tripod")
        m.lathe("alu_dark", "y", (0, 0, zc), [(5.4, 69.0), (7.4, 70.5), (7.8, 75), (7.8, 79), (7.2, 80.6), (4.0, 80.6)], 44)
        m.lathe("alu", "y", (0, 0, zc), [(4.0, 80), (4.0, 82.4), (8.0, 82.8), (8.2, 86.8), (7.2, 87.6)], 44)
        with m.at((0, 0, zc)):
            wrapped(m, "print", "CARBON 100", 7.8, 76.8, 1.7)
        # --- fluid head
        m.part("head_fluid")
        m.lathe("powder", "y", (0, 0, zc), [(8.6, 87.6), (9.6, 88.4), (9.6, 91.6), (8.8, 92.6)], 48)
        with m.details():
            m.ring("yellow", "y", (0, 0, zc), 9.5, 9.64, 89.6, 90.0, 48, 0)
            for k in range(24):
                a = 2 * math.pi * k / 24
                m.box("print", 9.58 * math.cos(a) - 0.1, 90.3, zc + 9.58 * math.sin(a) - 0.1, 9.58 * math.cos(a) + 0.1, 91.2, zc + 9.58 * math.sin(a) + 0.1, 0)
        m.prism("powder", "x", [(92.2, zc - 8.0), (92.2, zc + 7.6), (97.0, zc + 6.6), (102.5, 2.6), (104, -3.65), (102.5, -9.8), (97.0, zc - 7.4)], -7.4, 7.4, 1.2, 3)
        for s in (-1, 1):
            m.cyl("alu_dark", "x", (0, 97.5, -3.65), 5.6, s * 7.2, s * 9.2, 40, 0.4)
            m.ring("rubber", "x", (0, 97.5, -3.65), 4.4, 5.9, s * 8.0, s * 9.0, 40, 0.1)
            m.text("print", "TILT", (s * 9.2, 99.4, -3.65), 1.6, "east" if s > 0 else "west")
            for k in range(8):
                a = 2 * math.pi * k / 8
                m.screw((s * 9.2, 97.5 + 3.4 * math.sin(a), -3.65 + 3.4 * math.cos(a)), "x", s, 0.34)
        m.cyl("red", "x", (0, 97.5, -3.65), 1.9, 9.1, 11.8, 24, 0.3)
        m.box("alu_dark", -7.0, 103.0, -20.0, 7.0, 105.4, 12.5, 0.6)
        m.box("alu", -2.8, 105.2, -18.4, 2.8, 106.2, 11.0, 0.3)
        m.cyl("red", "x", (0, 104.2, -14.0), 1.7, -10.6, -6.8, 20, 0.3)
        m.lathe("glow_green", "y", (4.2, 0, zc + 6.6), [(1.0, 93.5), (1.0, 94.6), (0.0001, 94.9)], 18, False)
        for s in (-1, 1):
            m.part("pan_bars")
            m.cyl("alu_dark", "x", (0, 97.5, -11.0), 2.6, s * 8.6, s * 12.0, 28, 0.3)
            m.tube("alu", [(s * 10.4, 97.5, -11.0), (s * 14.0, 88.0, -26.0), (s * 19.6, 74.6, -44.0)], 1.0, 14, 5)
            m.tube("rubber", [(s * 18.6, 77.2, -40.4), (s * 20.4, 72.4, -47.0), (s * 21.2, 70.0, -50.2)], 1.6, 16, 4)
        m.part("pan_bars")
        m.slab("plastic", "z", (21.0, 74.2), 4.4, 6.0, 1.2, -46.0, -41.4, 0.5)               # zoom demand
        m.box("red", 20.2, 77.0, -45.0, 21.8, 78.0, -43.0, 0.3)
        m.tube("rubber", [(20.0, 76.0, -41.4), (15.0, 84.0, -30.0), (10.0, 92.0, -20.0), (7.4, 100.0, -13.0)], 0.35, 7)

        # --- camera: body
        m.part("body")
        y0, y1 = 106.2, 131.4
        mid = (y0 + y1) / 2
        m.slab("powder_grey", "z", (0, mid), 26.0, 25.0, 2.6, -33.0, 21.0, 0.7)
        m.slab("powder", "z", (0, mid), 27.4, 26.0, 3.0, 13.0, 24.6, 0.9)
        m.slab("powder", "z", (0, mid), 26.8, 25.6, 2.8, -34.0, -27.6, 0.7)
        m.ring("steel", "z", (0, 118.5, 0), 6.0, 8.0, 24.2, 26.8, 52, 0.2)
        # operator side (+x): panel with keys, knobs under a guard, card door
        m.slab("plastic", "x", (119.0, -9.5), 18.0, 31.0, 1.0, 12.9, 13.9, 0.3)
        for k in range(3):
            c = (0, 124.4, -2.0 - k * 4.4)
            m.cyl("alu", "x", c, 1.35, 13.6, 15.6, 26, 0.25)
            with m.details():
                m.box("orange", 15.55, 124.4, c[2] - 0.12, 15.66, 125.6, c[2] + 0.12, 0)
            m.text("print", "CH%d" % (k + 1), (13.9, 121.8, c[2]), 1.0, "east")
        for r in range(2):
            for k in range(4):
                z = -1.4 - k * 3.6
                m.box("plastic_grey" if (r, k) != (0, 2) else "glow_white", 13.7, 117.0 - r * 3.4, z - 1.2, 14.6, 119.0 - r * 3.4, z + 1.2, 0.25)
        m.text("print", "GAIN   WB   SHUT   ND", (13.9, 111.6, -7.0), 1.2, "east")
        m.slab("screen", "x", (119.0, -20.0), 9.0, 7.4, 0.5, 13.8, 14.1, 0)
        with m.details():
            for k in range(4):
                for c in range(9 - k):
                    m.box("glow_green" if c < 5 else "glow_amber", 14.05, 121.6 - k * 1.6, -17.2 - c * 0.62, 14.14, 122.4 - k * 1.6, -16.8 - c * 0.62, 0)
        m.text("glow_white", "00:42:17", (14.1, 115.8, -20.0), 1.3, "east")
        m.text("print", "PRO 4K  HDR", (13.0, 128.4, -10.0), 2.4, "east")
        # other side: cooling, maker's plate, shoulder of the tape-era door
        for r in range(4):
            m.slots("void", "west", (-13.0, 110.6 + r * 3.8, -26.0), 2.6, 1.5, 6, 3.6)
        m.slab("alu_dark", "x", (120.0, 4.6), 15.0, 12.0, 1.2, -13.5, -12.9, 0.2)
        m.text("print", "4K", (-13.5, 121.6, 4.6), 5.6, "west")
        m.text("print", "PRO 4K  HDR", (-13.0, 128.4, -12.0), 2.4, "west")
        # rear: battery, connectors, return feed
        m.slab("plastic", "z", (0, 120.4), 19.0, 18.4, 1.4, -35.4, -33.6, 0.3)
        m.slab("plastic_grey", "z", (0, 120.0), 18.0, 17.0, 1.6, -40.8, -35.2, 0.8)
        m.text("print", "HC-150", (0, 121.6, -40.8), 2.8, "north")
        m.text("print_dim", "Li-ion 14.8V 150Wh", (0, 118.0, -40.8), 1.35, "north")
        for k, x in enumerate((9.0, 3.0, -3.2, -8.2)):
            m.ring("gold" if k > 1 else "steel", "z", (x, 109.0, 0), 0.9, 1.5, -35.2, -33.8, 22, 0.1)
            with m.details():
                m.cyl("void", "z", (x, 109.0, 0), 0.95, -34.06, -34.0, 18, 0)
        # handle, mic, shoe
        m.tube("powder", [(0, 131.0, -22.0), (0, 137.4, -22.4), (0, 140.6, -18.6), (0, 141.0, -4.0), (0, 140.6, 8.6), (0, 137.4, 12.6), (0, 131.0, 12.8)], 2.0, 18, 4)
        m.tube("rubber", [(0, 140.8, -15.0), (0, 141.0, -4.0), (0, 140.8, 5.0)], 2.3, 18, 3)
        m.box("steel", -1.9, 142.8, 0.8, 1.9, 143.8, 7.6, 0.2)
        m.ring("plastic", "z", (7.5, 141.3, 0), 1.9, 2.9, 5.0, 6.6, 28, 0.15)
        m.box("plastic", 1.0, 139.4, 5.0, 5.4, 141.4, 6.6, 0.3)
        m.cyl("plastic", "z", (7.5, 141.3, 0), 1.3, 2.0, 22.0, 24, 0.2)
        m.cyl("cloth", "z", (7.5, 141.3, 0), 2.3, 18.0, 40.4, 28, 1.6)
        m.tube("rubber", [(7.5, 141.3, 2.2), (6.6, 139.0, -3.0), (4.0, 134.0, -4.0), (3.0, 131.0, -5.0)], 0.35, 7)
        # viewfinder out to the operator's side, its screen looking back
        m.cyl("alu_dark", "y", (12.0, 0, -17.2), 1.6, 130.6, 138.0, 22, 0.3)
        m.tube("alu_dark", [(12.0, 136.4, -17.2), (19.0, 136.4, -17.2), (25.6, 135.8, -19.4)], 1.2, 14, 4)
        m.slab("plastic", "z", (26.0, 135.6), 18.0, 12.6, 1.4, -27.6, -21.6, 0.5)
        m.slab("screen", "z", (26.0, 135.9), 15.6, 9.0, 0.4, -27.75, -27.4, 0)
        with m.details():
            # the picture: sky over a stage, with frame lines
            m.box("blue", 18.6, 136.4, -27.8, 33.4, 140.0, -27.72, 0)
            m.box("plastic_grey", 18.6, 131.8, -27.8, 33.4, 136.4, -27.72, 0)
            for x, c in ((21.0, "glow_violet"), (24.4, "glow_blue"), (27.8, "glow_pink"), (31.2, "glow_amber")):
                m.prism(c, "z", [(x, 139.8), (x + 0.5, 139.8), (x + 1.7, 133.6), (x - 1.2, 133.6)], -27.84, -27.78, 0)
            for x in (20.0, 31.8):
                m.box("print", x, 132.6, -27.86, x + 0.14, 139.2, -27.8, 0)
            for y in (132.6, 139.2):
                m.box("print", 20.0, y, -27.86, 31.94, y + 0.14, -27.8, 0)
        for x0, y0_, x1, y1_ in ((16.6, 141.6, 35.4, 142.4), (16.6, 130.0, 17.4, 142.4), (34.6, 130.0, 35.4, 142.4)):
            m.box("plastic", x0, y0_, -32.0, x1, y1_, -26.8, 0.2)
        for k in range(4):
            m.box("plastic_grey", 20.0 + k * 3.2, 129.9, -28.0, 22.2 + k * 3.2, 130.9, -27.4, 0.15)
        # long broadcast lens with its servo grip
        lens(m, (0, 118.5, 26.0), 7.2, 25.6, True, True)
        m.slab("powder_grey", "z", (-10.2, 117.0), 6.0, 12.0, 2.2, 28.0, 43.0, 0.9)
        m.box("plastic", -13.8, 119.4, 32.0, -12.9, 122.0, 40.0, 0.3)
        m.text("print", "T", (-13.2, 115.6, 40.6), 1.4, "west")
        m.text("print", "W", (-13.2, 115.6, 31.0), 1.4, "west")
        m.tube("rubber", [(-10.0, 112.0, 30.0), (-9.6, 109.4, 26.0), (-9.0, 109.4, 22.0), (-8.6, 111.0, 20.6)], 0.5, 8)
        for k in range(4):
            a = math.pi * (k + 0.5) / 2
            m.screw((10.6 * math.cos(a), 118.8 + 10.2 * math.sin(a), 24.6), "z", 1, 0.6)
        # tally housing on the shoe
        m.box("plastic", -4.4, 143.6, 2.0, 4.4, 145.4, 8.6, 0.5)
        m.box("plastic", -5.4, 151.2, 1.6, 5.4, 152.6, 9.2, 0.4)
        m.box("plastic", -5.2, 145.0, 1.8, 5.2, 151.8, 3.0, 0.2)
        m.part("tally_lamp")
        m.slab("glow_red", "z", (0, 148.3), 9.4, 5.8, 1.0, 2.8, 7.8, 0.4)
        m.text("print", "2", (0, 148.3, 7.8), 4.6, "south")
        m.part("battery_led")
        for k in range(4):
            m.box("glow_green", -5.4 + k * 1.7, 125.2, -41.0, -4.2 + k * 1.7, 126.0, -40.6, 0)
        m.part("side_led")
        m.cyl("glow_red", "x", (0, 127.4, -24.0), 0.6, 13.0, 13.4, 16, 0.1)
    m.finish("entity", far=0.3, outputs={"broadcast_camera": drawn(), "broadcast_camera_item": held(0.62, 78)})
    m.finish_copy("broadcast_camera_atlas")
    model_json("broadcast_camera", "broadcast_camera_item", gui=0.9, folder="item")


def ptz():
    m = Model("ptz_camera", 2048, cm=True)
    with front(m):
        m.part("base_body")
        m.cyl("rubber", "y", (0, 0, 0), 20.5, 0, 1.4, 64, 0.4)
        m.lathe("plastic_white", "y", (0, 0, 0), [(21.6, 1.2), (23.0, 2.8), (23.0, 12.2), (22.2, 15.4), (19.6, 17.3), (17.0, 17.5)], 64)
        with m.details():
            m.ring("plastic_grey", "y", (0, 0, 0), 22.9, 23.06, 6.2, 6.5, 64, 0)
        wrapped(m, "plastic_grey", "PTZ 4K60", 23.0, 10.4, 2.8)
        # rear connector field, cut flat into the drum
        m.slab("plastic", "z", (0, 8.2), 26.0, 10.6, 1.0, -22.9, -18.0, 0.3)
        for x, w, h, c in ((9.4, 2.4, 2.2, "steel"), (5.6, 2.4, 2.2, "steel"), (1.4, 3.0, 1.2, "steel"), (-2.6, 2.2, 1.4, "steel")):
            with m.details():
                m.box(c, x - w / 2, 7.2, -22.96, x + w / 2, 7.2 + h, -22.8, 0)
                m.box("void", x - w / 2 + 0.25, 7.4, -23.0, x + w / 2 - 0.25, 7.0 + h, -22.85, 0)
        m.ring("gold", "z", (-6.4, 8.2, 0), 0.7, 1.15, -24.4, -22.8, 20, 0.1)
        m.ring("gold", "z", (-9.6, 8.2, 0), 0.7, 1.15, -24.4, -22.8, 20, 0.1)
        for x, w in ((9.4, "LAN"), (5.6, "CTRL"), (1.4, "HDMI"), (-2.6, "USB"), (-6.4, "SDI"), (-9.6, "REF")):
            m.text("print", w, (x, 5.0, -22.9), 1.1, "north")
        m.part("base_led")
        m.slab("glow_green", "z", (0, 7.6), 5.0, 0.8, 0.4, 22.6, 23.14, 0)
        m.part("base_turntable")
        m.cyl("plastic_grey", "y", (0, 0, 0), 16.6, 17.2, 19.4, 64, 0.4)
        # yoke: two arms rising round the head
        m.part("yoke")
        m.lathe("plastic_white", "y", (0, 0, 0), [(16.4, 19.2), (17.0, 20.2), (16.4, 22.2), (14.0, 23.0)], 64)
        for s in (-1, 1):
            m.slab("plastic_white", "x", (33.4, -1.4), 27.0, 11.5, 5.2, s * 12.4, s * 16.8, 1.1, 8)
            m.cyl("plastic_grey", "x", (0, 42.0, -1.4), 4.6, s * 16.4, s * 17.2, 40, 0.3)
            with m.details():
                m.ring("plastic_white", "x", (0, 42.0, -1.4), 2.9, 3.2, s * 17.1, s * 17.24, 36, 0)
        # head: a rounded barrel on the yoke's axle
        m.part("head")
        m.lathe("plastic_white", "z", (0, 42.0, 0), [(6.0, -15.6), (9.4, -14.6), (10.8, -12.0), (11.2, -4.0), (11.2, 6.0), (10.8, 9.6), (10.2, 10.8)], 56)
        m.cyl("plastic_grey", "x", (0, 42.0, -1.4), 3.6, -12.8, 12.8, 36, 0.2)
        m.text("plastic_grey", "30x", (0, 53.15, 2.0), 2.6, "up")
        with m.details():
            m.ring("plastic_grey", "z", (0, 42.0, 0), 11.1, 11.26, -4.5, -4.2, 56, 0)
            for k in range(9):
                m.slab("void", "z", (0, 46.0 - k), 9.0 - abs(k - 4) * 0.8, 0.45, 0.2, -15.7, -15.5, 0)
        m.part("lens")
        m.lathe("gloss", "z", (0, 42.0, 0), [(10.2, 10.4), (10.2, 13.0), (9.6, 13.6), (8.2, 13.6), (7.4, 11.4)], 56, False)
        m.lathe("lens", "z", (0, 42.0, 0), [(7.8, 11.2), (6.0, 12.6), (3.0, 13.5), (0.0001, 13.8)], 56, False)
        with m.details():
            for a, b, c in ((6.2, 6.7, "lens_coat"), (4.4, 4.8, "blue"), (2.6, 2.9, "lens_coat")):
                m.ring(c, "z", (0, 42.0, 0), a, b, 12.0, 13.75, 56, 0)
            m.cyl("glow_green", "z", (6.2, 49.2, 0), 0.0001 + 0.35, 13.5, 13.66, 12, 0)
    m.finish("entity", far=0.3, outputs={"ptz_camera": drawn(), "ptz_camera_item": held(1.5, 27)})
    m.finish_copy("ptz_camera_atlas")
    model_json("ptz_camera", "ptz_camera_item", gui=0.72, folder="item")


def jib():
    """Boom sections are 70 cm long, repeated and fitted to the arm's length by the renderer."""
    m = Model("jib_camera", 2048, cm=True)
    with front(m):
        m.part("base")
        # wheeled base with levelling jacks, column up to the fulcrum
        for s in (-1, 1):
            with m.at((0, 0, 0), "y", 45 * s):
                m.slab("powder", "z", (0, 12.0), 12.0, 7.0, 1.6, -54.0, 54.0, 0.5)
                for e in (-1, 1):
                    m.slab("yellow", "z", (0, 12.0), 12.6, 7.6, 1.8, e * 47.0, e * 52.6, 0.3)
                    m.cyl("steel", "y", (0, 0, e * 43.0), 1.3, 2.0, 24.0, 18)
                    m.cyl("alu_dark", "y", (0, 0, e * 43.0), 4.6, 0.0, 2.2, 28, 0.5)
                    m.box("alu", -4.4, 23.0, e * 43.0 - 0.7, 4.4, 24.2, e * 43.0 + 0.7, 0.3)
                    m.cyl("rubber", "x", (0, 7.0, e * 33.0), 7.0, -10.4, -6.6, 36, 0.9)
                    m.cyl("alu", "x", (0, 7.0, e * 33.0), 3.8, -10.7, -6.4, 24, 0.2)
        m.lathe("powder", "y", (0, 0, 0), [(19.0, 8.0), (19.0, 17.0), (15.0, 20.0), (12.0, 21.0)], 44, bevel=0.3)
        m.slab("powder_grey", "y", (0, 0), 19.0, 19.0, 3.0, 20.0, 88.0, 0.6)
        for s, f in ((1, "east"), (-1, "west")):
            m.text("print", "JIB CRANE", (s * 9.5, 56.0, 0), 4.2, f, turn=90)
            m.slots("void", f, (s * 9.5, 26.0, -5.0), 1.0, 5.0, 6, 2.0)
        m.slab("plastic", "z", (0, 66.0), 13.0, 17.0, 1.0, -11.2, -9.2, 0.3)
        m.slab("screen", "z", (0, 69.5), 10.0, 6.4, 0.4, -11.35, -11.0, 0)
        m.text("glow_cyan", "BAL OK", (0, 69.5, -11.35), 2.2, "north")
        for k in range(3):
            m.cyl(("glow_green", "glow_amber", "glow_red")[k], "z", (3.6 - k * 3.6, 61.4, 0), 1.1, -11.9, -11.0, 20, 0.2)
        m.cyl("steel", "y", (0, 0, 0), 8.2, 87.5, 95.6, 36, 0.4)
        # --- fulcrum, turning with the arm: a fork round the boom; origin at the pivot (105 cm)
        m.part("fulcrum", -300)
        m.cyl("alu_dark", "y", (0, 0, 0), 11.0, -10.4, -7.4, 40, 0.4)
        for s in (-1, 1):
            m.prism("powder", "x", [(-8.0, -9.0), (-8.0, 9.0), (2.0, 7.0), (6.4, 3.4), (6.4, -3.4), (2.0, -7.0)], s * 7.2, s * 9.6, 0.4)
            m.cyl("alu", "x", (0, 0, 0), 4.2, s * 9.2, s * 11.4, 32, 0.4)
            m.cyl("red", "x", (0, 0, 0), 2.0, s * 11.2, s * 12.6, 24, 0.3)
        m.cyl("steel", "x", (0, 0, 0), 2.2, -9.0, 9.0, 24)
        # --- boom: four tubes with lattice bracing, one 70 cm bay from z 0
        m.part("boom", -400)
        r = 4.4
        for x in (-r, r):
            for y in (-r, r):
                m.cyl("alu", "z", (x, y, 0), 1.35, 0.0, 70.0, 16, 0)
        for z, flip in ((0.0, 1), (35.0, -1)):
            for x in (-r, r):
                m.tube("alu", [(x, -r * flip, z + 1.5), (x, r * flip, z + 33.5)], 0.6, 8, 0)
            for y in (-r, r):
                m.tube("alu", [(-r * flip, y, z + 1.5), (r * flip, y, z + 33.5)], 0.6, 8, 0)
            m.slab("alu_dark", "z", (0, 0), 11.6, 11.6, 1.6, z + 0.2, z + 1.4, 0.2)
        m.tube("rubber", [(0.9, 6.4, 0), (1.3, 6.5, 24), (0.6, 6.4, 48), (0.9, 6.4, 70)], 0.7, 8, 3)
        m.tube("rubber", [(-0.9, 6.3, 0), (-0.5, 6.4, 20), (-1.2, 6.4, 46), (-0.9, 6.3, 70)], 0.5, 8, 3)
        for z in (17.0, 52.0):
            m.box("orange", -2.2, 5.6, z, 2.2, 7.4, z + 1.2, 0.2)
        # --- tail: weight bar and iron plates (z measured from the pivot)
        m.part("weights", -500)
        m.cyl("steel", "z", (0, 0, 0), 2.0, -112.0, -86.0, 24, 0.2)
        for k in range(5):
            m.cyl("rubber", "z", (0, 0, 0), 16.0, -108.4 + k * 3.7, -105.0 + k * 3.7, 56, 0.6)
            with m.details():
                m.ring("print", "z", (0, 0, 0), 13.4, 13.8, -108.5 + k * 3.7, -108.3 + k * 3.7, 56, 0)
        m.ring("yellow", "z", (0, 0, 0), 14.6, 16.3, -109.6, -108.2, 56, 0.2)
        m.text("print", "20 KG", (0, 8.4, -108.42), 4.2, "north")
        m.cyl("red", "z", (0, 0, 0), 4.0, -112.6, -109.0, 28, 0.6)
        m.box("alu_dark", -7.0, -7.0, -89.6, 7.0, 7.0, -87.6, 0.5)
        # --- operator's seat; origin under the pivot, at the seat pan
        m.part("seat", 500)
        m.slab("leather", "y", (0, 0), 36.0, 34.0, 6.0, 0.0, 6.0, 1.8, 7)
        m.slab("leather", "z", (0, 22.0), 34.0, 28.0, 7.0, -19.5, -14.0, 1.8, 7)
        m.prism("alu_dark", "x", [(-2.0, -14), (1.0, -19), (30.0, -22), (30.0, -20.4), (2.0, -17.4), (0.6, -12)], -4.0, 4.0, 0.4)
        m.slab("alu_dark", "y", (0, 0), 24.0, 24.0, 3.0, -2.6, 0.2, 0.4)
        m.cyl("steel", "y", (0, 0, 0), 4.2, -30.5, -2.0, 28)
        m.slab("powder", "y", (0, 0), 26.0, 26.0, 4.0, -34.0, -30.0, 0.6)
        m.slab("powder", "y", (0, 20.0), 12.0, 40.0, 2.0, -34.0, -31.0, 0.5)
        for s in (-1, 1):                                                                # out from under the fulcrum
            m.tube("powder", [(s * 8.0, -32.2, -8.0), (s * 8.0, -32.2, 44.0), (s * 8.0, -20.0, 70.0), (s * 8.0, 20.0, 136.0), (s * 8.0, 25.5, 152.0)], 2.2, 14, 4)
        m.slab("alu_dark", "y", (0, 32.0), 34.0, 16.0, 2.0, -31.2, -29.6, 0.3)
        with m.details():
            for k in range(8):
                m.box("yellow" if k % 2 else "void", -16 + k * 4, -29.64, 38.4, -12 + k * 4, -29.56, 39.8, 0)
        for s in (-1, 1):
            m.tube("alu_dark", [(s * 15.0, 0.0, -6.0), (s * 20.0, 6.0, -6.0), (s * 20.0, 14.0, -2.0)], 1.2, 12, 4)
            m.slab("leather", "y", (s * 20.0, 5.0), 6.4, 22.0, 2.6, 13.6, 16.4, 0.8)
        m.slab("plastic", "y", (-20.0, 19.0), 10.0, 12.0, 1.4, 13.6, 17.0, 0.5)
        m.lathe("rubber", "y", (-20.0, 0, 19.0), [(2.6, 17.0), (1.8, 18.6), (1.0, 20.0)], 20)
        m.lathe("plastic", "y", (-20.0, 0, 19.0), [(0.8, 19.6), (0.8, 22.4), (1.9, 23.6), (2.0, 26.4), (1.0, 27.4)], 20)
        m.slab("plastic", "y", (20.0, 19.0), 12.0, 13.0, 1.4, 13.6, 16.6, 0.5)
        m.slab("screen", "y", (20.0, 20.0), 9.6, 7.0, 0.5, 16.4, 16.7, 0)
        m.text("glow_cyan", "JIB", (20.0, 16.7, 20.0), 2.6, "up")
        # --- head hung from the tip; turns with pan. Origin at the tip
        m.part("head_yoke", 400)
        m.cyl("alu_dark", "y", (0, 0, 0), 4.6, -5.0, 3.6, 36, 0.6)
        m.cyl("powder", "y", (0, 0, 0), 5.8, -8.4, -4.6, 40, 0.6)
        m.slab("powder", "y", (0, 0), 25.0, 7.0, 2.6, -10.2, -8.0, 0.5)
        for s in (-1, 1):
            m.slab("powder", "x", (-13.6, 0), 11.6, 7.0, 3.0, s * 9.8, s * 12.2, 0.5)
            m.cyl("alu_dark", "x", (0, -17.5, 0), 3.0, s * 8.0, s * 13.2, 28, 0.4)
        cine_head(m, 0.72)
    item = ("base", "fulcrum", "weights")
    m.finish("entity", far=0.3, outputs={"jib_camera": drawn(), "jib_camera_item": held(1.05, 48, ["base"])})
    m.finish_copy("jib_camera_atlas")
    model_json("jib_camera", "jib_camera_item", "jib_camera_atlas", gui=0.62, folder="item")


def track_rig():
    """A motion control robot on rails. Parts are told apart by what moves them."""
    m = Model("track_camera", 2048, cm=True)
    with front(m):
        m.part("station", -300)
        m.lathe("powder", "y", (0, 0, 0), [(15.4, 0), (15.8, 1.0), (14.6, 4.6), (12.0, 5.0)], 44)
        m.ring("glow_cyan", "y", (0, 0, 0), 8.0, 9.0, 4.9, 5.14, 44, 0)
        # --- dolly, y 0 at the bottom of the wheels
        m.part("dolly")
        m.slab("powder_grey", "y", (0, 0), 58.0, 60.0, 5.0, 4.6, 10.2, 0.7)
        m.slab("alu_dark", "y", (0, 0), 54.0, 56.0, 4.0, 10.0, 11.6, 0.4)
        for s in (-1, 1):
            m.slab("yellow", "z", (0, 7.4), 50.0, 3.0, 0.8, s * 29.6, s * 30.8, 0.3)
            with m.details():
                for k in range(9):
                    m.prism("void", "z", [(-23.6 + k * 5.6, 5.9), (-21.0 + k * 5.6, 5.9), (-19.4 + k * 5.6, 8.9), (-22.0 + k * 5.6, 8.9)], s * 30.7, s * 30.86, 0)
            for t in (-1, 1):
                x, z = 29.7 * s, 20.0 * t            # over the rails, which run 59.4 cm apart
                for d in (-4.6, 4.6):
                    m.cyl("rubber", "x", (0, 3.8, z + d), 3.8, x - 2.0, x + 2.0, 32, 0.7)
                    m.cyl("alu", "x", (0, 3.8, z + d), 2.0, x - 2.3, x + 2.3, 22, 0.2)
                m.slab("alu_dark", "x", (5.8, z), 5.0, 17.0, 1.4, x - 3.4 * s - 0.7, x - 3.4 * s + 0.7, 0.2)
        m.slab("plastic", "x", (11.0, 0), 9.0, 18.0, 1.4, 28.4, 36.0, 0.6)
        m.text("print", "DRIVE", (36.0, 11.6, 0), 3.0, "east")
        for k in range(3):
            m.ring("gold", "x", (0, 7.8, -5 + k * 5), 0.8, 1.5, 35.8, 37.0, 18, 0.1)
        m.tube("rubber", [(-20, 12.4, 22), (-13, 12.4, 25.0), (-7, 12.4, 21.0), (-10, 12.4, 16.0), (-18, 12.4, 16.6), (-21, 12.4, 21.0), (-15, 13.4, 24.0), (-9, 13.4, 20.4)], 0.9, 8, 5)
        m.box("red", 20.0, 11.4, -26.0, 25.0, 14.6, -21.0, 0.8)
        m.cyl("red", "y", (22.5, 0, -23.5), 1.7, 14.4, 16.4, 22, 0.4)
        m.cyl("steel", "y", (0, 0, 0), 20.0, 11.5, 15.0, 56, 0.4)
        # --- pedestal, y 0 on the slewing ring
        m.part("pedestal", 500)
        m.lathe("powder_grey", "y", (0, 0, 0), [(19.0, 3.4), (19.0, 8.0), (15.6, 13.0), (13.6, 24.0), (12.6, 40.0), (12.0, 42.0)], 48, bevel=0.3)
        with m.details():
            for k in range(36):
                a = 2 * math.pi * k / 36
                m.box("print", 19.0 * math.cos(a) - 0.2, 5.0, 19.0 * math.sin(a) - 0.2, 19.0 * math.cos(a) + 0.2, 7.0, 19.0 * math.sin(a) + 0.2, 0)
        m.slab("powder", "z", (0, 19.6), 22.0, 22.0, 1.8, -29.4, -13.0, 0.6)
        m.slab("screen", "z", (0, 23.6), 14.0, 8.0, 0.6, -29.55, -29.2, 0)
        m.text("glow_green", "MOCO READY", (0, 24.6, -29.55), 1.9, "north")
        m.text("glow_cyan", "X 1.204  R 88.1", (0, 21.8, -29.55), 1.4, "north")
        for k in range(5):
            m.box("glow_amber" if k == 2 else "plastic_grey", 5.0 - k * 2.6, 14.0, -29.8, 6.8 - k * 2.6, 15.8, -29.2, 0.2)
        for s, f in ((1, "east"), (-1, "west")):
            m.slots("void", f, (s * 11.0, 13.0, -27.0), 1.0, 11.0, 6, 2.0)
        # --- telescopic column: three stages, each 1 block high here and squeezed to the extension
        for k, (w, mat) in enumerate(((11.4, "powder"), (9.8, "alu_dark"), (8.2, "alu"))):
            m.part("column_%d" % (k + 1), -400 - 100 * k)
            m.slab(mat, "y", (0, 0), w * 2, w * 2, 3.0, 0.0, 100.0, 0)
            m.part("collar_%d" % (k + 1), -700 - 100 * k)
            m.slab("plastic", "y", (0, 0), w * 2 + 1.6, w * 2 + 1.6, 3.4, -1.6, 1.6, 0.4)
        # --- arms, y 0 on the slewing ring: back and up to the elbow, forward over the head,
        # whose tilt axis is at y 119.5, z 75 (NdiCameraBlockEntity.MILO_HEAD_*)
        m.part("arm", 700)
        m.cyl("alu_dark", "x", (0, 44.0, 0), 9.4, -13.0, 13.0, 48, 0.7)
        for s in (-1, 1):
            m.cyl("orange", "x", (0, 44.0, 0), 4.2, s * 12.8, s * 14.2, 32, 0.4)
            m.prism("powder_grey", "x", [(38.0, -7.0), (36.0, 3.0), (44.0, 8.6), (52.0, 5.0), (140.0, -21.0), (147.0, -28.0), (143.0, -36.0), (134.0, -36.0), (48.0, -8.0)], s * 5.6, s * 10.4, 0.8)
        for k in range(3):
            y = 64 + k * 24.0
            m.cyl("alu", "x", (0, y, -1.5 - (y - 44) * 0.285), 2.4, -6.0, 6.0, 22, 0)
        m.text("print", "MOCO 3", (10.4, 92.0, -15.6), 6.0, "east", turn=73)
        m.text("print", "MOCO 3", (-10.4, 92.0, -15.6), 6.0, "west", turn=-73)
        m.cyl("plastic", "x", (0, 60.0, 15.4), 2.0, -4.4, 4.4, 22, 0.3)
        m.tube("plastic", [(0, 40.0, 15.0), (0, 88.0, 4.0)], 3.0, 22, 0)                         # balance ram
        m.tube("steel", [(0, 86.0, 4.5), (0, 124.0, -19.0)], 1.5, 16, 0)
        m.prism("powder_grey", "x", [(30.0, 10.0), (30.0, 18.0), (42.0, 18.0), (42.0, 10.0)], -5.0, 5.0, 0.6)
        m.cyl("alu_dark", "x", (0, 140.0, -28.0), 9.0, -13.0, 13.0, 48, 0.7)
        for s in (-1, 1):
            m.cyl("orange", "x", (0, 140.0, -28.0), 4.0, s * 12.8, s * 14.2, 32, 0.4)
        m.prism("powder_grey", "x", [(133.0, -62.0), (133.0, -20.0), (136.0, 66.0), (139.0, 82.0), (146.0, 82.0), (149.0, 66.0), (148.0, -62.0)], -5.2, 5.2, 1.0)
        for k in range(4):
            m.slab("plastic", "z", (0, 140.5), 22.0, 21.0, 2.4, -66.0 + k * 4.4, -62.0 + k * 4.4, 0.6)      # counterweights
        m.ring("yellow", "z", (0, 140.5, 0), 3.0, 4.2, -67.0, -65.8, 30, 0.2)
        m.slab("alu_dark", "z", (0, 141.5), 12.4, 17.6, 1.6, 22.0, 25.0, 0.3)
        m.tube("rubber", [(6.4, 138.0, -16.0), (7.0, 141.0, 4.0), (6.4, 139.0, 26.0), (6.8, 141.4, 48.0), (6.2, 138.0, 66.0), (5.0, 132.0, 72.0)], 0.9, 8, 5)
        m.tube("rubber", [(6.2, 135.8, -16.0), (6.6, 138.6, 6.0), (6.2, 136.8, 28.0), (6.4, 139.2, 48.0), (5.8, 135.6, 66.0), (4.6, 131.4, 71.4)], 0.6, 8, 5)
        m.cyl("alu_dark", "y", (0, 0, 75.0), 7.0, 133.0, 138.0, 40, 0.6)
        m.cyl("powder", "y", (0, 0, 75.0), 5.6, 130.4, 133.4, 36, 0.4)
        m.slab("powder", "y", (0, 75.0), 22.0, 8.0, 3.0, 129.0, 131.6, 0.6)
        for s in (-1, 1):
            m.slab("powder", "x", (122.6, 75.0), 15.6, 8.0, 3.4, s * 8.4, s * 11.0, 0.6)
            m.cyl("alu", "x", (0, 119.5, 75.0), 3.0, s * 7.0, s * 12.2, 30, 0.4)
        cine_head(m, 0.9)

    def item(n):
        return n in ("dolly", "pedestal")
    m.finish("entity", far=0.3, outputs={"track_camera": drawn(), "track_camera_item": held(1.2, 22, item)})
    m.finish_copy("track_camera_atlas")
    model_json("track_camera", "track_camera_item", "track_camera_atlas", gui=0.75, folder="item")


def gondola():
    """The flown camera of the cable cam. Cables arrive 22 cm out and 12 cm up, on the diagonals."""
    m = Model("cable_cam", 1024, cm=True)
    with front(m):
        m.part("frame")
        with m.at((0, 10.6, 0)):
            m.slab("powder", "y", (0, 0), 25.0, 25.0, 6.0, -3.6, 4.6, 1.0)
            m.slab("alu_dark", "y", (0, 0), 21.0, 21.0, 5.0, 4.4, 7.6, 0.6)
            for i in range(4):
                with m.at((0, 0, 0), "y", 45 + 90 * i):
                    m.slab("powder_grey", "z", (0, 1.0), 4.6, 5.0, 1.2, 10.0, 17.8, 0.5)
                    m.cyl("alu", "x", (0, 1.4, 20.4), 3.4, -1.1, 1.1, 30, 0.3)
                    for s in (-1, 1):
                        m.prism("alu_dark", "x", [(-3.4, 17.4), (-3.4, 23.0), (3.0, 22.4), (5.4, 20.4), (3.0, 18.2)], s * 1.4 - 0.25, s * 1.4 + 0.25, 0.1)
                    m.cyl("glow_red" if i % 2 else "glow_green", "y", (0, 0, 20.8), 0.8, -2.2, -1.4, 16, 0.1)
            m.cyl("plastic", "y", (0, 0, 0), 7.0, 7.4, 12.0, 40, 1.2)
            m.ring("glow_cyan", "y", (0, 0, 0), 7.2, 7.5, 8.4, 8.8, 40, 0)
            m.text("print", "CABLE CAM", (0, 0.6, 12.5), 2.2, "south")
        m.part("yoke")
        m.slab("powder_grey", "y", (0, 0), 17.6, 6.4, 2.4, 6.8, 8.2, 0.4)
        for s in (-1, 1):
            m.slab("powder_grey", "x", (2.6, 0), 11.2, 6.4, 3.0, s * 6.8, s * 8.8, 0.5)
            m.cyl("alu", "x", (0, 0, 0), 2.2, s * 5.8, s * 9.5, 28, 0.3)
        cine_head(m, 0.72)
    m.finish("entity", far=0.3, outputs={"cable_cam": drawn()})


MODELS = {"broadcast_camera": broadcast, "ptz_camera": ptz, "jib_camera": jib, "track_camera": track_rig, "cable_cam": gondola}
