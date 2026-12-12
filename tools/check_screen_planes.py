#!/usr/bin/env python3
"""Checks that each model's live picture lies on the model's own screen, and that models meant to be
placed side by side stay inside their block.

The picture is a quad drawn by a block entity renderer, with its corners typed in by hand from the
mesh. If the mesh changes, or leans, and the quad does not follow, the picture floats off the glass.
Rays are fired at the mesh through a grid of points on the quad; the gap is how far in front of the
first surface the quad sits. Run from the repository root; exits 1 on a fault.
"""
import re
import sys

ASSETS = "src/main/resources/assets/ndidisplays/"
RENDER = "src/main/java/dev/nano/ndidisplays/client/render/"
# mesh, renderer, constant prefix, which way along z the glass faces
SCREENS = [
    ("meshes/pro_monitor.obj", "ProMonitorRenderer.java", "SCR", 1),
    ("models/block/computer.obj", "ComputerRenderer.java", "SCR", -1),
    ("models/block/web_terminal.obj", "WebTerminalRenderer.java", "SCR", -1),
    ("meshes/rack_web.obj", "RackRenderer.java", "WEB", 1),
]
ONE_BLOCK_WIDE = ["meshes/pro_monitor.obj", "models/block/computer.obj", "models/block/web_terminal.obj",
                  "models/block/ndi_router.obj", "meshes/rack_frame.obj"]
MAX_GAP = 0.008


def load(path):
    verts, tris = [], []
    for line in open(ASSETS + path):
        p = line.split()
        if p[:1] == ["v"]:
            verts.append(tuple(map(float, p[1:4])))
        elif p[:1] == ["f"]:
            i = [int(q.split("/")[0]) - 1 for q in p[1:]]
            tris += [(verts[i[0]], verts[i[k]], verts[i[k + 1]]) for k in range(1, len(i) - 1)]
    return verts, tris


def front(tris, x, y, way=1):
    """The mesh surface at (x, y) seen from that side, or None where nothing is hit."""
    best = None
    for a, b, c in tris:
        d = (b[1] - c[1]) * (a[0] - c[0]) + (c[0] - b[0]) * (a[1] - c[1])
        if abs(d) < 1e-12:
            continue
        u = ((b[1] - c[1]) * (x - c[0]) + (c[0] - b[0]) * (y - c[1])) / d
        v = ((c[1] - a[1]) * (x - c[0]) + (a[0] - c[0]) * (y - c[1])) / d
        if u >= 0 and v >= 0 and u + v <= 1:
            z = u * a[2] + v * b[2] + (1 - u - v) * c[2]
            best = z if best is None or z * way > best * way else best
    return best


def constants(renderer, prefix):
    src = open(RENDER + renderer).read()
    out = {}
    for name, value in re.findall(r"float (%s_\w+|LIFT) = ([^;]+);" % prefix, src):
        out[name.replace(prefix + "_", "")] = sum(float(t.replace(" ", "").rstrip("F")) for t in re.findall(r"[+-]?\s*[\d.]+F?", value))
    return out


def main():
    bad = False
    for mesh, renderer, prefix, way in SCREENS:
        tris = load(mesh)[1]
        c = constants(renderer, prefix)
        z0, z1 = c.get("Z0", c.get("Z")), c.get("Z1", c.get("Z"))
        gaps = []
        for i in range(9):
            for j in range(9):
                s, t = 0.02 + 0.12 * i, 0.02 + 0.12 * j
                hit = front(tris, c["X0"] + (c["X1"] - c["X0"]) * s, c["Y0"] + (c["Y1"] - c["Y0"]) * t, way)
                gaps.append(9.0 if hit is None else (z0 + (z1 - z0) * t + c.get("LIFT", 0.0) - hit) * way)
        ok = min(gaps) > 0 and max(gaps) < MAX_GAP
        bad |= not ok
        print("%-4s picture %-32s gap %.4f .. %.4f" % ("ok" if ok else "BAD", mesh, min(gaps), max(gaps)))
    for mesh in ONE_BLOCK_WIDE:
        xs = [v[0] for v in load(mesh)[0]]
        ok = min(xs) >= 0 and max(xs) <= 1
        bad |= not ok
        print("%-4s width   %-32s %.4f .. %.4f" % ("ok" if ok else "BAD", mesh, min(xs), max(xs)))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
