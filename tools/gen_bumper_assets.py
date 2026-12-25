"""Generates the LED bumper meshes (forge:obj), models, blockstate and texture atlas.

Run from the repo root:  python tools/gen_bumper_assets.py

The bumper is authored facing north (screen face toward -z). Units below are pixels (1/16
block); the OBJ files are written in blocks. Two placements share every part:

* wall: the bar on top of an LED wall panel, on the cabinet plane at the back of the cell
  (tube centre z = 14.75, like led_panel.json z 14..16);
* flat: the bar lying on top of an LED ceiling tile (picture facing down), in the middle of
  the cell (tube centre z = 8).

Keep LedBumperBlock.CROWN_* in sync with the shackle below: the inside of the bow is at
x 8, y 7.4 and z = the tube centre.
"""
import json
import math
import os
import random

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "ndidisplays")
MESHES = os.path.join(ROOT, "meshes")
MODELS = os.path.join(ROOT, "models", "block")
TEX = os.path.join(ROOT, "textures", "block")

ATLAS = 128
# atlas regions (x0, y0, x1, y1) in atlas pixels
REG = {
    "powder": (0, 0, 64, 64),
    "zinc": (64, 0, 128, 64),
    "red": (0, 64, 32, 96),
    "bolt": (32, 64, 64, 96),
    "label": (64, 64, 128, 80),
    "plate": (64, 80, 128, 96),
    "rubber": (0, 96, 32, 128),
    "bore": (32, 96, 64, 128),
    "yellow": (64, 96, 96, 128),
}
# big materials are projected from world px (no seams along a bar); small parts use their own box
WORLD_MAPPED = {"powder", "zinc", "bore"}

TUBE_Y0, TUBE_Y1 = 0.6, 3.1          # 50 x 50 mm square tube
TUBE_HALF = 1.25
PLATE_Y0, PLATE_Y1 = TUBE_Y1, TUBE_Y1 + 2.5
HOLES_X = (3.0, 5.5, 8.0, 10.5, 13.0)
HOLE_R = 0.55
PIN_Y = PLATE_Y0 + 1.25              # centre of the pickup holes
CROWN_Y = 7.4
STRAP_TOP = 15.0                     # where the straps end under a truss
SH_R = 0.3                           # shackle body radius
SH_SPREAD = 0.85                     # half width of the bow (centre line)


# ------------------------------------------------------------------ mesh building
class Mesh:
    def __init__(self):
        self.faces = []                # (material, [(pos, normal)], uv mode box)

    def poly(self, mat, pts, normal=None, box=None):
        if normal is None:
            normal = poly_normal(pts)
        self.faces.append((mat, [tuple(p) for p in pts], tuple(normal), box))

    def extend(self, other):
        self.faces.extend(other.faces)
        return self

    def transformed(self, f):
        m = Mesh()
        for mat, pts, n, box in self.faces:
            np_ = [f(p) for p in pts]
            m.faces.append((mat, np_, poly_normal(np_) if len(np_) >= 3 else n, box))
        return m


def sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def norm(v):
    length = math.sqrt(v[0] ** 2 + v[1] ** 2 + v[2] ** 2) or 1.0
    return (v[0] / length, v[1] / length, v[2] / length)


def poly_normal(pts):
    n = (0.0, 0.0, 0.0)
    for i in range(len(pts)):
        a, b = pts[i], pts[(i + 1) % len(pts)]
        n = (n[0] + (a[1] - b[1]) * (a[2] + b[2]), n[1] + (a[2] - b[2]) * (a[0] + b[0]), n[2] + (a[0] - b[0]) * (a[1] + b[1]))
    return norm(n)


def box(m, mat, x0, y0, z0, x1, y1, z1, skip=()):
    b = (x0, y0, z0, x1, y1, z1)
    q = {
        "down": [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)],
        "up": [(x0, y1, z1), (x1, y1, z1), (x1, y1, z0), (x0, y1, z0)],
        "north": [(x1, y0, z0), (x0, y0, z0), (x0, y1, z0), (x1, y1, z0)],
        "south": [(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)],
        "west": [(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)],
        "east": [(x1, y0, z1), (x1, y0, z0), (x1, y1, z0), (x1, y1, z1)],
    }
    for k, p in q.items():
        if k not in skip:
            m.poly(mat, p, box=b)


def frame(axis):
    """Unit vectors (u, v) square to an axis 'x', 'y' or 'z', and the axis itself."""
    return {"x": ((0, 1, 0), (0, 0, 1), (1, 0, 0)),
            "y": ((0, 0, 1), (1, 0, 0), (0, 1, 0)),
            "z": ((1, 0, 0), (0, 1, 0), (0, 0, 1))}[axis]


def at(c, u, v, a, su, sv, sa):
    return (c[0] + u[0] * su + v[0] * sv + a[0] * sa, c[1] + u[1] * su + v[1] * sv + a[1] * sa,
            c[2] + u[2] * su + v[2] * sv + a[2] * sa)


def extrude(m, mat, profile, axis, c, a0, a1, caps=True, smooth=True):
    """Prism of a closed 2D profile (counter-clockwise in (u, v)) along an axis, from a0 to a1."""
    u, v, a = frame(axis)
    n = len(profile)
    bb = None
    for i in range(n):
        p, q = profile[i], profile[(i + 1) % n]
        pts = [at(c, u, v, a, p[0], p[1], a0), at(c, u, v, a, q[0], q[1], a0),
               at(c, u, v, a, q[0], q[1], a1), at(c, u, v, a, p[0], p[1], a1)]
        m.poly(mat, pts, box=bb)
    if caps:
        m.poly(mat, [at(c, u, v, a, p[0], p[1], a0) for p in reversed(profile)])
        m.poly(mat, [at(c, u, v, a, p[0], p[1], a1) for p in profile])


def rounded_rect(hu, hv, r, seg=3):
    pts = []
    for cu, cv, start in ((hu - r, hv - r, 0), (-hu + r, hv - r, 90), (-hu + r, -hv + r, 180), (hu - r, -hv + r, 270)):
        for k in range(seg + 1):
            t = math.radians(start + 90 * k / seg)
            pts.append((cu + r * math.cos(t), cv + r * math.sin(t)))
    return pts


def ccw(pts):
    area = sum(pts[i][0] * pts[(i + 1) % len(pts)][1] - pts[(i + 1) % len(pts)][0] * pts[i][1] for i in range(len(pts)))
    return pts if area > 0 else list(reversed(pts))


def shell(m, mat, axis, c, r_in, r_out, t0, t1, a0, a1, seg=10):
    """Arc of a thick tube wall (angle in the (u, v) frame of the axis), ends closed."""
    u, v, a = frame(axis)
    ang = [t0 + (t1 - t0) * k / seg for k in range(seg + 1)]
    outer = [(r_out * math.cos(t), r_out * math.sin(t)) for t in ang]
    inner = [(r_in * math.cos(t), r_in * math.sin(t)) for t in ang]

    def P(q, s_):
        return at(c, u, v, a, q[0], q[1], s_)
    for ring, sign in ((outer, 1), (inner, -1)):
        for k in range(seg):
            p, q = ring[k], ring[k + 1]
            pts = [P(p, a0), P(q, a0), P(q, a1), P(p, a1)]
            m.poly(mat, pts if sign > 0 else list(reversed(pts)))
    for k in range(seg):
        o0, o1, i0, i1 = outer[k], outer[k + 1], inner[k], inner[k + 1]
        m.poly(mat, [P(o0, a1), P(o1, a1), P(i1, a1), P(i0, a1)])
        m.poly(mat, [P(i0, a0), P(i1, a0), P(o1, a0), P(o0, a0)])
    for t, last in ((t0, False), (t1, True)):
        o = (r_out * math.cos(t), r_out * math.sin(t))
        i = (r_in * math.cos(t), r_in * math.sin(t))
        pts = [P(i, a0), P(i, a1), P(o, a1), P(o, a0)]
        m.poly(mat, list(reversed(pts)) if last else pts)


def circle(r, n=12, phase=0.0):
    return [(r * math.cos(2 * math.pi * (i + phase) / n), r * math.sin(2 * math.pi * (i + phase) / n)) for i in range(n)]


def cylinder(m, mat, axis, c, r, a0, a1, n=12, caps=True):
    extrude(m, mat, circle(r, n), axis, c, a0, a1, caps)


def hexagon(r):
    return circle(r, 6, 0.5)


def torus_arc(m, mat, c, plane_u, plane_v, big_r, small_r, t0, t1, seg=10, ring=8):
    """Tube of radius small_r along an arc of radius big_r in the (plane_u, plane_v) plane."""
    w = norm(cross(plane_u, plane_v))
    rings = []
    for i in range(seg + 1):
        t = t0 + (t1 - t0) * i / seg
        d = (plane_u[0] * math.cos(t) + plane_v[0] * math.sin(t), plane_u[1] * math.cos(t) + plane_v[1] * math.sin(t),
             plane_u[2] * math.cos(t) + plane_v[2] * math.sin(t))
        centre = (c[0] + d[0] * big_r, c[1] + d[1] * big_r, c[2] + d[2] * big_r)
        rp = []
        for j in range(ring):
            s = 2 * math.pi * j / ring
            rp.append((centre[0] + (d[0] * math.cos(s) + w[0] * math.sin(s)) * small_r,
                       centre[1] + (d[1] * math.cos(s) + w[1] * math.sin(s)) * small_r,
                       centre[2] + (d[2] * math.cos(s) + w[2] * math.sin(s)) * small_r))
        rings.append(rp)
    for i in range(seg):
        for j in range(ring):
            k = (j + 1) % ring
            m.poly(mat, [rings[i][j], rings[i + 1][j], rings[i + 1][k], rings[i][k]])


def holed_plate(m, mat, x0, x1, y0, y1, z0, z1, holes, r, n=16):
    """Plate in the x-y plane, thickness z0..z1, with round through holes (square cells of the plate height)."""
    size = y1 - y0
    cy = (y0 + y1) / 2
    cells = sorted(holes)
    edges = [x0]
    for hx in cells:
        edges += [hx - size / 2, hx + size / 2]
    edges.append(x1)
    # solid stretches between hole cells
    for i in range(0, len(edges), 2):
        a, b = edges[i], edges[i + 1]
        if b - a > 1e-6:
            box(m, mat, a, y0, z0, b, y1, z1, skip=tuple(s for s, cond in (("west", a > x0), ("east", b < x1)) if cond))
    for hx in cells:
        h = size / 2
        outer, inner = [], []
        for k in range(n):
            t = 2 * math.pi * k / n
            dx, dy = math.cos(t), math.sin(t)
            s = h / max(abs(dx), abs(dy))
            outer.append((hx + dx * s, cy + dy * s))
            inner.append((hx + dx * r, cy + dy * r))
        for k in range(n):
            j = (k + 1) % n
            o0, o1, i0, i1 = outer[k], outer[j], inner[k], inner[j]
            m.poly(mat, [(o0[0], o0[1], z1), (o1[0], o1[1], z1), (i1[0], i1[1], z1), (i0[0], i0[1], z1)], (0, 0, 1))
            m.poly(mat, [(i0[0], i0[1], z0), (i1[0], i1[1], z0), (o1[0], o1[1], z0), (o0[0], o0[1], z0)], (0, 0, -1))
            m.poly("bore", [(i0[0], i0[1], z0), (i0[0], i0[1], z1), (i1[0], i1[1], z1), (i1[0], i1[1], z0)])
        # top and bottom edges of the cell
        box(m, mat, hx - h, y0, z0, hx + h, y1, z1, skip=("north", "south", "west", "east"))


def bolt_head(m, axis, c, a0, a1, r=0.42):
    extrude(m, "bolt", hexagon(r), axis, c, a0, a1)


def tri_prism(m, mat, pts2d, z0, z1):
    """Triangle in the x-y plane extruded along z."""
    extrude(m, mat, pts2d, "z", (0, 0, 0), z0, z1)


# ------------------------------------------------------------------ parts (px, north frame, tube centre zc)
def bar(zc, wall):
    """wall: the back of the tube is flush with the back of the cell, nothing may stick out there."""
    m = Mesh()
    # square tube with rounded corners, full width so neighbours read as one bar
    extrude(m, "powder", rounded_rect(TUBE_HALF, (TUBE_Y1 - TUBE_Y0) / 2, 0.35), "x", (0, (TUBE_Y0 + TUBE_Y1) / 2, zc), 0.0, 16.0,
            caps=False)
    # base strap bolted to the cabinet top
    box(m, "powder", 0.0, 0.15, zc - 1.55, 16.0, TUBE_Y0, zc + (TUBE_HALF if wall else 1.55), skip=("west", "east"))
    # pickup plate on the tube: five holes, the centre one is the centre of gravity
    holed_plate(m, "powder", 1.5, 14.5, PLATE_Y0, PLATE_Y1, zc - 0.25, zc + 0.25, HOLES_X, HOLE_R)
    # gussets bracing the plate on the tube, both faces, at both ends of the plate
    for gx in (1.5, 4.25, 11.35, 14.1):
        for side in (-1, 1):
            tri = [(TUBE_Y1, zc + side * 0.25), (TUBE_Y1, zc + side * 1.15), (TUBE_Y1 + 1.5, zc + side * 0.25)]
            extrude(m, "powder", ccw(tri), "x", (0, 0, 0), gx, gx + 0.4)
    # cam-lock housings on the screen side, with their red levers and locating pins underneath
    for lx in (3.4, 12.6):
        box(m, "powder", lx - 1.2, 0.0, zc - 1.95, lx + 1.2, 2.2, zc - TUBE_HALF)
        box(m, "red", lx - 0.25, 0.5, zc - 2.35, lx + 0.25, 2.0, zc - 1.95)
        cylinder(m, "red", "x", (0, 2.1, zc - 2.3), 0.28, lx - 0.7, lx + 0.7, n=8)
        cylinder(m, "zinc", "y", (lx, 0, zc), 0.32, -0.55, 0.15, n=10)
        extrude(m, "zinc", circle(0.18, 10), "y", (lx, 0, zc), -0.8, -0.55)
    # rating labels on both faces of the tube
    for z, front in ((zc - TUBE_HALF - 0.02, True),) + (() if wall else ((zc + TUBE_HALF + 0.02, False),)):
        x0, x1, y0, y1 = 5.6, 10.4, 1.05, 2.65
        pts = [(x1, y0, z), (x0, y0, z), (x0, y1, z), (x1, y1, z)] if front else [(x0, y0, z), (x1, y0, z), (x1, y1, z), (x0, y1, z)]
        m.poly("label", pts, box=("label", front))
    return m


def cap(zc, side, wall):
    """End plate with four bolts on an open end (left = +x for a north screen)."""
    m = Mesh()
    x0, x1, out = (15.6, 16.0, 1) if side == "left" else (0.0, 0.4, -1)
    cz = zc - 0.3 if wall else zc       # a wall end plate is flush with the cabinet back
    extrude(m, "powder", rounded_rect(1.55, 1.6, 0.3), "x", (0, (TUBE_Y0 + TUBE_Y1) / 2 - 0.05, cz), x0, x1)
    face = x1 if out > 0 else x0
    for dy in (-0.75, 0.75):
        for dz in (-0.8, 0.8):
            a0, a1 = (face, face + 0.25) if out > 0 else (face - 0.25, face)
            bolt_head(m, "x", (0, (TUBE_Y0 + TUBE_Y1) / 2 + dy, cz + dz), a0, a1, r=0.28)
    return m


def splice(zc, side, wall):
    """Half of the splice plates bolting this bar to its neighbour (the other half is the neighbour's)."""
    m = Mesh()
    xa, xb = (15.0, 16.0) if side == "left" else (0.0, 1.0)
    plates = ((zc - TUBE_HALF - 0.3, zc - TUBE_HALF, -1),) + (() if wall else ((zc + TUBE_HALF, zc + TUBE_HALF + 0.3, 1),))
    for z0, z1, s in plates:
        box(m, "powder", xa, TUBE_Y0 + 0.2, z0, xb, TUBE_Y1 - 0.2, z1, skip=("west",) if side == "right" else ("east",))
        bx = (xa + xb) / 2
        for by in (TUBE_Y0 + 0.75, TUBE_Y1 - 0.75):
            zz = (z0 - 0.22, z0) if s < 0 else (z1, z1 + 0.22)
            bolt_head(m, "z", (bx, by, 0), zz[0], zz[1], r=0.25)
    return m


def pin(zc):
    m = Mesh()
    cylinder(m, "zinc", "z", (8.0, PIN_Y, 0), 0.32, zc - 1.25, zc + 1.25, n=12)
    cylinder(m, "zinc", "z", (8.0, PIN_Y, 0), 0.55, zc - 1.5, zc - 1.25, n=14)          # pin head
    extrude(m, "bolt", hexagon(0.55), "z", (8.0, PIN_Y, 0), zc + 1.15, zc + 1.45)        # nut
    cylinder(m, "red", "x", (0, PIN_Y, zc + 1.65), 0.09, 7.45, 8.55, n=6)                # cotter pin
    return m


def shackle(zc):
    """Bow shackle through the centre hole; the hook bears on the inside of the bow at y 7.4."""
    m = pin(zc)
    bow_c = CROWN_Y - SH_SPREAD + SH_R       # centre of the bow arc
    for zs in (zc - SH_SPREAD, zc + SH_SPREAD):
        cylinder(m, "zinc", "y", (8.0, 0, zs), SH_R, PIN_Y + 0.2, bow_c, n=10, caps=False)
        cylinder(m, "zinc", "z", (8.0, PIN_Y, 0), 0.5, zs - 0.2, zs + 0.2, n=12)          # eye
    torus_arc(m, "zinc", (8.0, bow_c, zc), (0, 0, 1), (0, 1, 0), SH_SPREAD, SH_R, 0.0, math.pi, seg=12, ring=10)
    return m


def clamp(zc):
    """Truss adapter: two flat straps from the shackle pin up to a half-coupler on the chord above."""
    return pin(zc).extend(straps(zc, PIN_Y, STRAP_TOP)).extend(coupler(zc))


def straps(zc, y0, y1):
    """The two flat straps; from the pin they start in a round eye, cut ends meet the next cell's."""
    m = Mesh()
    for zs in (zc - 0.6, zc + 0.6):
        box(m, "powder", 7.55, y0, zs - 0.18, 8.45, y1, zs + 0.18,
            skip=(("down",) if y0 == 0 else ()) + (("up",) if y1 == 16 else ()))
        if y0 == PIN_Y:
            cylinder(m, "powder", "z", (8.0, PIN_Y, 0), 0.45, zs - 0.18, zs + 0.18, n=12)
    return m


def strap_mid(zc):
    """A cell of the straps of a lowered bumper, with a spacer bolt halfway up."""
    m = straps(zc, 0, 16)
    cylinder(m, "bolt", "z", (8.0, 8.0, 0), 0.22, zc - 1.0, zc + 1.0, n=8)
    extrude(m, "bolt", hexagon(0.4), "z", (8.0, 8.0, 0), zc + 0.8, zc + 1.05)
    return m


def coupler(zc):
    m = Mesh()
    top = STRAP_TOP
    cylinder(m, "bolt", "z", (8.0, top - 0.6, 0), 0.22, zc - 1.0, zc + 1.0, n=8)               # spacer bolt
    extrude(m, "bolt", hexagon(0.4), "z", (8.0, top - 0.6, 0), zc + 0.8, zc + 1.05)
    # half-coupler around a 48 mm chord running along x, centred 1.6 px into the cell above
    chord_y = 17.6
    box(m, "zinc", 6.9, top, zc - 1.2, 9.1, chord_y - 0.9, zc + 1.2)                            # saddle
    # jaw over the top of the chord: the x frame has u = y, v = z, so the upper half is -90..90 deg
    shell(m, "zinc", "x", (0, chord_y, zc), 0.85, 1.35, -math.pi / 2, math.pi / 2, 6.9, 9.1, seg=10)
    for zs in (zc - 1.45, zc + 1.45):
        box(m, "zinc", 6.9, chord_y - 0.9, zs - 0.15, 9.1, chord_y + 0.2, zs + 0.15)
    cylinder(m, "bolt", "z", (8.0, chord_y - 0.35, 0), 0.22, zc - 1.9, zc + 1.9, n=8)          # T-bolt
    extrude(m, "bolt", hexagon(0.45), "z", (8.0, chord_y - 0.35, 0), zc + 1.6, zc + 1.95)
    return m


# ------------------------------------------------------------------ writing
def region_uv(mat, p, n, box_):
    x0, y0, x1, y1 = REG[mat]
    w, h = x1 - x0, y1 - y0
    if mat == "label" and box_:
        return None
    ax = max(range(3), key=lambda i: abs(n[i]))
    if ax == 0:
        a, b = p[2], p[1]
    elif ax == 1:
        a, b = p[0], p[2]
    else:
        a, b = p[0], p[1]
    if mat in WORLD_MAPPED:
        s = (w - 2) / 22.0
        u = x0 + 1 + (a + 3.0) * s
        v = y0 + 1 + (b + 3.0) * s
        return (min(max(u, x0 + 0.5), x1 - 0.5), min(max(v, y0 + 0.5), y1 - 0.5))
    # small parts: a fixed density, wrapped inside the region by the part's box origin
    s = 4.0
    u = x0 + 1 + ((a * s) % (w - 2))
    v = y0 + 1 + ((b * s) % (h - 2))
    return (u, v)


def write_obj(name, mesh):
    verts, uvs, norms, out = [], [], [], []
    out.append("mtllib led_bumper.mtl")
    out.append("o " + name)
    out.append("usemtl atlas")
    faces = []
    for mat, pts, n, box_ in mesh.faces:
        idx = []
        if mat == "label":
            # decal over the whole label region; corners come bottom-left, bottom-right,
            # top-right, top-left as seen from outside
            x0, y0, x1, y1 = REG["label"]
            corner_uv = [(x0, y1), (x1, y1), (x1, y0), (x0, y0)]
        for i, p in enumerate(pts):
            verts.append((p[0] / 16.0, p[1] / 16.0, p[2] / 16.0))
            if mat == "label":
                u, v = corner_uv[i]
            else:
                u, v = region_uv(mat, p, n, box_)
            uvs.append((u / ATLAS, 1.0 - v / ATLAS))
            norms.append(n)
            idx.append(len(verts))
        faces.append(idx)
    out += ["v %.5f %.5f %.5f" % v for v in verts]
    out += ["vt %.5f %.5f" % t for t in uvs]
    out += ["vn %.4f %.4f %.4f" % t for t in norms]
    for f in faces:
        if len(f) == 3:
            f = f + [f[2]]
        if len(f) == 4:
            out.append("f " + " ".join("%d/%d/%d" % (i, i, i) for i in f))
        else:                                   # fan for caps
            for k in range(1, len(f) - 1):
                tri = [f[0], f[k], f[k + 1], f[k + 1]]
                out.append("f " + " ".join("%d/%d/%d" % (i, i, i) for i in tri))
    with open(os.path.join(MESHES, name + ".obj"), "w", encoding="utf-8", newline="\n") as fh:
        fh.write("\n".join(out) + "\n")
    return len(faces)


def obj_model(mesh_name, item=False):
    m = {
        "loader": "forge:obj",
        "model": "ndidisplays:meshes/%s.obj" % mesh_name,
        "flip_v": True,
        "automatic_culling": False,
        "textures": {"atlas": "ndidisplays:block/led_bumper_atlas", "particle": "ndidisplays:block/led_bumper_atlas"},
    }
    if item:
        m["display"] = {
            "gui": {"rotation": [30, 225, 0], "translation": [0, 2.5, 0], "scale": [0.95, 0.95, 0.95]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.4, 0.4, 0.4]},
            "fixed": {"rotation": [0, 180, 0], "translation": [0, 4, -5], "scale": [0.8, 0.8, 0.8]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, -2], "scale": [0.375, 0.375, 0.375]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 3, 0], "scale": [0.4, 0.4, 0.4]},
        }
    return m


def write_json(path, data):
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        json.dump(data, fh, indent=2)
        fh.write("\n")


def blockstate():
    parts = []
    for facing, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for flat in ("false", "true"):
            kind = "flat" if flat == "true" else "wall"

            def apply(name):
                a = {"model": "ndidisplays:block/led_bumper_%s_%s" % (name, kind)}
                if y:
                    a["y"] = y
                return a
            base = {"facing": facing, "flat": flat}
            parts.append({"when": dict(base), "apply": apply("bar")})
            parts.append({"when": dict(base, joined_left="false"), "apply": apply("cap_left")})
            parts.append({"when": dict(base, joined_right="false"), "apply": apply("cap_right")})
            parts.append({"when": dict(base, joined_left="true"), "apply": apply("splice_left")})
            parts.append({"when": dict(base, joined_right="true"), "apply": apply("splice_right")})
            parts.append({"when": dict(base, clamped="false"), "apply": apply("shackle")})
            parts.append({"when": dict(base, clamped="true", extended="false"), "apply": apply("clamp")})
            parts.append({"when": dict(base, extended="true"), "apply": apply("strap_foot")})
    return {"multipart": parts}


def strap_blockstate():
    variants = {}
    for facing, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for flat in ("false", "true"):
            for clamped in ("false", "true"):
                a = {"model": "ndidisplays:block/led_bumper_%s_%s" % ("strap_top" if clamped == "true" else "strap_mid",
                                                                    "flat" if flat == "true" else "wall")}
                if y:
                    a["y"] = y
                variants["clamped=%s,facing=%s,flat=%s" % (clamped, facing, flat)] = a
    return {"variants": variants}


# ------------------------------------------------------------------ texture atlas
def atlas():
    rnd = random.Random(7)
    img = Image.new("RGBA", (ATLAS, ATLAS), (0, 0, 0, 255))
    px = img.load()

    def fill(reg, fn):
        x0, y0, x1, y1 = REG[reg]
        for y in range(y0, y1):
            for x in range(x0, x1):
                px[x, y] = fn(x - x0, y - y0)

    # black powder coat: fine grain plus a soft orange-peel ripple
    peel = Image.effect_noise((64, 64), 40).filter(ImageFilter.GaussianBlur(1.6)).load()

    def powder(x, y):
        g = 30 + (peel[x, y] - 128) // 14 + rnd.randint(-3, 3)
        return (g, g + 1, g + 4, 255)
    fill("powder", powder)

    # hot-dip galvanised: spangle cells of slightly different greys, with a few darker crystal edges
    seeds = [(rnd.uniform(0, 64), rnd.uniform(0, 64), rnd.randint(-22, 22)) for _ in range(26)]

    def zinc(x, y):
        best = sorted(((x - sx) ** 2 + (y - sy) ** 2, d) for sx, sy, d in seeds)
        d0, shade = best[0]
        edge = -14 if best[1][0] - d0 < 6 else 0
        g = 168 + shade + edge + rnd.randint(-5, 5)
        return (g, g + 3, g + 6, 255)
    fill("zinc", zinc)

    def red(x, y):
        g = rnd.randint(-8, 8) - y // 3
        return (205 + g, 44 + g // 2, 28 + g // 3, 255)
    fill("red", red)

    def bolt(x, y):
        g = 78 + rnd.randint(-8, 8)
        return (g, g, g + 3, 255)
    fill("bolt", bolt)

    def rubber(x, y):
        g = 18 + rnd.randint(-2, 2)
        return (g, g, g, 255)
    fill("rubber", rubber)

    def bore(x, y):
        g = 14 + rnd.randint(-3, 3)
        return (g, g, g + 2, 255)
    fill("bore", bore)

    def yellow(x, y):
        g = rnd.randint(-10, 10)
        return (232 + g // 2, 186 + g, 28, 255)
    fill("yellow", yellow)

    # rating label: yellow sticker, black hazard band, black text
    d = ImageDraw.Draw(img)
    x0, y0, x1, y1 = REG["label"]
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(238, 196, 30, 255))
    for k in range(-16, 64, 6):
        d.polygon([(x0 + k, y1 - 1), (x0 + k + 3, y1 - 1), (x0 + k + 6, y1 - 4), (x0 + k + 3, y1 - 4)], fill=(20, 20, 20, 255))
    try:
        font = ImageFont.truetype("arialbd.ttf", 9)
    except OSError:
        font = ImageFont.load_default()
    d.text((x0 + 3, y0 + 1), "WLL 750 kg", fill=(15, 15, 15, 255), font=font)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(30, 30, 30, 255))
    # spare plate region: aluminium ID plate (unused faces fall back to it)
    x0, y0, x1, y1 = REG["plate"]
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(150, 152, 156, 255), outline=(90, 90, 95, 255))
    img.save(os.path.join(TEX, "led_bumper_atlas.png"))


def main():
    os.makedirs(MESHES, exist_ok=True)
    with open(os.path.join(MESHES, "led_bumper.mtl"), "w", newline="\n") as fh:
        fh.write("newmtl atlas\nKd 1.0 1.0 1.0\nmap_Kd #atlas\n")
    total = 0
    for kind, zc in (("wall", 14.75), ("flat", 8.0)):
        wall = kind == "wall"
        parts = {
            "bar": bar(zc, wall), "cap_left": cap(zc, "left", wall), "cap_right": cap(zc, "right", wall),
            "splice_left": splice(zc, "left", wall), "splice_right": splice(zc, "right", wall),
            "shackle": shackle(zc), "clamp": clamp(zc),
            "strap_foot": pin(zc).extend(straps(zc, PIN_Y, 16)), "strap_mid": strap_mid(zc),
            "strap_top": straps(zc, 0, STRAP_TOP).extend(coupler(zc)),
        }
        for name, mesh in parts.items():
            mesh_name = "led_bumper_%s_%s" % (name, kind)
            total += write_obj(mesh_name, mesh)
            write_json(os.path.join(MODELS, mesh_name + ".json"), obj_model(mesh_name))
    item = bar(14.75, True).extend(cap(14.75, "left", True)).extend(cap(14.75, "right", True)).extend(shackle(14.75))
    write_obj("led_bumper_item", item)
    write_json(os.path.join(MODELS, "led_bumper_item.json"), obj_model("led_bumper_item", item=True))
    write_json(os.path.join(ROOT, "models", "item", "led_bumper.json"), {"parent": "ndidisplays:block/led_bumper_item"})
    write_json(os.path.join(ROOT, "blockstates", "led_bumper.json"), blockstate())
    write_json(os.path.join(ROOT, "blockstates", "led_bumper_strap.json"), strap_blockstate())
    atlas()
    print("faces", total)


if __name__ == "__main__":
    main()
