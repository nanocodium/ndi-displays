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
    for x in (1.3, 13.9):
        for y in (1.7, 8.8):
            m.screw((x, y, 15.75), "z", 1, 0.17)


def projector():
    m = Model("venue_projector")
    projector_body(m)
    for x in (2.0, 13.3):
        for z in (4.2, 14.3):
            m.cyl("alu", "y", (x, 0, z), 0.42, 0.3, 0.95, 20)
            m.cyl("rubber", "y", (x, 0, z), 0.62, 0.0, 0.34, 24, 0.08)
    for x in (4.4, 10.9):
        m.tube("alu", [(x, 9.7, 6.8), (x, 10.5, 7.1), (x, 10.5, 9.4), (x, 9.7, 9.7)], 0.2, 10, 5)
    m.finish()
    model_json("projector", "venue_projector", "venue_projector_atlas", 0.62)


def projector_hung():
    """Flown in a frame. A box truss's bottom tubes run near the sides of its block, so a clamp in each
    corner holds it whichever way it runs; the swivel bodies are round for the same reason."""
    m = Model("venue_projector_hung")
    projector_body(m)
    lo, hi = 1.68, 14.32
    for x in (0.55, 14.8):
        m.box("alu_dark", x - 0.16, 2.2, 5.4, x + 0.16, 13.7, 6.5, 0.06)
        m.box("alu_dark", x - 0.16, 2.2, 12.4, x + 0.16, 13.7, 13.5, 0.06)
        for z in (5.95, 12.95):
            for y in (3.2, 8.2):
                m.screw((x + (0.16 if x > 8 else -0.16), y, z), "x", 1 if x > 8 else -1, 0.28)
    for z in (lo, hi):
        m.slab("alu_dark", "x", (13.9, z), 0.9, 0.9, 0.12, 0.35, 15.0, 0.06)
    for x in (0.8, 14.55):
        m.slab("alu_dark", "z", (x, 13.9), 0.8, 0.8, 0.12, lo, hi, 0.06)
    for x in (lo, hi):
        for z in (lo, hi):
            m.cyl("steel", "y", (x, 0, z), 0.3, 14.2, 16.0, 16)
            m.cyl("steel", "y", (x, 0, z), 0.62, 14.3, 14.6, 6, 0.04)
            m.cyl("alu", "y", (x, 0, z), 1.35, 15.75, 19.0, 28, 0.22)
            with m.details():
                m.cyl("void", "y", (x, 0, z), 1.37, 17.4, 17.5, 28, 0)
            out = -1 if x < 8 else 1
            m.cyl("steel", "x", (0, 16.5, z), 0.16, x + out * 1.2, x + out * 1.65, 12)
            m.box("steel", x + out * 1.45, 16.0, z - 0.1, x + out * 1.62, 17.0, z + 0.1, 0.04)
    m.tube("steel", [(7.6, 13.9, lo), (7.2, 12.4, 3.0), (7.6, 10.6, 5.2), (7.6, 9.8, 6.4)], 0.09, 6)     # safety bond
    m.finish()
    model_json("projector_hung", "venue_projector_hung", "venue_projector_hung_atlas", 0.5)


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
        for k in range(2):
            m.cyl("glow_green" if k else "glow_amber", "z", (5.0, 12.5 - k * 0.6, 0), 0.16, 5.43, 5.47, 16, 0)
    m.text("glow_cyan", "4.35m", (6.3, 12.2, 5.44), 0.6, "north")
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
    m.text("print", "1000 kg", (8, 8.45, 4.05), 0.55, "north")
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


MODELS = {"projector": projector, "projector_hung": projector_hung, "winch": winch, "chain_hoist": chain_hoist,
          "chain_parts": chain_parts, "track": track}
