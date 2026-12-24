"""Rigging and stage machinery: projector, winches, chain hoist, camera track."""
import math

from lib import Model, model_json, rounded


def coupler(m, x, y, z, along="x", r=0.78, width=1.1, drop=1.0):
    """A half coupler round a 48 mm truss tube centred at (x, y, z), with its bolt and wing nut."""
    i, j = (1, 2) if along == "x" else (1, 0)
    c = (x, y, z)
    a = "xyz".index(along)
    m.ring("alu", along, c, r, r + 0.26, c[a] - width / 2, c[a] + width / 2, 28, 0.05)
    side = "z" if along == "x" else "x"
    s = "xyz".index(side)

    def span(mat, along0, along1, y0, y1, s0, s1, bevel=0.05):
        lo, hi = [0, y0, 0], [0, y1, 0]
        lo[a], hi[a] = c[a] + along0, c[a] + along1
        lo[s], hi[s] = c[s] + s0, c[s] + s1
        m.box(mat, *lo, *hi, bevel)
    span("alu", -width * 0.36, width * 0.36, y - 0.14, y + 0.14, r + 0.1, r + 0.95)
    span("alu", -width * 0.36, width * 0.36, y - 0.14, y + 0.14, -r - 0.6, -r - 0.1)
    bolt = list(c)
    bolt[s] = c[s] + r + 0.62
    m.cyl("steel", "y", bolt, 0.13, y - 0.75, y + 0.35, 12)
    m.cyl("steel", "y", bolt, 0.24, y - 0.38, y - 0.16, 6, 0.02)
    span("steel", -0.62, 0.62, y - 0.72, y - 0.52, r + 0.54, r + 0.70, 0.04)
    span("alu", -width * 0.3, width * 0.3, y - r - drop, y - r - 0.1, -0.4, 0.4)


def lens(m, axis, c, r, at, way):
    """A big lens looking along way: barrel, focus ring with teeth, coated glass."""
    p = lambda d: at + way * d
    m.lathe("plastic", axis, c, [(r * 1.12, p(-1.4)), (r * 1.12, p(-0.2)), (r * 1.0, p(0.0)), (r * 0.86, p(0.0)), (r * 0.80, p(-0.28))], 44, False)
    m.ring("rubber", axis, c, r * 1.1, r * 1.2, p(-1.0), p(-0.45), 44, 0.03)
    with m.details():
        i, j = [k for k in range(3) if "xyz"[k] != axis]
        for k in range(44):
            a = 2 * math.pi * k / 44
            q = list(c)
            q[i] += r * 1.2 * math.cos(a)
            q[j] += r * 1.2 * math.sin(a)
            m.cyl("plastic_grey", axis, q, 0.035, p(-0.95), p(-0.5), 6, 0)
        for rad, d in ((0.70, -0.262), (0.52, -0.235), (0.34, -0.215)):
            m.ring("lens_coat", axis, c, r * rad * 0.93, r * rad, p(d - 0.02), p(d), 44, 0)
    m.lathe("lens", axis, c, [(r * 0.82, p(-0.30)), (r * 0.6, p(-0.25)), (r * 0.3, p(-0.22)), (0.0001, p(-0.21))], 44, False)


def projector_body(m):
    # rounded case in two halves with a shadow gap, side handles, cooling, lens, rear connectors
    m.slab("powder_grey", "z", (7.66, 5.28), 15.0, 9.0, 1.1, 2.9, 15.75, 0.28, 6)
    m.slab("powder", "z", (7.66, 5.28), 14.7, 8.7, 1.0, 2.55, 2.95, 0.10, 6)
    with m.details():
        m.slab("void", "z", (7.66, 5.28), 15.04, 9.04, 1.1, 6.2, 6.28, 0, 6)
        for k in range(15):
            for side, x in ((1, 15.16), (-1, 0.16)):
                m.box("void", x - 0.03, 2.4 + k * 0.4, 8.2, x + 0.03, 2.62 + k * 0.4, 14.4, 0)
    lens(m, "z", (5.2, 5.1, 0), 2.35, 0.25, -1)
    m.ring("alu_dark", "z", (5.2, 5.1, 0), 2.6, 3.15, 2.3, 2.6, 48, 0.06)
    for k in range(8):
        a = math.pi * (k + 0.5) / 4
        m.screw((5.2 + 2.88 * math.cos(a), 5.1 + 2.88 * math.sin(a), 2.3), "z", -1, 0.14)
    # intake grille and status lamps on the front
    with m.details():
        for k in range(13):
            m.slab("void", "z", (11.5, 2.6 + k * 0.36), 4.6, 0.2, 0.1, 2.53, 2.56, 0)
        for k, g in enumerate(("glow_green", "glow_blue", "glow_amber")):
            m.cyl(g, "z", (9.75 + k * 0.5, 8.6, 0), 0.12, 2.52, 2.56, 16, 0)
    m.text("print", "LP-30K", (12.4, 8.6, 2.55), 0.62, "north")
    m.text("print", "LASER 30 000 lm", (15.16, 8.95, 11.0), 0.6, "east")
    m.text("print", "LASER 30 000 lm", (0.16, 8.95, 11.0), 0.6, "west")
    # keypad, carrying handles
    m.slab("plastic", "y", (7.66, 12.2), 5.4, 3.0, 0.3, 9.72, 9.88, 0.05)
    for r in range(2):
        for k in range(6):
            m.box("glow_red" if (r, k) == (0, 0) else "plastic_grey", 5.4 + k * 0.78, 9.86, 11.2 + r * 0.95, 5.98 + k * 0.78, 10.0, 11.85 + r * 0.95, 0.04)
    # rear: input board, power inlet, exhaust
    with m.details():
        m.slab("plastic", "z", (5.0, 5.2), 7.6, 6.4, 0.2, 15.72, 15.77, 0)
        for k in range(6):
            m.cyl("gold", "z", (2.0 + k * 1.15, 7.4, 0), 0.32, 15.74, 15.79, 18, 0)
            m.cyl("void", "z", (2.0 + k * 1.15, 7.4, 0), 0.2, 15.77, 15.8, 18, 0)
        for r in range(2):
            for k in range(3):
                m.box("steel", 1.7 + k * 2.3, 3.0 + r * 1.6, 15.74, 3.3 + k * 2.3, 3.9 + r * 1.6, 15.79, 0)
                m.box("void", 1.85 + k * 2.3, 3.15 + r * 1.6, 15.76, 3.15 + k * 2.3, 3.75 + r * 1.6, 15.8, 0)
        for k in range(14):
            m.slab("void", "z", (11.9, 2.2 + k * 0.44), 4.6, 0.24, 0.1, 15.72, 15.77, 0)
    m.text("print", "SDI IN", (2.0, 7.95, 15.77), 0.34, "south")
    for k in range(2):
        m.hdmi((3.4 + k * 3.2, 6.45, 15.77), 1.1, word="HDMI %d" % (k + 1))
    for x in (1.3, 13.9):
        for y in (1.7, 8.8):
            m.screw((x, y, 15.75), "z", 1, 0.17)


# The body swings about this point of its own drawing, at this size, so that it clears the mount at any tilt.
BODY_PIVOT, BODY_SCALE = (7.66, 5.28, 8.0), 0.8
STAND_Y, HUNG_Y = 9.2, 6.2      # height of the tilt axle; also in ProjectorBlockEntity


def projector_yoke(m, axle, foot, way):
    """Two arms from a bar on the turntable to the tilt axle. way: up from the stand or down from the frame."""
    m.cyl("plastic", "y", (8, 0, 8), 2.9, *sorted((foot - way * 0.45, foot)), 48, 0.05)
    m.slab("alu_dark", "y", (8, 8), 13.9, 3.4, 0.5, *sorted((foot, foot + way * 0.6)), 0.08)
    end = axle + way * 1.9
    for s in (-1, 1):
        x0, x1 = sorted((8 + s * 6.25, 8 + s * 6.95))
        m.slab("alu_dark", "x", ((foot + end) / 2, 8), abs(end - foot), 3.4, 1.2, x0, x1, 0.1)
        m.cyl("steel", "x", (0, axle, 8), 0.9, *sorted((8 + s * 6.0, 8 + s * 6.3)), 28, 0)
        m.cyl("plastic", "x", (0, axle, 8), 1.25, *sorted((8 + s * 6.9, 8 + s * 7.3)), 32, 0.1)
        m.screw((8 + s * 7.3, axle, 8), "x", s, 0.4)
        with m.details():
            m.ring("print_dim", "x", (0, axle, 8), 1.36, 1.44, *sorted((8 + s * 6.9, 8 + s * 6.97)), 40, 0)
            for k in range(-3, 4):
                a = math.pi / 2 * (1 - way) + math.radians(k * 15)
                m.cyl("print", "x", (0, axle - 1.62 * math.cos(a), 8 + 1.62 * math.sin(a)), 0.05, *sorted((8 + s * 6.9, 8 + s * 6.97)), 8, 0)


def projector():
    """The mount stays, the yoke on it pans and the body in the yoke tilts: each a part the renderer turns."""
    m = Model("venue_projector", 2048)
    m.part("body")
    with m.at(move=(8 - BODY_PIVOT[0], STAND_Y - BODY_PIVOT[1], 8 - BODY_PIVOT[2]), around=BODY_PIVOT, scale=BODY_SCALE):
        projector_body(m)
        for x in (4.4, 10.9):
            m.tube("alu", [(x, 9.7, 6.8), (x, 10.5, 7.1), (x, 10.5, 9.4), (x, 9.7, 9.7)], 0.2, 10, 5)
    m.part("yoke_stand", 40)
    projector_yoke(m, STAND_Y, 1.35, 1)
    m.part("stand", 80)
    m.slab("powder", "y", (8, 8), 13.0, 13.0, 1.6, 0.25, 0.95, 0.12, 6)
    for x in (2.8, 13.2):
        for z in (2.8, 13.2):
            m.cyl("rubber", "y", (x, 0, z), 0.75, 0.0, 0.3, 24, 0.06)
            m.screw((x, 0.95, z), "y", 1, 0.3)
    m.cyl("alu_dark", "y", (8, 0, 8), 3.5, 0.9, 1.1, 48, 0.04)
    m.part("yoke_hung", 120)
    projector_yoke(m, HUNG_Y, 14.05, -1)
    # A box truss's bottom tubes run near the sides of its block, so a clamp in each corner holds the
    # frame whichever way it runs; the swivel bodies are round for the same reason.
    m.part("frame", 160)
    lo, hi = 1.68, 14.32
    for z in (lo, hi):
        m.slab("alu_dark", "x", (14.95, z), 0.8, 0.9, 0.12, 0.6, 15.4, 0.06)
    for x in (lo, hi):
        m.slab("alu_dark", "z", (x, 14.95), 0.8, 0.8, 0.12, lo, hi, 0.06)
    m.slab("alu_dark", "z", (8, 14.95), 3.0, 0.7, 0.12, lo, hi, 0.06)
    m.slab("alu_dark", "x", (14.95, 8), 0.7, 3.0, 0.12, lo, hi, 0.06)
    m.cyl("alu_dark", "y", (8, 0, 8), 3.5, 14.3, 15.4, 48, 0.06)
    for x in (lo, hi):
        for z in (lo, hi):
            m.cyl("steel", "y", (x, 0, z), 0.3, 14.3, 16.0, 16)
            m.cyl("steel", "y", (x, 0, z), 0.62, 14.3, 14.6, 6, 0.04)
            m.cyl("alu", "y", (x, 0, z), 1.35, 15.75, 19.0, 28, 0.22)
            with m.details():
                m.cyl("void", "y", (x, 0, z), 1.37, 17.4, 17.5, 28, 0)
            out = -1 if x < 8 else 1
            m.cyl("steel", "x", (0, 16.5, z), 0.16, *sorted((x + out * 1.2, x + out * 1.65)), 12)
            m.box("steel", *sorted((x + out * 1.45, x + out * 1.62))[:1], 16.0, z - 0.1, *sorted((x + out * 1.45, x + out * 1.62))[1:], 17.0, z + 0.1, 0.04)
    m.finish("entity", far=0.3, outputs={
        "venue_projector": (None, (0, 0, 0), 1, True),
        "venue_projector_item": (["body", "yoke_stand", "stand"], (0, 0, 0), 1, False)})
    m.finish_copy("venue_projector_atlas")
    model_json("projector", "venue_projector_item", "venue_projector_atlas", 0.62, folder="item")


def classroom_head(m):
    """A small white projector, 45 x 13 x 37 cm, centred on (8, 8, 8)."""
    x0, x1, y0, y1, z0, z1 = 4.2, 11.8, 6.75, 9.25, 4.9, 11.1
    m.slab("plastic_white", "y", (8, 8), 7.6, 6.2, 1.0, y0, y1, 0.32, 8)
    with m.details():
        m.slab("plastic_grey", "y", (8, 8), 7.64, 6.24, 1.02, 7.25, 7.29, 0, 8)
    # lens in its dark recess, left of the middle seen from behind
    lx = 6.55
    m.slab("gloss", "z", (lx, 8.05), 2.3, 1.7, 0.2, z0 - 0.05, z0 + 0.1, 0.03)
    m.ring("plastic", "z", (lx, 8.05, 0), 0.62, 0.78, z0 - 0.22, z0 + 0.1, 40, 0.04)
    m.lathe("lens", "z", (lx, 8.05, 0), [(0.64, z0 - 0.08), (0.45, z0 - 0.14), (0.2, z0 - 0.17), (0.0001, z0 - 0.18)], 40, False)
    with m.details():
        for r, d in ((0.52, 0.125), (0.36, 0.155), (0.2, 0.175)):
            m.ring("lens_coat", "z", (lx, 8.05, 0), r * 0.9, r, z0 - d - 0.02, z0 - d, 40, 0)
        # exhaust louvres round the other front corner, and down that side
        for k in range(6):
            m.slab("void", "z", (10.05, 7.2 + k * 0.32), 1.9, 0.17, 0.05, z0 - 0.02, z0 + 0.02, 0)
            m.box("void", x1 - 0.02, 7.12 + k * 0.32, 6.3, x1 + 0.02, 7.29 + k * 0.32, 8.6, 0)
            m.box("void", x0 - 0.02, 7.12 + k * 0.32, 7.4, x0 + 0.02, 7.29 + k * 0.32, 9.8, 0)
        # lens shutter slide, keys and lamps on the lid
        m.slab("plastic_grey", "y", (lx, 5.75), 2.2, 0.5, 0.15, y1 - 0.02, y1 + 0.02, 0)
        m.slab("plastic_white", "y", (lx + 0.5, 5.75), 0.7, 0.36, 0.1, y1, y1 + 0.04, 0)
        for r in range(2):
            for k in range(4):
                m.slab("plastic_grey", "y", (5.3 + k * 0.55, 9.3 + r * 0.55), 0.4, 0.32, 0.1, y1 - 0.02, y1 + 0.03, 0)
        for k, g in enumerate(("glow_blue", "glow_green", "glow_amber")):
            m.cyl(g, "y", (10.2 + k * 0.4, 0, 5.6), 0.07, y1 - 0.01, y1 + 0.03, 12, 0)
        # inputs at the back
        m.slab("plastic", "z", (7.0, 8.0), 4.6, 1.5, 0.15, z1 - 0.02, z1 + 0.02, 0)
        for k in range(3):
            m.box("steel", 5.0 + k * 0.9, 7.8, z1, 5.6 + k * 0.9, 8.1, z1 + 0.04, 0)
            m.box("void", 5.06 + k * 0.9, 7.86, z1 + 0.02, 5.54 + k * 0.9, 8.04, z1 + 0.05, 0)
        m.box("blue", 7.9, 7.7, z1, 8.9, 8.15, z1 + 0.05, 0)
        m.box("void", 9.9, 7.5, z1 - 0.02, 11.0, 8.4, z1 + 0.03, 0)
    m.text("plastic_grey", "LUMO", (8.3, 7.9, z0), 0.55, "north")
    m.text("plastic_grey", "3600 lm  WXGA", (10.4, 8.95, z0), 0.2, "north")
    m.text("plastic_grey", "LUMO", (8.6, y1, 7.6), 0.8, "up")
    for x in (5.2, 10.8):
        for z in (6.0, 10.2):
            m.cyl("plastic_grey", "y", (x, 0, z), 0.3, y0 - 0.12, y0 + 0.05, 18, 0.03)


def classroom_joint(m, way):
    """Fork that pans under the pole (way 1: up to it) or on the table stand (-1); axle at y 8."""
    m.cyl("powder", "y", (8, 0, 8), 1.15, *sorted((8 + way * 1.15, 8 + way * 1.6)), 40, 0.1)
    for s in (-1, 1):
        m.slab("powder", "x", (8 + way * 0.35, 8), 1.75, 0.9, 0.4, *sorted((8 + s * 0.6, 8 + s * 0.82)), 0.04)
        m.cyl("steel", "x", (0, 8, 8), 0.22, *sorted((8 + s * 0.8, 8 + s * 0.98)), 6, 0.02)
    m.cyl("plastic", "x", (0, 8, 8), 0.5, 8.9, 9.15, 20, 0.05)       # tilt lock


def classroom_bracket(m, way):
    """Four-legged spider plate bolted to the case, with the ear the axle goes through."""
    face = 8 - way * 0.9
    m.cyl("powder", "x", (0, 8, 8), 0.42, 7.45, 8.55, 28, 0.04)
    m.box("powder", 7.5, *[v for v in (min(face, 8),)], 7.6, 8.5, max(face, 8), 8.4, 0.05)
    m.slab("powder", "y", (8, 8), 2.6, 2.2, 0.4, *sorted((face, face + way * 0.18)), 0.05)
    for sx in (-1, 1):
        for sz in (-1, 1):
            y = face + way * 0.1
            m.tube("powder", [(8 + sx * 0.9, y, 8 + sz * 0.7), (8 + sx * 2.7, y, 8 + sz * 2.1)], 0.13, 8)
            m.cyl("steel", "y", (8 + sx * 2.7, 0, 8 + sz * 2.1), 0.27, *sorted((face, face + way * 0.28)), 16, 0.03)


def classroom_projector():
    """Parts meet at the tilt axle, y 8 in the file. pole_* are a block long and stretched to the drop."""
    m = Model("classroom_projector", 1024)
    m.part("head")
    classroom_head(m)
    for k, (tail, way) in enumerate((("hung", 1), ("stand", -1))):
        m.part("bracket_" + tail, 20 + k * 40)
        classroom_bracket(m, way)
        m.part("joint_" + tail, 40 + k * 40)
        classroom_joint(m, way)
    m.part("base", 100)
    m.cyl("rubber", "y", (8, 0, 8), 2.7, 0.0, 0.12, 48, 0.02)
    m.lathe("powder", "y", (8, 0, 8), [(2.8, 0.1), (2.8, 0.3), (2.5, 0.45), (0.8, 0.6), (0.6, 0.9), (0.6, 2.1)], 48)
    m.part("canopy", 120)
    m.lathe("steel", "y", (8, 0, 8), [(1.9, 16.0), (1.9, 15.85), (1.6, 15.6), (1.0, 15.45)], 48)
    for a in (45, 135, 225, 315):
        m.screw((8 + 1.45 * math.cos(math.radians(a)), 15.62, 8 + 1.45 * math.sin(math.radians(a))), "y", -1, 0.16)
    m.part("pole_outer", 140)
    m.cyl("powder", "y", (8, 0, 8), 0.72, 0, 16, 32, 0)
    m.part("pole_inner", 160)
    m.cyl("powder", "y", (8, 0, 8), 0.56, 0, 16, 32, 0)
    m.part("clamp", 180)
    m.ring("powder", "y", (8, 0, 8), 0.56, 0.95, 7.6, 8.4, 32, 0.05)
    m.cyl("steel", "x", (0, 8, 8), 0.14, 8.9, 9.5, 12)
    m.cyl("plastic", "x", (0, 8, 8), 0.4, 9.4, 9.75, 6, 0.05)
    m.finish("entity", far=0.4, outputs={
        "classroom_projector": (None, (0, 0, 0), 1, True),
        "classroom_projector_item": (["head"], (0, 0, 0), 1.7, False)})
    m.finish_copy("classroom_projector_atlas")
    model_json("classroom_projector", "classroom_projector_item", "classroom_projector_atlas", 0.62, folder="item")


def winch():
    m = Model("winch_body")
    m.slab("powder", "x", (11.75, 8.0), 4.1, 4.7, 0.35, 4.1, 11.9, 0.14)
    for x0, x1 in ((3.92, 4.3), (11.7, 12.08)):
        m.slab("yellow", "x", (11.75, 8.0), 4.24, 4.84, 0.4, x0, x1, 0.10)
        with m.details():
            for k in range(6):
                m.box("void", x0 - 0.01, 9.9 + k * 0.7, 5.56, x1 + 0.01, 10.2 + k * 0.7, 5.6, 0)
                m.box("void", x0 - 0.01, 9.9 + k * 0.7, 10.4, x1 + 0.01, 10.2 + k * 0.7, 10.44, 0)
        for y in (10.1, 13.4):
            for z in (6.1, 9.9):
                m.screw((x0 if x0 < 8 else x1, y, z), "x", -1 if x0 < 8 else 1, 0.17)
    # motor, gearbox: finned drum on the side, cable gland
    m.cyl("alu_dark", "x", (0, 11.75, 8.0), 1.5, 12.0, 13.1, 32, 0.12)
    for k in range(5):
        m.ring("alu_dark", "x", (0, 11.75, 8.0), 1.45, 1.75, 12.2 + k * 0.18, 12.28 + k * 0.18, 32, 0.0)
    m.cyl("plastic", "x", (0, 11.75, 8.0), 1.15, 13.05, 13.3, 32, 0.08)
    # display and keys
    m.slab("plastic", "z", (6.0, 12.2), 2.9, 1.5, 0.14, 5.46, 5.7, 0.05)
    with m.details():
        m.slab("screen", "z", (6.3, 12.2), 1.8, 1.0, 0.08, 5.44, 5.47, 0)
    m.text("print", "WINCH 250", (9.6, 12.6, 5.65), 0.62, "north")
    m.text("print_dim", "SWL 250 kg", (9.6, 11.9, 5.65), 0.44, "north")
    m.text("print", "WINCH 250", (8.0, 12.4, 10.35), 0.7, "south")
    m.slots("void", "south", (5.4, 11.2, 10.35), 0.3, 0.14, 13, 0.43)
    # drum in the opening below
    m.box("powder", 6.2, 9.1, 6.7, 6.45, 10.2, 9.3, 0.05)
    m.box("powder", 9.55, 9.1, 6.7, 9.8, 10.2, 9.3, 0.05)
    m.cyl("steel", "x", (0, 9.7, 8.0), 0.62, 6.4, 9.6, 28, 0)
    with m.details():
        for k in range(26):
            m.ring("zinc", "x", (0, 9.7, 8.0), 0.6, 0.65, 6.5 + k * 0.118, 6.58 + k * 0.118, 28, 0)
    for x in (6.45, 9.47):
        m.ring("alu", "x", (0, 9.7, 8.0), 0.4, 0.98, x, x + 0.08, 28, 0.02)
    # plate and couplers up to the truss above
    m.slab("alu_dark", "y", (8, 8), 7.0, 2.4, 0.3, 13.8, 14.1, 0.06)
    for x in (5.6, 10.4):
        coupler(m, x, 15.1, 8.0, "x", 0.62, 0.9, 0.55)
    m.finish()
    model_json("kinetic_winch", "winch_body", "winch_body_atlas", 0.95, lift=-3)


def chain(m, x, z, y0, y1, r=0.17, w=0.42, links=0):
    """Welded links, every other one turned a quarter."""
    pitch = 1.0
    n = links or max(1, round((y1 - y0) / pitch))
    pitch = (y1 - y0) / n
    for k in range(n):
        mid = y0 + (k + 0.5) * pitch
        half = pitch / 2 + r * 0.9
        path = []
        for q in range(16):
            a = 2 * math.pi * q / 16
            u, v = w * math.cos(a), math.sin(a) * w
            v += (half - w) * (1 if v > 0 else -1) if abs(v) > 1e-6 else 0
            path.append((x + u, mid + v, z) if k % 2 == 0 else (x, mid + v, z + u))
        m.tube("zinc", path + path[:1], r, 7, 0)


def chain_hoist():
    m = Model("chain_hoist")
    # suspension bracket and shackle plate on top
    m.slab("alu", "y", (8, 8), 5.0, 4.0, 0.5, 15.5, 16.0, 0.10)
    for x in (6.8, 9.2):
        m.prism("alu", "x", [(13.1, 7.0), (13.1, 9.0), (15.6, 8.8), (15.6, 7.2)], x - 0.2, x + 0.2, 0.06)
    m.cyl("steel", "x", (0, 14.6, 8), 0.34, 6.2, 9.8, 20, 0.06)
    # housing: cast gear end, finned motor end, electric cover
    m.lathe("powder", "x", (0, 9.4, 8), [(2.6, 3.6), (3.3, 3.9), (3.75, 4.6), (3.75, 6.1), (3.5, 6.3)], 44)
    m.cyl("powder", "x", (0, 9.4, 8), 3.35, 6.2, 9.9, 44, 0.05)
    for k in range(8):
        m.ring("powder", "x", (0, 9.4, 8), 3.3, 3.72, 6.55 + k * 0.42, 6.72 + k * 0.42, 44, 0.03)
    m.lathe("powder", "x", (0, 9.4, 8), [(3.5, 9.8), (3.75, 10.0), (3.75, 11.4), (3.3, 12.2), (2.5, 12.45)], 44)
    for x, way in ((3.6, -1), (12.45, 1)):
        for k in range(6):
            a = math.pi * k / 3
            m.screw((x, 9.4 + 2.1 * math.sin(a), 8 + 2.1 * math.cos(a)), "x", way, 0.24)
    m.slab("powder", "y", (8, 8), 3.6, 4.2, 0.4, 12.2, 13.3, 0.12)
    # control face
    m.slab("plastic", "z", (8, 9.4), 4.2, 3.0, 0.3, 4.05, 5.0, 0.10)
    for k, (c, w) in enumerate((("glow_green", "UP"), ("glow_red", "STOP"), ("glow_amber", "DOWN"))):
        x = 9.3 - k * 1.3
        m.ring("steel", "z", (x, 9.9, 0), 0.36, 0.48, 3.92, 4.1, 24, 0.02)
        m.cyl(c, "z", (x, 9.9, 0), 0.37, 3.84, 4.1, 24, 0.06)
        m.text("print", w, (x, 9.15, 4.05), 0.34, "north")
    m.slab("gloss", "z", (8, 8.42), 3.6, 0.86, 0.1, 3.98, 4.1, 0.03)                  # shows the chain out, live
    # hazard band, load chain guide, chain bag
    m.slab("steel", "y", (8, 8), 1.9, 1.9, 0.4, 5.2, 6.0, 0.10)
    m.lathe("steel", "y", (8, 0, 8), [(0.72, 5.3), (0.85, 4.9), (0.62, 4.8)], 24)
    chain(m, 8, 8, 0.0, 5.2, links=5)
    m.tube("zinc", [(9.4, 6.4, 8), (10.4, 5.2, 8), (11.6, 5.3, 8), (12.4, 4.0, 8)], 0.2, 7)
    m.prism("cloth", "y", [(p[0] + 12.75, p[1] + 8) for p in rounded(5.0, 5.6, 1.4, 5)], -3.4, 4.2, 0.35, 3)
    m.tube("steel", [(10.3, 4.2, 5.4), (10.25, 4.2, 8), (10.3, 4.2, 10.6), (12.7, 4.2, 10.8), (15.2, 4.2, 10.6), (15.25, 4.2, 8), (15.2, 4.2, 5.4), (12.7, 4.2, 5.2), (10.3, 4.2, 5.4)], 0.16, 7)
    for x in (11.0, 14.4):
        m.box("leather", x - 0.3, 3.0, 5.12, x + 0.3, 6.2, 5.3, 0.04)
    m.text("print", "CHAIN", (12.7, 1.2, 5.2), 0.9, "north")
    m.finish()
    model_json("chain_hoist", gui=0.62)


def chain_parts():
    """One block of load chain, and the hook: load face at y 0, swivel eye at 7.6."""
    m = Model("chain_link", 512)
    chain(m, 8, 8, 0, 16, links=16)
    m.finish()
    model_json("chain_link")
    m = Model("chain_hook", 512)
    m.cyl("orange", "y", (8, 0, 8), 1.05, 5.0, 7.4, 28, 0.25)
    m.cyl("steel", "y", (8, 0, 8), 0.5, 4.3, 5.2, 20)
    with m.details():
        m.cyl("void", "y", (8, 0, 8), 1.07, 6.15, 6.25, 28, 0)
    m.text("void", "1t", (8, 5.65, 6.95), 0.7, "north")
    chain(m, 8, 8, 7.0, 8.0, links=1)
    path = [(8, 4.6), (8.0, 3.9), (8.9, 3.3), (9.5, 2.3), (9.2, 1.2), (8.1, 0.62), (7.0, 0.9), (6.4, 1.8), (6.3, 2.5)]
    m.tube("steel", [(x, y, 8) for x, y in path], 0.5, 12, 5)
    m.box("zinc", 6.1, 2.4, 7.75, 7.0, 2.75, 8.25, 0.08)
    m.tube("zinc", [(6.5, 2.7, 8), (7.2, 3.3, 8), (7.8, 4.0, 8)], 0.16, 8)
    m.finish()
    model_json("chain_hook")


def track():
    """Camera rails: round steel tubes on ties, pads underneath. The curve joins east and south."""
    m = Model("camera_track", 512)
    rails = (3.25, 12.75)
    for z in rails:
        m.cyl("steel", "x", (0, 1.45, z), 0.55, 0, 16, 24, 0)
        m.box("alu_dark", 0.0, 0.5, z - 0.3, 16, 1.2, z + 0.3, 0.05)
        with m.details():
            for x in (0.04, 15.9):
                m.ring("void", "x", (0, 1.45, z), 0.54, 0.56, x, x + 0.06, 24, 0)
    for x in (2.25, 8.0, 13.75):
        m.slab("alu", "z", (x, 0.62), 1.5, 0.5, 0.12, 1.6, 14.4, 0.06)
        for z in (2.6, 13.4):
            m.slab("rubber", "y", (x, z), 2.0, 1.7, 0.3, 0, 0.4, 0.08)
        for z in rails:
            m.slab("alu_dark", "y", (x, z), 1.7, 1.4, 0.2, 0.75, 1.0, 0.05)
            for d in (-1, 1):
                m.screw((x, 1.0, z + d * 0.52), "y", 1, 0.15)
    m.finish()
    model_json("camera_track", gui=0.7)
    m = Model("camera_track_curve", 512)
    # centre of the bend: the block's north-east corner (x 16, z 0)
    for r in (3.25, 12.75):
        pts = [(16 - r * math.cos(a), 1.45, r * math.sin(a)) for a in [math.pi / 2 * k / 16 for k in range(17)]]
        m.tube("steel", pts, 0.55, 16, 0)
        m.tube("alu_dark", [(x, 0.85, z) for x, _, z in pts], 0.32, 6, 0)
    for deg in (12, 45, 78):
        with m.at((0, 0, 0), "y", deg, (16, 0, 0)):
            m.slab("alu", "x", (0.62, 0), 0.5, 1.5, 0.12, 1.6, 14.4, 0.06)
            for d in (3.25, 12.75):
                m.slab("rubber", "y", (16 - d, 0), 1.7, 2.0, 0.3, 0, 0.4, 0.08)
    m.finish()
    model_json("camera_track_curve", gui=0.7)


MODELS = {"projector": projector, "classroom_projector": classroom_projector, "winch": winch, "chain_hoist": chain_hoist,
          "chain_parts": chain_parts, "track": track}
