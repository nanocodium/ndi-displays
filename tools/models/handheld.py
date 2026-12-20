"""Things carried, flown or hung: drone, shoulder rig, handheld camera, remotes, work light.

Centimetres, front +z, like the camera rigs.
"""
import math

from lib import Model, model_json
from cameras import drawn, front, held, lens


def drone():
    m = Model("drone", 2048, cm=True)
    hubs = ((-15.79, -20.12), (21.55, -20.12), (21.55, 17.22), (-15.79, 17.22))
    cx, cz = 2.88, -1.45
    with front(m):
        m.part("airframe")
        m.prism("powder_grey", "y", [(cx + x, cz + z) for x, z in ((-4.2, 16.5), (4.2, 16.5), (6.8, 12.0), (7.6, 0), (6.2, -13.0), (3.6, -17.0), (-3.6, -17.0), (-6.2, -13.0), (-7.6, 0), (-6.8, 12.0))], 15.6, 22.6, 1.5, 4)
        m.prism("powder", "y", [(cx + x, cz + z) for x, z in ((-3.2, 13.0), (3.2, 13.0), (5.2, 6.0), (4.6, -11.0), (2.6, -15.5), (-2.6, -15.5), (-4.6, -11.0), (-5.2, 6.0))], 22.0, 24.9, 1.1, 4)
        m.text("print", "AERO 4", (cx, 24.9, cz + 2.0), 2.3, "up")
        m.slab("plastic_grey", "y", (cx, cz - 10.2), 7.0, 9.0, 1.4, 23.6, 25.6, 0.5)      # battery
        with m.details():
            for k in range(4):
                m.cyl("glow_green", "y", (cx - 1.5 + k, 0, cz - 8.2), 0.22, 25.5, 25.66, 12, 0)
            m.ring("print", "y", (cx, 0, cz - 11.2), 0.7, 0.9, 25.5, 25.66, 20, 0)
            for s in (-1, 1):
                for k in range(6):
                    m.box("void", cx + s * 7.2, 18.0, cz - 6 + k * 1.5, cx + s * 7.7, 20.6, cz - 5.2 + k * 1.5, 0)
        for s in (-1, 1):                                                                # obstacle eyes
            for z, w in ((cz + 16.3, 1), (cz - 16.8, -1)):
                m.cyl("gloss", "z", (cx + s * 2.3, 19.6, 0), 1.05, z - 0.4 * w, z + 0.5 * w, 24, 0.15)
                with m.details():
                    m.ring("lens_coat", "z", (cx + s * 2.3, 19.6, 0), 0.4, 0.6, z + 0.45 * w, z + 0.53 * w, 20, 0)
        for i, (x, z) in enumerate(hubs):
            a, b = (cx + (x - cx) * 0.26, cz + (z - cz) * 0.42), (x, z)
            m.tube("powder", [(a[0], 19.6, a[1]), ((a[0] + b[0]) / 2, 20.4, (a[1] + b[1]) / 2), (b[0], 20.6, b[1])], 1.5, 14, 4)
            m.cyl("powder_grey", "y", (x, 0, z), 2.9, 18.2, 22.0, 32, 0.6)
            m.cyl("alu_dark", "y", (x, 0, z), 2.6, 22.2, 25.0, 32, 0.4)
            with m.details():
                for k in range(12):
                    t = 2 * math.pi * k / 12
                    m.box("copper", x + 2.5 * math.cos(t) - 0.3, 22.5, z + 2.5 * math.sin(t) - 0.3, x + 2.5 * math.cos(t) + 0.3, 23.2, z + 2.5 * math.sin(t) + 0.3, 0)
            m.cyl("steel", "y", (x, 0, z), 0.5, 24.8, 26.6, 14)
            m.lathe("glow_red" if z > 0 else "glow_green", "y", (x, 0, z), [(0.0001, 17.5), (1.2, 17.6), (1.4, 18.4)], 18, False)
            # leg under each motor, splayed
            m.tube("powder", [(x, 18.8, z), (x * 1.02, 9.0, z * 1.03), (x * 1.04, 1.0, z * 1.05)], 0.95, 12, 3)
            m.lathe("rubber", "y", (x * 1.04, 0, z * 1.05), [(1.2, 0), (1.5, 0.6), (1.1, 2.0)], 16)
            m.part("prop_%d_" % (i + 1))
            m.cyl("plastic", "y", (x, 0, z), 1.45, 26.0, 27.6, 24, 0.3)
            for half in (0, 180):
                with m.at((x, 26.6, z), "y", half + 35 * i):
                    m.prism("plastic", "y", [(0.4, -0.7), (3.0, -1.5), (8.0, -1.7), (14.0, -1.1), (17.6, -0.4), (18.2, 0.3), (14.0, 1.0), (7.0, 1.25), (2.6, 0.9), (0.4, 0.7)], 0.0, 0.32, 0.1, 1)
                    with m.details():
                        m.prism("orange", "y", [(15.4, -0.85), (17.5, -0.4), (18.1, 0.28), (15.4, 0.78)], 0.3, 0.36, 0)
            m.part("airframe")
        # three-axis gimbal under the nose; tilt axis y 5.39, z 5.15
        m.slab("powder", "y", (2.9, 5.15), 6.6, 6.6, 1.6, 13.6, 16.0, 0.4)
        for s in (-1, 1):
            for t in (-1, 1):
                m.cyl("rubber", "y", (2.9 + s * 2.4, 0, 5.15 + t * 2.4), 0.6, 12.6, 14.0, 14, 0.15)
        m.slab("alu_dark", "y", (2.9, 5.15), 6.0, 6.0, 1.4, 12.0, 12.8, 0.2)
        m.cyl("powder_grey", "y", (2.9, 0, 5.15), 2.3, 9.8, 12.2, 30, 0.4)
        m.prism("powder_grey", "z", [(4.2, 9.2), (4.2, 10.4), (-3.4, 10.4), (-4.2, 9.4), (-4.2, 3.6), (-2.9, 3.6), (-2.9, 9.2)], 4.0, 6.3, 0.35)
        m.cyl("alu_dark", "x", (0, 5.39, 5.15), 1.9, -2.9, -0.6, 30, 0.35)
        m.part("gimbal_camera_body")
        m.slab("powder", "z", (2.9, 5.39), 6.0, 5.4, 1.3, 1.9, 8.0, 0.45)
        with m.details():
            for k in range(5):
                m.box("void", 0.8 + k * 0.9, 3.6, 1.84, 1.2 + k * 0.9, 7.2, 1.96, 0)
        m.text("print", "4/3 CMOS", (5.9, 5.39, 5.0), 0.8, "east")
        m.part("gimbal_lens_ring")
        lens(m, (2.9, 5.39, 7.8), 2.1, 2.2, False)
    m.finish("entity", far=0.3, outputs={"drone": drawn(), "drone_item": held(1.9, 14)})
    m.finish_copy("drone_atlas")
    model_json("drone", "drone_item", gui=0.85, rotation=(35, 220, 0), folder="item")


def worklight():
    """Twin-bracket halogen flood: cast finned housing, dimpled reflector, wire guard. The renderer draws the glass."""
    m = Model("worklight", 2048, cm=True)
    py = 26.0
    with front(m):
        m.part("yoke_top")
        m.box("powder", -19.5, 43.5, -2.5, 19.5, 44.6, 2.5, 0.25)
        for s in (-1, 1):
            m.prism("powder", "x", [(44.7, -2.5), (44.7, 2.5), (30.0, 2.5), (24.6, 1.8), (23.0, 0), (24.6, -1.8), (30.0, -2.5)], s * 19.2, s * 20.4, 0.25)
            m.cyl("steel", "x", (0, py, 0), 0.9, s * 14.0, s * 22.4, 20, 0.1)
            m.lathe("plastic", "x", (0, py, 0), [(2.4, s * 20.5), (2.7, s * 21.0), (2.7, s * 22.2), (1.9, s * 22.9), (0.0001, s * 22.9)], 12, False)
            for k in range(6):
                a = math.pi * k / 3
                m.cyl("plastic", "x", (0, py + 2.4 * math.sin(a), 2.4 * math.cos(a)), 0.7, s * 20.7, s * 22.3, 12, 0.2)
            m.cyl("rubber", "x", (0, py, 0), 2.3, s * 16.2, s * 19.2, 28, 0.2)
        m.cyl("steel", "y", (0, 0, 0), 2.6, 44.6, 46.5, 6, 0.25)
        m.cyl("steel", "y", (0, 0, 0), 1.1, 46.3, 47.4, 20, 0.1)
        for s in (-1, 1):
            for x in (9.0, 14.0):
                with m.details():
                    m.slab("void", "y", (s * x, 0), 3.0, 1.0, 0.5, 44.68, 44.74, 0)
        m.part("housing")
        # a tapered box open at the front, reflector inside
        w, h, f, b = 16.2, 11.2, 6.6, -5.0
        m.loft("powder", "z", [((0, py), 23.0, 14.8, 1.4, b), ((0, py), 2 * w, 2 * h, 1.8, 0.5), ((0, py), 2 * w, 2 * h, 1.8, f),
                               ((0, py), 2 * w - 2.6, 2 * h - 2.6, 1.0, f), ((0, py), 2 * w - 2.6, 2 * h - 2.6, 1.0, 0.8),
                               ((0, py), 20.6, 12.4, 0.8, b + 0.9)])
        m.slab("powder", "z", (0, py), 24.0, 16.0, 1.5, b - 0.8, b + 0.3, 0.3)
        for k in range(9):
            m.slab("powder", "x", (py, -5.6), 14.0 - abs(k - 4) * 0.5, 4.6, 1.2, -10.2 + k * 2.5, -9.5 + k * 2.5, 0.15)
        m.slab("powder", "z", (0, py + 12.4), 9.0, 3.0, 0.8, -4.0, 3.0, 0.4)            # junction box
        m.cyl("plastic", "z", (0, py + 12.4, 0), 1.3, -6.2, -3.8, 20, 0.3)
        m.tube("rubber", [(0, py + 12.4, -5.6), (0.6, py + 12.0, -8.6), (3.6, py + 8.0, -9.8), (4.8, py + 2.0, -9.4)], 0.55, 9, 5)
        m.box("yellow", -3.2, py + 13.85, -3.0, 3.2, py + 13.95, 1.6, 0)
        m.text("void", "HOT  500W", (0, py + 13.97, -0.8), 1.15, "up")
        # reflector: bent sheet, pale and dimpled
        m.loft("zinc", "z", [((0, py), 28.2, 18.8, 0.8, 5.6), ((0, py), 26.8, 17.2, 0.8, 1.2), ((0, py), 21.0, 11.4, 0.8, -3.2),
                             ((0, py), 19.0, 9.0, 0.8, -3.9), ((0, py), 1.0, 0.5, 0.1, -4.0)], ends=False)
        for s in (-1, 1):
            m.slab("plastic_white", "x", (py, 1.0), 3.2, 3.2, 0.5, s * 8.2, s * 10.6, 0.2)
            m.box("steel", s * 9.0, py - 3.0, -3.0, s * 9.8, py - 1.4, 1.6, 0.1)
        with m.details():
            for i in range(12):
                for j in range(5):
                    y, z = py - 3.6 + j * 1.8, -3.92
                    m.cyl("print", "z", (-8.8 + i * 1.6, y, 0), 0.42, z - 0.1, z + 0.12, 8, 0)
        # front frame with wire guard
        for s in (-1, 1):
            m.box("powder", -w, py + s * 9.6, 6.4, w, py + s * 11.4, 8.0, 0.3)
            m.box("powder", s * 14.2, py - 9.7, 6.4, s * 16.2, py + 9.7, 7.9, 0.2)
            for t in (-1, 1):
                m.screw((s * 15.2, py + t * 10.4, 8.0), "z", 1, 0.5)
            m.box("steel", s * 12.0, py + 10.9, 6.2, s * 10.4, py + 12.2, 8.4, 0.2)
        for k in range(5):
            x = -10.8 + k * 5.4
            m.tube("steel", [(x, py - 10.4, 7.8), (x, py - 9.2, 9.6), (x, py + 9.2, 9.6), (x, py + 10.4, 7.8)], 0.24, 8, 0)
        for s in (-1, 1):
            m.tube("steel", [(-15.0, py + s * 4.6, 7.8), (-13.4, py + s * 4.6, 9.4), (13.4, py + s * 4.6, 9.4), (15.0, py + s * 4.6, 7.8)], 0.24, 8, 0)
        m.part("lamp_r7s")
        m.cyl("glow_white", "x", (0, py, 1.0), 0.8, -8.4, 8.4, 20, 0.2)
        m.part("front_glass")
        m.box("plastic_white", -14.3, py - 9.7, 7.0, 14.3, py + 9.7, 7.3, 0)
    m.finish("entity", far=0.3, outputs={"worklight": drawn(), "worklight_item": held(1.6, 31, lambda n: n != "front_glass")})
    m.finish_copy("worklight_atlas")
    model_json("worklight", "worklight_item", gui=0.85, rotation=(20, 205, 0), folder="item")


def grip(m, x, y, z, side, mat="leather"):
    m.lathe(mat, "y", (x, 0, z), [(1.5, y), (2.1, y + 0.8), (2.0, y + 3.4), (2.3, y + 6.0), (1.9, y + 8.8), (2.4, y + 10.2), (2.2, y + 11.0)], 24, bevel=0.1)
    m.cyl("alu", "y", (x, 0, z), 2.0, y - 0.8, y + 0.2, 24, 0.2)


def shoulder():
    """An operator's shoulder rig. x 1.4 is the camera's middle; the finder's picture is drawn at
    x 12.8..21.4, y 31.5, z -3.95 (ShoulderRigFeed)."""
    m = Model("shoulder_rig", 2048, cm=True)
    c = -1.4
    with front(m):
        m.part("rig")
        # rails
        for x in (1.65, -4.35):
            m.cyl("plastic", "z", (x, 21.5, 0), 0.75, -24.0, 30.6, 20, 0.1)
            m.cyl("orange", "z", (x, 21.5, 0), 0.9, 30.4, 31.2, 20, 0.15)
        for z in (-10.8, 3.2, 14.2):
            m.slab("alu_dark", "z", (c, 21.5), 11.0, 3.4, 1.2, z - 1.4, z + 1.4, 0.25)
            m.cyl("red", "x", (0, 21.4, z), 1.1, -8.4, -6.6, 18, 0.2)
        # shoulder pad, sculpted over the shoulder
        m.slab("alu_dark", "y", (c, -17.0), 9.0, 16.0, 1.4, 19.2, 20.4, 0.25)
        m.prism("leather", "x", [(19.4, -8.0), (19.4, -26.0), (15.0, -26.4), (14.6, -24.0), (16.6, -20.0), (17.0, -16.6), (16.4, -12.6), (14.8, -9.2), (15.0, -7.6)], -6.4, 3.6, 0.8, 4)
        with m.details():
            for x in (-5.4, 2.6):
                for k in range(16):
                    m.box("print_dim", x - 0.06, 18.0, -25.0 + k * 1.1, x + 0.06, 19.46, -24.5 + k * 1.1, 0)
        # camera
        m.slab("alu_dark", "y", (c, -2.8), 10.0, 13.0, 1.0, 23.0, 25.2, 0.25)
        m.box("red", -8.8, 23.4, -6.6, -5.0, 24.4, -5.2, 0.2)
        m.slab("powder", "z", (c, 31.6), 15.0, 13.0, 1.3, -12.3, 5.7, 0.4)
        m.slab("alu_dark", "z", (c, 31.6), 15.5, 13.5, 1.5, 1.6, 2.6, 0.15)
        m.slab("powder_grey", "y", (c, -3.3), 14.0, 17.0, 1.2, 37.8, 39.2, 0.3)
        for x in (3.6, -6.4):
            m.box("alu_dark", x - 1.0, 39.0, -11.4, x + 1.0, 40.2, 4.6, 0.2)
            with m.details():
                for k in range(12):
                    m.box("void", x - 1.0, 40.1, -10.8 + k * 1.3, x + 1.0, 40.24, -10.3 + k * 1.3, 0)
        for s, f in ((1, "east"), (-1, "west")):
            x = c + s * 7.5
            m.slots("void", f, (x, 31.4, -5.0), 0.7, 7.2, 6, 1.35)
            m.text("print", "CINE 6K", (x, 36.8, -6.0), 1.3, f)
        m.slab("plastic", "x", (32.6, -8.6), 8.4, 6.4, 0.5, 5.9, 6.4, 0.1)
        m.slab("screen", "x", (34.4, -8.6), 3.2, 5.4, 0.3, 6.35, 6.52, 0)
        m.text("glow_cyan", "24.00", (6.52, 35.0, -8.6), 1.1, "east")
        m.text("glow_white", "800  5600K", (6.52, 33.7, -8.6), 0.75, "east")
        for k in range(6):
            m.box("plastic_grey", 6.2, 29.2 + (k % 2) * 1.7, -11.2 + (k // 2) * 2.0, 6.8, 30.4 + (k % 2) * 1.7, -9.8 + (k // 2) * 2.0, 0.15)
        m.slab("plastic", "z", (c, 31.4), 12.0, 11.0, 0.8, -13.2, -12.1, 0.2)
        for x in (4.1, -6.9):
            m.ring("steel", "z", (x, 27.7, 0), 0.8, 1.15, -13.9, -12.6, 20, 0.1)
        # battery
        m.slab("plastic_grey", "z", (c, 25.4), 9.0, 7.0, 0.7, -25.5, -24.4, 0.2)
        m.slab("plastic", "z", (c, 25.4), 8.4, 6.6, 1.0, -29.6, -25.3, 0.5)
        m.text("print", "V-98", (c, 26.2, -29.6), 1.8, "north")
        m.box("alu_dark", -3.0, 21.0, -24.6, 0.2, 28.0, -23.4, 0.2)
        m.tube("rubber", [(1.2, 27.0, -28.6), (4.6, 28.0, -26.0), (4.4, 28.6, -18.0), (3.6, 28.0, -13.4)], 0.4, 8, 5)
        # lens, matte box, follow focus
        m.ring("steel", "z", (c, 31.5, 0), 3.4, 4.3, 5.6, 8.2, 40, 0.15)
        lens(m, (c, 31.5, 7.6), 4.1, 13.6, True, True)
        m.slab("plastic", "z", (c, 31.5), 13.0, 11.4, 1.2, 20.4, 22.0, 0.3)
        for s in (-1, 1):
            m.prism("plastic", "x", [(31.5 + s * 5.6, 21.6), (31.5 + s * 7.0, 27.0), (31.5 + s * 6.6, 27.0), (31.5 + s * 5.0, 21.6)], c - 7.4, c + 7.4, 0.1)
            m.prism("plastic", "y", [(c + s * 6.4, 21.6), (c + s * 8.4, 27.0), (c + s * 8.0, 27.0), (c + s * 5.8, 21.6)], 26.0, 37.0, 0.1)
        m.prism("plastic", "x", [(37.4, 21.6), (39.6, 29.6), (39.2, 29.8), (37.0, 22.0)], c - 8.0, c + 8.0, 0.1)
        m.box("alu_dark", -2.2, 22.0, 13.4, -0.6, 27.4, 15.0, 0.2)
        m.slab("alu_dark", "z", (3.6, 24.4), 3.4, 5.0, 0.8, 7.0, 10.4, 0.3)
        m.cyl("alu_dark", "x", (0, 24.4, 8.6), 3.3, 5.2, 7.0, 40, 0.3)
        with m.details():
            m.ring("print", "x", (0, 24.4, 8.6), 2.5, 3.1, 6.95, 7.04, 40, 0)
            m.box("orange", 6.98, 26.8, 8.5, 7.08, 27.6, 8.7, 0)
        m.cyl("plastic", "z", (3.1, 27.4, 0), 2.0, 8.0, 9.2, 28, 0.1)
        # grips on rosettes
        for s in (-1, 1):
            x = c + s * 6.5
            m.cyl("alu_dark", "x", (0, 20.9, 3.6), 1.8, x - s * 1.2, x + s * 1.0, 24, 0.2)
            m.tube("alu_dark", [(x, 20.9, 3.6), (c + s * 9.6, 18.0, 4.6), (c + s * 14.6, 11.6, 6.2)], 0.95, 14, 4)
            grip(m, c + s * 15.4, 0.8, 6.4, s)
            m.box("red" if s > 0 else "plastic_grey", c + s * 15.4 - 0.6, 10.2, 8.2, c + s * 15.4 + 0.6, 11.4, 8.9, 0.2)
        # mic
        m.box("alu_dark", -2.2, 39.0, -5.6, -0.6, 42.0, -4.2, 0.2)
        for z in (-7.2, -2.4):
            m.ring("plastic", "z", (c, 44.4, 0), 1.6, 2.2, z - 0.4, z + 0.4, 24, 0.1)
        m.cyl("plastic", "z", (c, 44.4, 0), 1.05, -10.8, 5.0, 24, 0.15)
        m.cyl("cloth", "z", (c, 44.4, 0), 1.7, 3.6, 13.6, 26, 1.0)
        m.tube("rubber", [(c, 44.4, -10.6), (-2.4, 42.6, -13.4), (-4.4, 38.0, -14.0), (-5.6, 33.0, -13.2)], 0.3, 7, 5)
        # top handle
        m.tube("alu_dark", [(-6.0, 39.6, -10.4), (-6.0, 44.0, -9.6), (-6.0, 44.8, -4.0), (-6.0, 44.4, 2.4), (-6.0, 39.6, 3.6)], 0.95, 14, 4)
        m.tube("leather", [(-6.0, 44.6, -7.6), (-6.0, 44.8, -3.8), (-6.0, 44.6, 0.6)], 1.35, 16, 3)
        # finder monitor on its arm
        m.slab("alu_dark", "x", (31.5, -1.6), 3.0, 3.0, 0.5, 5.9, 7.4, 0.2)
        m.tube("alu_dark", [(7.0, 31.5, -1.4), (10.0, 31.5, -1.2), (14.0, 31.5, -1.6)], 0.8, 14, 3)
        m.slab("plastic", "z", (17.1, 31.5), 10.4, 7.4, 0.8, -3.6, -1.5, 0.3)
        m.slab("screen", "z", (17.1, 31.5), 8.8, 5.1, 0.1, -3.88, -3.4, 0)
        m.box("plastic", 11.9, 35.0, -8.4, 22.3, 35.4, -2.4, 0.12)
        for x in (12.0, 22.2):
            m.prism("plastic", "x", [(28.0, -3.0), (35.3, -3.0), (35.3, -8.3), (28.0, -5.2)], x - 0.15, x + 0.15, 0.05)
        m.part("monitor_dot")
        m.cyl("glow_red", "z", (21.2, 34.5, 0), 0.28, -3.8, -3.5, 12, 0)
        m.part("battery_led")
        for k in range(4):
            m.box("glow_green", -4.8 + k * 0.9, 27.4, -29.75, -4.2 + k * 0.9, 27.8, -29.5, 0)
        m.part("record_btn")
        m.cyl("glow_red", "z", (4.6, 35.2, 0), 0.75, -13.6, -12.8, 22, 0.15)
    m.finish("entity", far=0.3, outputs={"shoulder_rig": drawn(), "shoulder_rig_item": held(1.9, 26)})
    m.finish_copy("shoulder_rig_atlas")
    model_json("shoulder_camera", "shoulder_rig_item", "shoulder_rig_atlas", gui=0.85, folder="item")


def handheld():
    """A one-hand camcorder with the screen folded out."""
    m = Model("handheld_camera", 512, cm=True)
    with front(m):
        m.part("camera")
        m.slab("powder", "z", (0, 7.0), 7.4, 8.6, 2.2, -9.0, 8.0, 0.8)
        m.slab("powder_grey", "z", (0, 7.6), 7.8, 8.0, 2.4, 4.6, 9.0, 0.5)
        lens(m, (0, 7.6, 8.0), 3.5, 7.6, True, True)
        m.tube("powder", [(0, 10.6, -7.0), (0, 14.6, -6.4), (0, 15.2, -1.0), (0, 14.8, 4.4), (0, 11.0, 5.8)], 1.05, 16, 4)
        m.cyl("cloth", "z", (0, 17.6, 0), 1.4, 0.0, 9.0, 24, 0.7)
        m.cyl("plastic", "z", (0, 17.6, 0), 0.9, -5.0, 1.0, 20, 0.1)
        m.box("plastic", -0.7, 15.6, -2.0, 0.7, 17.4, -0.6, 0.1)
        m.prism("leather", "y", [(-3.6, -6.0), (-5.2, -4.6), (-5.6, 0.6), (-5.0, 3.8), (-3.6, 5.0), (-3.6, 4.2), (-4.6, 3.0), (-5.0, 0.4), (-4.6, -4.0), (-3.6, -5.2)], 4.4, 9.8, 0.15)
        m.slab("plastic_grey", "z", (0, 6.6), 5.0, 6.0, 0.8, -12.6, -8.8, 0.5)
        m.slab("plastic", "z", (0, 12.2), 4.0, 3.0, 1.0, -13.4, -6.0, 0.4)
        m.ring("rubber", "z", (0, 12.2, 0), 0.9, 1.5, -14.6, -13.2, 24, 0.2)
        m.cyl("red", "z", (2.4, 10.0, 0), 0.6, -9.5, -8.8, 18, 0.1)
        # the monitor, folded out to the left and turned back to the operator; the live picture is put
        # over the glass by HandheldView.java
        with m.at((4.0, 0, 3.6), "y", 78):
            m.slab("plastic", "x", (7.4, 4.6), 6.0, 9.2, 0.6, -0.3, 0.4, 0.15)
            m.slab("screen", "x", (7.4, 4.6), 5.0, 8.2, 0.2, 0.34, 0.46, 0)
            with m.details():
                m.box("blue", 0.44, 7.4, 0.8, 0.48, 9.6, 8.4, 0)
                for k, g in enumerate(("glow_violet", "glow_cyan", "glow_pink")):
                    m.prism(g, "x", [(9.5, 2.2 + k * 2.3), (9.5, 2.5 + k * 2.3), (5.6, 3.3 + k * 2.3), (5.6, 1.4 + k * 2.3)], 0.46, 0.5, 0)
        m.text("print", "4K", (-3.75, 8.8, -6.6), 1.6, "west")
    m.finish(outputs={"handheld_camera_item": held(3.2, 9)})
    # level and facing ahead; where it hangs in its holder's own view is up to HandheldView.java
    model_json("handheld_camera", "handheld_camera_item", "handheld_camera_atlas", gui=0.95, folder="item", display={
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2.0, -1.0], "scale": [0.6] * 3},
        "firstperson_righthand": {"rotation": [0, 0, 0], "scale": [0.9] * 3},
        "firstperson_lefthand": {"rotation": [0, 0, 0], "scale": [0.9] * 3}})


def controller(name, words, accent, keys):
    """A pilot's two-stick remote with a screen between the grips."""
    m = Model(name, 512, cm=True)
    with front(m):
        m.part("remote")
        body = [(-9.0, -4.6), (-7.4, 4.6), (-3.0, 5.4), (3.0, 5.4), (7.4, 4.6), (9.0, -4.6), (7.0, -6.2), (4.2, -3.6), (-4.2, -3.6), (-7.0, -6.2)]
        m.prism("powder_grey", "y", body, 0.0, 2.8, 0.8, 4)
        m.prism("plastic", "y", [(x * 0.93, z * 0.9 + 0.06) for x, z in body], 2.5, 3.1, 0.25, 2)
        for s in (-1, 1):
            m.ring("alu_dark", "y", (s * 5.8, 0, 1.4), 1.0, 1.7, 2.9, 3.5, 32, 0.12)
            m.lathe("alu", "y", (s * 5.8, 0, 1.4), [(0.35, 2.8), (0.35, 4.4), (0.85, 4.8), (0.9, 5.3), (0.6, 5.5), (0.0001, 5.4)], 22, False)
            m.tube("plastic", [(s * 4.4, 1.8, 5.0), (s * 4.8, 3.0, 8.0), (s * 5.0, 4.2, 11.0)], 0.42, 10, 3)
            m.cyl(accent, "z", (s * 6.2, 1.8, 0), 0.7, 4.2, 5.6, 20, 0.15)
        with m.at((0, 3.0, 4.0), "x", -38):
            m.slab("plastic", "y", (0, 4.2), 11.6, 7.6, 0.7, -0.3, 0.6, 0.2)
            m.slab("screen", "y", (0, 4.2), 10.6, 6.6, 0.3, 0.55, 0.7, 0)
            m.text("glow_cyan", words, (0, 0.7, 6.4), 1.1, "up")
            with m.details():
                for k in range(5):
                    h = (1.4, 2.4, 1.0, 2.9, 1.9)[k]
                    m.box(("glow_green", "glow_cyan", "glow_amber", "glow_violet", "glow_green")[k], -4.2 + k * 1.8, 0.68, 1.6, -3.0 + k * 1.8, 0.74, 1.6 + h, 0)
        for k in range(keys):
            m.cyl(("glow_red", "plastic_white", "plastic_white", "glow_green")[k % 4], "y", (-2.4 + k * 4.8 / max(1, keys - 1), 0, -1.6), 0.5, 2.9, 3.5, 18, 0.1)
    m.finish(outputs={name + "_item": held(4.2, 4)})
    model_json(name, name + "_item", name + "_atlas", gui=0.95, rotation=(55, 180, 0), folder="item")


def pendant(name, words, accent, rows):
    """A rigger's hand pendant: fat buttons, emergency stop, cable gland."""
    m = Model(name, 512, cm=True)
    with front(m):
        m.part("pendant")
        m.slab("yellow" if accent == "red" else "powder_grey", "z", (0, 11.0), 7.2, 19.0, 2.2, -2.6, 2.6, 1.0, 7)
        m.slab("rubber", "z", (0, 11.0), 7.8, 5.0, 2.4, -2.9, 2.9, 0.5)
        m.slab("plastic", "z", (0, 11.0), 5.8, 17.2, 1.6, 2.4, 3.1, 0.2)
        m.slab("screen", "z", (0, 17.0), 4.6, 2.6, 0.3, 3.0, 3.2, 0)
        m.text("glow_cyan", words, (0, 17.0, 3.2), 1.1, "south")
        for r, (word, c) in enumerate(rows):
            y = 13.4 - r * 2.9
            m.ring("alu", "z", (0, y, 0), 1.0, 1.25, 3.0, 3.5, 28, 0.08)
            m.cyl(c, "z", (0, y, 0), 1.0, 3.0, 4.0, 28, 0.2)
            m.text("void" if c != "plastic" else "print", word, (0, y, 4.0), 0.8, "south")
        m.cyl("red", "z", (0, 4.6, 0), 1.6, 3.6, 4.8, 30, 0.35)
        m.cyl("yellow", "z", (0, 4.6, 0), 2.0, 3.0, 3.4, 30, 0.1)
        m.text("print", "STOP", (0, 4.6, 4.8), 0.75, "south")
        m.cyl("plastic", "y", (0, 0, 0), 1.0, 20.2, 22.6, 20, 0.3)
        m.tube("rubber", [(0, 22.0, 0), (0.6, 24.0, -0.4), (2.4, 25.0, -1.0), (3.6, 23.6, -1.6)], 0.5, 9, 5)
    m.finish(outputs={name + "_item": held(3.4, 12.5)})
    model_json(name, name + "_item", name + "_atlas", gui=0.95, rotation=(10, 205, 0), folder="item")


def remotes():
    controller("drone_remote", "FPV 12.4m", "orange", 4)
    pendant("hoist_remote", "HOIST", "red", (("UP", "green"), ("DN", "orange"), ("ALL", "plastic_grey")))
    pendant("worklight_remote", "LIGHT", "grey", (("ON", "yellow"), ("OFF", "plastic"), ("DIM", "plastic_grey")))


def camera_remote():
    controller("camera_remote", "JIB DOLLY", "blue", 2)


MODELS = {"camera_remote": camera_remote, "drone": drone, "worklight": worklight, "shoulder_rig": shoulder, "handheld_camera": handheld, "remotes": remotes}
