#!/usr/bin/env python3
"""Builds the flown projector mesh from the standing one.

Run from the repository root. Takes venue_projector.obj without its feet and hangs it in a fly
frame: four rods, a top frame, and a clamp at each corner. The bottom chords of a box truss run
about 0.1 in from the sides of its block, so a clamp in each corner holds it whichever way it runs.
"""
MODELS = "src/main/resources/assets/ndidisplays/models/block/"
CHORD, CHORD_Y = 0.105, 1.095      # centre of a truss chord, from the projector's own cell


def main():
    out, verts, uvs, norms = [], 0, 0, 0
    part = None
    for line in open(MODELS + "venue_projector.obj"):
        key = line.split(" ", 1)[0]
        verts += key == "v"
        uvs += key == "vt"
        norms += key == "vn"
        if key in ("o", "g"):
            part = line.split()[1]
        if part and part.startswith("foot") and key in ("o", "g", "f"):
            continue
        out.append(line.rstrip("\n"))
    out[0] = "mtllib venue_projector_hung.mtl"
    out += ["o fly_frame", "usemtl metal"]
    counters = [verts, uvs, norms]

    def box(x0, y0, z0, x1, y1, z1):
        corner = lambda x, y, z: ((x0, x1)[x], (y0, y1)[y], (z0, z1)[z])
        for normal, quad, (u, v) in (
                ((0, 0, -1), ((1, 0, 0), (0, 0, 0), (0, 1, 0), (1, 1, 0)), (x1 - x0, y1 - y0)),
                ((0, 0, 1), ((0, 0, 1), (1, 0, 1), (1, 1, 1), (0, 1, 1)), (x1 - x0, y1 - y0)),
                ((-1, 0, 0), ((0, 0, 0), (0, 0, 1), (0, 1, 1), (0, 1, 0)), (z1 - z0, y1 - y0)),
                ((1, 0, 0), ((1, 0, 1), (1, 0, 0), (1, 1, 0), (1, 1, 1)), (z1 - z0, y1 - y0)),
                ((0, 1, 0), ((0, 1, 1), (1, 1, 1), (1, 1, 0), (0, 1, 0)), (x1 - x0, z1 - z0)),
                ((0, -1, 0), ((0, 0, 0), (1, 0, 0), (1, 0, 1), (0, 0, 1)), (x1 - x0, z1 - z0))):
            for c in quad:
                out.append("v %.6f %.6f %.6f" % corner(*c))
            for a, b in ((0, 0), (u, 0), (u, v), (0, v)):
                out.append("vt %.6f %.6f" % (min(a, 1.0), min(b, 1.0)))
            out.append("vn %d %d %d" % normal)
            v0, t0, n = counters[0], counters[1], counters[2] + 1
            for tri in ((1, 2, 3), (1, 3, 4)):
                out.append("f " + " ".join("%d/%d/%d" % (v0 + i, t0 + i, n) for i in tri))
            counters[0] += 4
            counters[1] += 4
            counters[2] += 1

    lo, hi = CHORD, 1 - CHORD
    for z in (lo, hi):
        box(lo - 0.03, 0.84, z - 0.03, hi + 0.03, 0.90, z + 0.03)
    for x in (lo, hi):
        box(x - 0.025, 0.845, lo + 0.03, x + 0.025, 0.895, hi - 0.03)
    for x in (0.13, 0.83):                  # rods down to the case, inside its rounded edges
        for z in (0.25, 0.88):
            box(x - 0.015, 0.625, z - 0.015, x + 0.015, 0.85, z + 0.015)
            box(x - 0.04, 0.625, z - 0.04, x + 0.04, 0.645, z + 0.04)
    for z in (0.25, 0.88):                  # and the bars they meet under the frame
        box(lo, 0.85, z - 0.015, hi, 0.88, z + 0.015)
    for x in (lo, hi):
        for z in (lo, hi):
            box(x - 0.02, 0.90, z - 0.02, x + 0.02, CHORD_Y - 0.095, z + 0.02)
            box(x - 0.095, CHORD_Y - 0.095, z - 0.095, x + 0.095, CHORD_Y + 0.095, z + 0.095)
            side = -1 if x < 0.5 else 1     # the wing bolt, on the outside
            box(min(x, x + side * 0.1), CHORD_Y - 0.15, z - 0.015, max(x, x + side * 0.1), CHORD_Y - 0.12, z + 0.015)
    open(MODELS + "venue_projector_hung.obj", "w", newline="\n").write("\n".join(out) + "\n")
    open(MODELS + "venue_projector_hung.mtl", "w", newline="\n").write(
        open(MODELS + "venue_projector.mtl").read().rstrip() + "\n\nnewmtl metal\nKd 1.0 1.0 1.0\nmap_Kd #metal\n")


if __name__ == "__main__":
    main()
