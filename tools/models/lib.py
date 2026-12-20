"""Small modelling kit for the mod's gear, run inside Blender.

A model is built from bevelled parts with procedural materials. Everything is then lit by a soft
studio sky and baked - colour, ambient occlusion, surface grain, worn edges, reflections, and small
details too fine to be geometry in game - onto one unwrapped texture, and the plain mesh is written
as an OBJ with one "o" group per part.

Units are pixels (1/16 block) in Minecraft's axes: y up, and the front of a model is -z.
"""
import functools
import json
import math
import os

import bmesh
import bpy
import numpy as np
from mathutils import Matrix, Quaternion, Vector

ROOT = os.path.abspath("src/main/resources/assets/ndidisplays")
SAMPLES = int(os.environ.get("BAKE_SAMPLES", "256"))
AXES = {"x": Vector((1, 0, 0)), "y": Vector((0, 1, 0)), "z": Vector((0, 0, 1))}
TO_BLENDER = Matrix(((1, 0, 0), (0, 0, -1), (0, 1, 0)))

# colour, roughness, metallic, grain size, grain strength, worn edges
MATERIALS = {
    "powder": ((0.035, 0.036, 0.040), 0.62, 0.0, 9.0, 0.30, 0.10),
    "powder_grey": ((0.16, 0.165, 0.175), 0.6, 0.0, 9.0, 0.30, 0.12),
    "plastic": ((0.022, 0.023, 0.026), 0.42, 0.0, 14.0, 0.12, 0.05),
    "plastic_grey": ((0.11, 0.115, 0.125), 0.45, 0.0, 14.0, 0.10, 0.05),
    "plastic_white": ((0.72, 0.73, 0.74), 0.4, 0.0, 14.0, 0.06, 0.0),
    "gloss": ((0.010, 0.010, 0.012), 0.12, 0.0, 1.0, 0.0, 0.03),
    "rubber": ((0.014, 0.014, 0.015), 0.85, 0.0, 12.0, 0.25, 0.0),
    "cloth": ((0.020, 0.020, 0.023), 0.95, 0.0, 30.0, 0.8, 0.0),
    "leather": ((0.030, 0.026, 0.024), 0.6, 0.0, 7.0, 0.6, 0.05),
    "alu": ((0.50, 0.51, 0.53), 0.34, 0.85, 5.0, 0.08, 0.10),
    "alu_dark": ((0.10, 0.105, 0.115), 0.36, 0.7, 5.0, 0.08, 0.14),
    "steel": ((0.36, 0.37, 0.39), 0.28, 0.95, 4.0, 0.10, 0.12),
    "zinc": ((0.46, 0.48, 0.50), 0.42, 0.85, 1.6, 0.14, 0.08),
    "brass": ((0.60, 0.44, 0.16), 0.30, 0.95, 6.0, 0.05, 0.08),
    "gold": ((0.80, 0.56, 0.20), 0.22, 1.0, 6.0, 0.02, 0.0),
    "copper": ((0.62, 0.28, 0.14), 0.3, 1.0, 6.0, 0.05, 0.0),
    "void": ((0.004, 0.004, 0.005), 0.9, 0.0, 1.0, 0.0, 0.0),
    "screen": ((0.006, 0.007, 0.010), 0.16, 0.0, 1.0, 0.0, 0.0),
    "lens": ((0.010, 0.012, 0.030), 0.05, 0.0, 1.0, 0.0, 0.0),
    "lens_coat": ((0.05, 0.02, 0.12), 0.05, 0.3, 1.0, 0.0, 0.0),
    "orange": ((0.75, 0.17, 0.02), 0.4, 0.0, 12.0, 0.08, 0.03),
    "red": ((0.55, 0.022, 0.015), 0.38, 0.0, 12.0, 0.08, 0.04),
    "yellow": ((0.80, 0.47, 0.02), 0.45, 0.0, 12.0, 0.10, 0.05),
    "blue": ((0.02, 0.10, 0.42), 0.4, 0.0, 12.0, 0.08, 0.03),
    "green": ((0.02, 0.28, 0.08), 0.4, 0.0, 12.0, 0.08, 0.03),
    "pcb": ((0.008, 0.030, 0.035), 0.5, 0.0, 20.0, 0.3, 0.0),
    "print": ((0.75, 0.76, 0.78), 0.6, 0.0, 1.0, 0.0, 0.0),
    "print_dim": ((0.30, 0.31, 0.33), 0.6, 0.0, 1.0, 0.0, 0.0),
}
GLOWS = {
    "glow_white": (0.95, 0.96, 1.0), "glow_blue": (0.06, 0.42, 1.0), "glow_cyan": (0.05, 0.75, 1.0),
    "glow_green": (0.06, 0.95, 0.22), "glow_red": (1.0, 0.05, 0.03), "glow_amber": (1.0, 0.42, 0.03),
    "glow_violet": (0.45, 0.16, 1.0), "glow_pink": (1.0, 0.10, 0.55),
}


def material(name):
    if name in bpy.data.materials:
        return bpy.data.materials[name]
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    n, link = m.node_tree.nodes, m.node_tree.links
    n.clear()
    out = n.new("ShaderNodeOutputMaterial")
    if name in GLOWS:
        e = n.new("ShaderNodeEmission")
        e.inputs["Color"].default_value = (*GLOWS[name], 1)
        link.new(e.outputs[0], out.inputs[0])
        return m
    colour, rough, metal, size, strength, wear = MATERIALS[name]
    b = n.new("ShaderNodeBsdfPrincipled")
    b.inputs["Roughness"].default_value = rough
    b.inputs["Metallic"].default_value = metal
    b.inputs["Specular IOR Level"].default_value = 0.22     # the sky is everywhere; full gloss greys the blacks
    link.new(b.outputs[0], out.inputs[0])
    coord = n.new("ShaderNodeTexCoord")
    grain = n.new("ShaderNodeTexNoise")
    grain.inputs["Scale"].default_value = size * 24
    grain.inputs["Detail"].default_value = 6
    stretch = n.new("ShaderNodeMapping")
    if name in ("alu", "alu_dark", "steel"):
        stretch.inputs["Scale"].default_value = (0.06, 1.0, 1.0)      # brushed along x
    link.new(coord.outputs["Object"], stretch.inputs[0])
    link.new(stretch.outputs[0], grain.inputs["Vector"])
    if strength:
        bump = n.new("ShaderNodeBump")
        bump.inputs["Strength"].default_value = strength
        bump.inputs["Distance"].default_value = 0.002
        link.new(grain.outputs[0], bump.inputs["Height"])
        link.new(bump.outputs[0], b.inputs["Normal"])
    # broad, faint unevenness of colour: handled gear is never one flat tone
    blotch = n.new("ShaderNodeTexNoise")
    blotch.inputs["Scale"].default_value = 5
    blotch.inputs["Detail"].default_value = 5
    link.new(coord.outputs["Object"], blotch.inputs["Vector"])
    ramp = n.new("ShaderNodeMapRange")
    ramp.inputs["From Min"].default_value, ramp.inputs["From Max"].default_value = 0.3, 0.7
    ramp.inputs["To Min"].default_value, ramp.inputs["To Max"].default_value = (0.86, 1.14) if max(colour) < 0.6 else (0.97, 1.03)
    link.new(blotch.outputs[0], ramp.inputs[0])
    tone = n.new("ShaderNodeMix")
    tone.data_type = "RGBA"
    tone.blend_type = "MULTIPLY"
    tone.inputs["Factor"].default_value = 1
    tone.inputs["A"].default_value = (*colour, 1)
    grey = n.new("ShaderNodeCombineColor")
    for i in range(3):
        link.new(ramp.outputs[0], grey.inputs[i])
    link.new(grey.outputs[0], tone.inputs["B"])
    result = tone.outputs["Result"]
    if wear:
        # where a rounded normal departs from the real one there is an edge
        soft, geo, dot = n.new("ShaderNodeBevel"), n.new("ShaderNodeNewGeometry"), n.new("ShaderNodeVectorMath")
        soft.samples = 4
        soft.inputs["Radius"].default_value = 0.006
        dot.operation = "DOT_PRODUCT"
        link.new(soft.outputs[0], dot.inputs[0])
        link.new(geo.outputs["Normal"], dot.inputs[1])
        edge = n.new("ShaderNodeMapRange")
        edge.inputs["From Min"].default_value, edge.inputs["From Max"].default_value = 0.995, 0.85
        edge.inputs["To Max"].default_value = 1
        link.new(dot.outputs["Value"], edge.inputs[0])
        patch = n.new("ShaderNodeMath")
        patch.operation = "MULTIPLY"
        link.new(edge.outputs[0], patch.inputs[0])
        link.new(blotch.outputs[0], patch.inputs[1])
        worn = n.new("ShaderNodeMix")
        worn.data_type = "RGBA"
        worn.inputs["B"].default_value = (*(min(1, c * 2 + wear) for c in colour), 1)
        link.new(patch.outputs[0], worn.inputs["Factor"])
        link.new(result, worn.inputs["A"])
        result = worn.outputs["Result"]
    link.new(result, b.inputs["Base Color"])
    return m


def blender(p):
    return TO_BLENDER @ Vector(p) / 16


def shape(build):
    """Builds a part twice: smooth, to be photographed, and lean, to be drawn in game."""
    @functools.wraps(build)
    def both(self, *args, **more):
        if self.lean is not None:
            return build(self, *args, **more)
        self.lean = False
        build(self, *args, **more)
        if not self.fine:
            self.lean = True
            build(self, *args, **more)
        self.lean = None
    return both


class Model:
    """cm: the model is in centimetres and redrawn every frame, so its game mesh is leaner."""

    def __init__(self, name, size=1024, cm=False):
        self.name, self.size, self.cm = name, size, cm
        self.lean = None
        bpy.ops.wm.read_factory_settings(use_empty=True)
        self.scene = bpy.context.scene
        self.group = name
        self.fine = False           # True: baked into the texture only, no geometry in game
        self.pose = [Matrix.Identity(4)]
        self.aside = {}
        self.parts = []             # (object, group, lean)

    # ---- placing
    def part(self, name, aside=0):
        """Names what follows. aside: photographed that far off along x, so that parts which only meet
        in the file (each moved by its renderer) do not shade one another."""
        self.group = name
        if aside:
            self.aside[name] = aside
        return self

    def details(self):
        model = self

        class Fine:
            def __enter__(self):
                self.was, model.fine = model.fine, True

            def __exit__(self, *_):
                model.fine = self.was
        return Fine()

    def at(self, move=(0, 0, 0), axis="y", angle=0.0, around=(0, 0, 0), scale=1.0):
        """Everything made inside is turned about a point, then moved."""
        model = self
        o = Vector(around)
        m = (Matrix.Translation(Vector(move)) @ Matrix.Translation(o) @ Matrix.Rotation(math.radians(angle), 4, AXES[axis])
             @ Matrix.Scale(scale, 4) @ Matrix.Translation(-o))

        class Placed:
            def __enter__(self):
                model.pose.append(model.pose[-1] @ m)

            def __exit__(self, *_):
                model.pose.pop()
        return Placed()

    def add(self, bm, mat, bevel=0.0, segments=2, angle=30):
        if self.lean:
            segments = 1
            bevel = bevel if bevel > (0.45 if self.cm else 0.09) else 0
        if bevel:
            edges = [e for e in bm.edges if len(e.link_faces) == 2 and e.calc_face_angle(0) > math.radians(angle)]
            bmesh.ops.bevel(bm, geom=edges, offset=bevel, segments=segments, profile=0.5, affect="EDGES", clamp_overlap=True)
        bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
        for v in bm.verts:
            v.co = blender(self.pose[-1] @ v.co + Vector((self.aside.get(self.group, 0), 0, 0)))
        mesh = bpy.data.meshes.new(self.group)
        bm.to_mesh(mesh)
        bm.free()
        mesh.materials.append(material(mat))
        for p in mesh.polygons:
            p.use_smooth = True
        mesh.set_sharp_from_angle(angle=math.radians(40))
        ob = bpy.data.objects.new(self.group, mesh)
        self.scene.collection.objects.link(ob)
        self.parts.append((ob, self.group, bool(self.lean)))
        return ob

    # ---- shapes
    @shape
    def box(self, mat, x0, y0, z0, x1, y1, z1, bevel=0.08, segments=2):
        bm = bmesh.new()
        lo, hi = (min(x0, x1), min(y0, y1), min(z0, z1)), (max(x0, x1), max(y0, y1), max(z0, z1))
        v = [bm.verts.new([(lo, hi)[i >> a & 1][a] for a in range(3)]) for i in range(8)]
        for f in ((0, 2, 3, 1), (4, 5, 7, 6), (0, 1, 5, 4), (2, 6, 7, 3), (0, 4, 6, 2), (1, 3, 7, 5)):
            bm.faces.new([v[i] for i in f])
        bevel = min(bevel, 0.45 * min(h - l for l, h in zip(lo, hi)))
        return self.add(bm, mat, bevel, segments)

    @shape
    def prism(self, mat, axis, outline, a0, a1, bevel=0.06, segments=2, angle=30):
        """A flat outline pushed along an axis. Outline pairs: x axis (y, z), y axis (x, z), z axis (x, y)."""
        bm = bmesh.new()
        place = {"x": lambda p, a: (a, p[0], p[1]), "y": lambda p, a: (p[0], a, p[1]), "z": lambda p, a: (p[0], p[1], a)}[axis]
        low, high = [bm.verts.new(place(p, a0)) for p in outline], [bm.verts.new(place(p, a1)) for p in outline]
        n = len(outline)
        bm.faces.new(low)
        bm.faces.new(high[::-1])
        for i in range(n):
            bm.faces.new((low[i], high[i], high[(i + 1) % n], low[(i + 1) % n]))
        return self.add(bm, mat, bevel, segments, angle)

    def sides(self, n, r):
        """Sides a round thing of that radius needs."""
        if not self.lean:
            return n
        off = 0.06 if self.cm else 0.012
        return min(n, max(6, 2 * math.ceil(math.pi / math.acos(max(-1, 1 - off / max(r, off))) / 2)))

    @shape
    def slab(self, mat, axis, c, w, h, r, a0, a1, bevel=0.06, corner=5):
        """A rounded rectangle pushed along an axis; c is the centre across the axis."""
        corner = max(1, min(corner, round(self.sides(40, r) / 5))) if self.lean else corner
        return self.prism(mat, axis, [(c[0] + x, c[1] + y) for x, y in rounded(w, h, r, corner)], a0, a1, bevel, angle=35)

    @shape
    def lathe(self, mat, axis, c, profile, n=28, cap=True, bevel=0.0):
        """Turns (radius, position) pairs about an axis through c."""
        n = self.sides(n, max(r for r, _ in profile))
        a = AXES[axis]
        u = AXES["y"] if axis == "x" else AXES["x"]
        v = a.cross(u)
        bm = bmesh.new()
        rings = []
        for r, t in profile:
            mid = Vector([0 if axis == k else c[i] for i, k in enumerate("xyz")]) + a * t
            rings.append([bm.verts.new(mid + (u * math.cos(2 * math.pi * i / n) + v * math.sin(2 * math.pi * i / n)) * r) for i in range(n)])
        for p, q in zip(rings, rings[1:]):
            for i in range(n):
                bm.faces.new((p[i], p[(i + 1) % n], q[(i + 1) % n], q[i]))
        if cap:
            bm.faces.new(rings[0][::-1])
            bm.faces.new(rings[-1])
        return self.add(bm, mat, bevel)

    @shape
    def loft(self, mat, axis, sections, bevel=0.0, corner=4, ends=True):
        """Skins rounded rectangles (centre, width, height, radius, position) along an axis."""
        corner = 1 if self.lean else corner
        place = {"x": lambda p, a: (a, p[0], p[1]), "y": lambda p, a: (p[0], a, p[1]), "z": lambda p, a: (p[0], p[1], a)}[axis]
        bm = bmesh.new()
        rings = [[bm.verts.new(place((c[0] + x, c[1] + y), a)) for x, y in rounded(w, h, r, corner)] for c, w, h, r, a in sections]
        n = len(rings[0])
        for p, q in zip(rings, rings[1:]):
            for i in range(n):
                bm.faces.new((p[i], p[(i + 1) % n], q[(i + 1) % n], q[i]))
        if ends:
            bm.faces.new(rings[0][::-1])
            bm.faces.new(rings[-1])
        return self.add(bm, mat, bevel, angle=35)

    def cyl(self, mat, axis, c, r, a0, a1, n=28, bevel=0.05):
        b = min(bevel, r * 0.4, abs(a1 - a0) * 0.4)
        s = 1 if a1 > a0 else -1
        p = [(r - b, a0), (r, a0 + b * s), (r, a1 - b * s), (r - b, a1)] if b else [(r, a0), (r, a1)]
        return self.lathe(mat, axis, c, p, n)

    def ring(self, mat, axis, c, inner, outer, a0, a1, n=32, bevel=0.04):
        b = min(bevel, (outer - inner) * 0.3, abs(a1 - a0) * 0.3)
        s = 1 if a1 > a0 else -1
        p = [(inner + b, a0), (outer - b, a0), (outer, a0 + b * s), (outer, a1 - b * s), (outer - b, a1), (inner + b, a1), (inner, a1 - b * s), (inner, a0 + b * s)]
        return self.lathe(mat, axis, c, p + p[:1], n, cap=False)

    @shape
    def tube(self, mat, points, r, n=8, smooth=4, closed=False):
        """A cable or bent pipe through points."""
        pts = [Vector(p) for p in points]
        n = self.sides(n, r)
        if self.lean and smooth:
            smooth = max(1, round(smooth * 0.6))
        if smooth and len(pts) > 2:
            pts = spline(pts, smooth)
        bm = bmesh.new()
        rings, up = [], None
        for i, p in enumerate(pts):
            d = (pts[min(i + 1, len(pts) - 1)] - pts[max(i - 1, 0)]).normalized()
            if up is None:
                up = d.orthogonal().normalized()
            up = (up - d * up.dot(d)).normalized()
            side = d.cross(up)
            rings.append([bm.verts.new(p + (up * math.cos(2 * math.pi * k / n) + side * math.sin(2 * math.pi * k / n)) * r) for k in range(n)])
        for a, b in zip(rings, rings[1:]):
            for k in range(n):
                bm.faces.new((a[k], a[(k + 1) % n], b[(k + 1) % n], b[k]))
        bm.faces.new(rings[0][::-1])
        bm.faces.new(rings[-1])
        return self.add(bm, mat)

    def hdmi(self, at, w, face="south", word=None, flat=False):
        """An HDMI socket, w wide, on a surface that looks north or south; word is printed under it.
        flat draws it in the texture only."""
        x, y, z = at
        out, h = (1 if face == "south" else -1), w * 0.36

        def outline(k):
            a, b = w / 2 * k, h / 2 - w / 2 * (1 - k)
            return [(x - a, y + b), (x - a, y - b * 0.2), (x - a * 0.76, y - b), (x + a * 0.76, y - b), (x + a, y - b * 0.2), (x + a, y + b)]

        def plate(mat, points, a, b):
            self.prism(mat, "z", points, *sorted((z + out * w * a, z + out * w * b)), 0)
        if flat:
            with self.details():
                plate("steel", outline(1), -0.05, 0.02)
        else:
            plate("steel", outline(1), -0.05, 0.12)
        top = 0.02 if flat else 0.12
        with self.details():
            plate("void", outline(0.86), top - 0.02, top + 0.02)
            t = w * 0.3
            plate("gold", [(x - t, y - h * 0.06), (x + t, y - h * 0.06), (x + t, y + h * 0.1), (x - t, y + h * 0.1)], top, top + 0.03)
        if word:
            self.text("print", word, (x, y - h / 2 - w * 0.2, z), w * 0.3, face)

    def text(self, mat, words, at, size, face="north", align="CENTER", depth=0.02, turn=0):
        """Printed lettering on a surface (texture only). face: the way the surface looks."""
        curve = bpy.data.curves.new("text", "FONT")
        curve.body, curve.size, curve.align_x, curve.align_y = words, size, align, "CENTER"
        curve.extrude, curve.resolution_u = depth / 2, 3
        tmp = bpy.data.objects.new("text", curve)
        self.scene.collection.objects.link(tmp)
        bpy.context.view_layer.update()
        mesh = bpy.data.meshes.new_from_object(tmp.evaluated_get(bpy.context.evaluated_depsgraph_get()))
        bpy.data.objects.remove(tmp)
        bm = bmesh.new()
        bm.from_mesh(mesh)
        # text lies in xy looking along +z: right, up, outwards for each face
        r, u = {"north": ((-1, 0, 0), (0, 1, 0)), "south": ((1, 0, 0), (0, 1, 0)), "east": ((0, 0, -1), (0, 1, 0)),
                "west": ((0, 0, 1), (0, 1, 0)), "up": ((-1, 0, 0), (0, 0, 1)), "down": ((1, 0, 0), (0, 0, 1))}[face]
        r, u = Vector(r), Vector(u)
        out = r.cross(u)
        spin = Quaternion(out, math.radians(turn))
        for v in bm.verts:
            v.co = Vector(at) + spin @ (r * v.co.x + u * v.co.y) + out * v.co.z
        self.lean = False
        self.add(bm, mat)
        self.lean = None

    def screw(self, at, axis="z", way=-1, r=0.16, mat="steel"):
        """A hex-socket screw head, sunk slightly (texture only)."""
        with self.details():
            c = list(at)
            t = at["xyz".index(axis)]
            self.cyl(mat, axis, c, r, t - 0.02 * way, t + 0.05 * way, 16, 0.02)
            self.cyl("void", axis, c, r * 0.5, t + 0.03 * way, t + 0.056 * way, 6, 0)

    def slots(self, mat, face, at, w, h, count, pitch, along="u", r=0.05):
        """A row of dark rounded slots on a surface (texture only). at: first slot's centre."""
        with self.details():
            for k in range(count):
                p = list(at)
                u, v, out = {"north": (0, 1, 2), "south": (0, 1, 2), "east": (2, 1, 0), "west": (2, 1, 0), "up": (0, 2, 1), "down": (0, 2, 1)}[face]
                p[u if along == "u" else v] += k * pitch
                half = [0, 0, 0]
                half[u], half[v], half[out] = w / 2, h / 2, 0.015
                self.box(mat, *(p[i] - half[i] for i in range(3)), *(p[i] + half[i] for i in range(3)), bevel=0)

    def hide(self, buried):
        """Drops game faces nobody can see. buried: (normal, centre) -> bool, in model axes and pixels."""
        back = TO_BLENDER.inverted()
        for ob, _, lean in self.parts:
            if lean:
                bm = bmesh.new()
                bm.from_mesh(ob.data)
                gone = [f for f in bm.faces if buried(back @ f.normal, back @ f.calc_center_median() * 16)]
                bmesh.ops.delete(bm, geom=gone, context="FACES")
                bm.to_mesh(ob.data)
                bm.free()

    # ---- baking and writing
    def finish(self, texture="block", atlas=None, outputs=None, centred=False, obj=None, far=0, quads=False):
        """outputs: {file: (parts, shift in blocks, scale)} to write several meshes off one texture.
        quads: keep four-sided faces whole; the block loader stores a triangle as a whole quad.
        centred: for meshes drawn by a renderer: the origin is the middle of the foot and the front is +z."""
        low = [(ob, g) for ob, g, lean in self.parts if lean]
        names = sorted({g for _, g in low})
        for ob, g in low:
            tag = ob.data.attributes.new("part", "INT", "FACE")
            tag.data.foreach_set("value", [names.index(g)] * len(ob.data.polygons))
        high = join([ob for ob, _, lean in self.parts if not lean])
        low = join([ob for ob, _ in low])
        low.data.materials.clear()
        image = bpy.data.images.new("bake", self.size, self.size, alpha=False, float_buffer=True)
        m = bpy.data.materials.new("target")
        m.use_nodes = True
        node = m.node_tree.nodes.new("ShaderNodeTexImage")
        node.image = image
        m.node_tree.nodes.active = node
        low.data.materials.append(m)
        low.data.polygons.foreach_set("material_index", [0] * len(low.data.polygons))
        unwrap(low, self.size)
        self.bake(high, low, image)
        rgb = np.array(image.pixels[:], dtype=np.float32).reshape(self.size, self.size, 4)[:, :, :3]
        save(rgb, os.path.join(ROOT, "textures", texture, (atlas or self.name + "_atlas") + ".png"))
        tris = 0
        for file, (only, shift, scale, *about) in (outputs or {obj or self.name: (names, (0, 0, 0), 1)}).items():
            only = names if only is None else [n for n in names if only(n)] if callable(only) else only
            turn, move = Matrix.Identity(3), lambda p: p
            if about[0] if about else centred:
                turn = Matrix(((-1, 0, 0), (0, 1, 0), (0, 0, -1)))
                move = lambda p: Vector((0.5 - p.x, p.y, 0.5 - p.z))
            centre = Vector((0.5, 0.5, 0.5))
            place = lambda p, d=Vector(shift), k=scale: move((p - centre) * k + centre + d)
            tris += write_obj(low, names, os.path.join(ROOT, "meshes", file + ".obj"), place, turn, only, self.aside, quads)
            if far and file == self.name:
                bpy.context.view_layer.objects.active = low
                thin = low.modifiers.new("far", "DECIMATE")
                thin.ratio = far
                bpy.ops.object.modifier_apply(modifier="far")
                print("FAR", write_obj(low, names, os.path.join(ROOT, "meshes", file + "_far.obj"), place, turn, only, self.aside))
        print("MODEL %s: %d triangles, %d parts, %d px" % (self.name, tris, len(names), self.size))

    def picture(self, name, size, at):
        """Bakes the parts as seen from the south onto one flat block texture; at: the wall's z."""
        high = join([ob for ob, _, lean in self.parts if not lean])
        mesh = bpy.data.meshes.new("wall")
        mesh.from_pydata([blender(p) for p in ((0, 0, at), (16, 0, at), (16, 16, at), (0, 16, at))], [], [(0, 1, 2, 3)])
        for loop, uv in zip(mesh.uv_layers.new().data, ((0, 0), (1, 0), (1, 1), (0, 1))):
            loop.uv = uv
        low = bpy.data.objects.new("wall", mesh)
        self.scene.collection.objects.link(low)
        image = bpy.data.images.new("bake", size, size, alpha=False, float_buffer=True)
        m = bpy.data.materials.new("target")
        m.use_nodes = True
        node = m.node_tree.nodes.new("ShaderNodeTexImage")
        node.image = image
        m.node_tree.nodes.active = node
        mesh.materials.append(m)
        self.bake(high, low, image, 2.0, 4.0)
        save(np.array(image.pixels[:], dtype=np.float32).reshape(size, size, 4)[:, :, :3], os.path.join(ROOT, "textures", "block", name + ".png"))
        print("PICTURE %s: %d px" % (name, size))

    def finish_copy(self, atlas):
        """A smaller texture for the item: those come from the block atlas, where room is dear."""
        small = bpy.data.images.load(os.path.join(ROOT, "textures", "entity", atlas + ".png"))
        small.scale(512, 512)
        small.filepath_raw, small.file_format = os.path.join(ROOT, "textures", "block", atlas + ".png"), "PNG"
        small.save()

    def bake(self, high, low, image, lift=0, reach=0):
        sc = self.scene
        sc.render.engine = "CYCLES"
        sc.cycles.samples = SAMPLES
        sc.cycles.use_denoising = False
        sc.cycles.max_bounces = 6
        prefs = bpy.context.preferences.addons["cycles"].preferences
        for kind in ("OPTIX", "CUDA", "HIP"):
            try:
                prefs.compute_device_type = kind
                prefs.get_devices()
                if any(d.type == kind for d in prefs.devices):
                    for d in prefs.devices:
                        d.use = d.type == kind
                    sc.cycles.device = "GPU"
                    break
            except TypeError:
                continue
        sky(sc)
        bpy.ops.object.select_all(action="DESELECT")
        high.select_set(True)
        low.select_set(True)
        bpy.context.view_layer.objects.active = low
        low.hide_render = False
        bpy.ops.object.bake(type="COMBINED", pass_filter={"DIRECT", "INDIRECT", "DIFFUSE", "GLOSSY", "TRANSMISSION", "EMIT"},
                            use_selected_to_active=True, cage_extrusion=(lift or (0.25 if self.cm else 0.10)) / 16,
                            max_ray_distance=(reach or (0.6 if self.cm else 0.2)) / 16, margin=8, use_clear=True)


def sky(scene):
    """A softbox sky: bright above, darker below, so metal has something to reflect."""
    w = scene.world = bpy.data.worlds.new("sky")
    w.use_nodes = True
    n, link = w.node_tree.nodes, w.node_tree.links
    coord, split, ramp = n.new("ShaderNodeTexCoord"), n.new("ShaderNodeSeparateXYZ"), n.new("ShaderNodeValToRGB")
    half = n.new("ShaderNodeMapRange")
    half.inputs["From Min"].default_value = -1
    link.new(coord.outputs["Generated"], split.inputs[0])
    link.new(split.outputs["Z"], half.inputs[0])
    link.new(half.outputs[0], ramp.inputs[0])
    e = ramp.color_ramp.elements
    e[0].position, e[0].color = 0.0, (0.55, 0.56, 0.60, 1)
    e[1].position, e[1].color = 1.0, (1.35, 1.36, 1.40, 1)
    for at, c in ((0.46, 0.75), (0.54, 1.0), (0.72, 1.5), (0.80, 1.1)):
        x = ramp.color_ramp.elements.new(at)
        x.color = (c, c, c * 1.03, 1)
    bg = next(x for x in n if x.type == "BACKGROUND")
    link.new(ramp.outputs[0], bg.inputs["Color"])


def rounded(w, h, r, seg=5):
    r = min(r, w / 2, h / 2)
    out = []
    for cx, cy, start in ((w / 2 - r, h / 2 - r, 0), (-w / 2 + r, h / 2 - r, 90), (-w / 2 + r, -h / 2 + r, 180), (w / 2 - r, -h / 2 + r, 270)):
        for k in range(seg + 1):
            t = math.radians(start + 90 * k / seg)
            out.append((cx + r * math.cos(t), cy + r * math.sin(t)))
    return out


def spline(p, steps):
    """Catmull-Rom through the points."""
    q = [p[0] * 2 - p[1]] + p + [p[-1] * 2 - p[-2]]
    out = []
    for a, b, c, d in zip(q, q[1:], q[2:], q[3:]):
        for k in range(steps):
            t = k / steps
            out.append(0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t ** 3))
    return out + [p[-1]]


def join(objects):
    bpy.ops.object.select_all(action="DESELECT")
    for o in objects:
        o.select_set(True)
    bpy.context.view_layer.objects.active = objects[0]
    if len(objects) > 1:
        bpy.ops.object.join()
    return bpy.context.view_layer.objects.active


def unwrap(ob, size):
    bpy.ops.object.select_all(action="DESELECT")
    ob.select_set(True)
    bpy.context.view_layer.objects.active = ob
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.uv.smart_project(angle_limit=math.radians(60), island_margin=0.0, scale_to_bounds=False)
    bpy.ops.uv.select_all(action="SELECT")
    bpy.ops.uv.average_islands_scale()
    bpy.ops.uv.pack_islands(rotate=True, margin_method="FRACTION", margin=3.0 / size)
    bpy.ops.object.mode_set(mode="OBJECT")


def save(rgb, path):
    c = np.clip(rgb, 0, 1)
    c = np.where(c <= 0.0031308, c * 12.92, 1.055 * np.power(c, 1 / 2.4) - 0.055)
    size = rgb.shape[0]
    out = bpy.data.images.new("out", size, size, alpha=False)
    out.colorspace_settings.name = "Non-Color"
    out.pixels.foreach_set(np.concatenate([c, np.ones((size, size, 1))], axis=2).astype(np.float32).ravel())
    out.filepath_raw, out.file_format = path, "PNG"
    out.save()


def write_obj(ob, names, path, move, turn, only, aside, quads=False):
    mesh = ob.data
    back = TO_BLENDER.inverted()
    uv = mesh.uv_layers.active.data
    normals = mesh.corner_normals
    part = mesh.attributes["part"].data
    mesh.calc_loop_triangles()
    lines = ["mtllib gear.mtl"]
    vs, vts, vns = {}, {}, {}

    def index(table, key, word):
        if key not in table:
            table[key] = len(table) + 1
            lines.append(word + " " + " ".join(key))
        return table[key]
    by = {}
    whole = {p.index for p in mesh.polygons if quads and len(p.loop_indices) == 4}
    for p in mesh.polygons:
        if p.index in whole:
            by.setdefault(part[p.index].value, []).append(tuple(p.loop_indices))
    for t in mesh.loop_triangles:
        if t.polygon_index not in whole:
            by.setdefault(part[t.polygon_index].value, []).append(tuple(t.loops))
    for k in sorted(by):
        if names[k] not in only:
            continue
        home = Vector((aside.get(names[k], 0) / 16, 0, 0))
        faces = []
        for t in by[k]:
            corner = []
            for loop in t:
                p = move(back @ mesh.vertices[mesh.loops[loop].vertex_index].co - home)
                n = turn @ back @ Vector(normals[loop].vector)
                corner.append("%d/%d/%d" % (
                    index(vs, tuple("%.5f" % c for c in p), "v"),
                    index(vts, tuple("%.5f" % c for c in uv[loop].uv), "vt"),
                    index(vns, tuple("%.3f" % c for c in n), "vn")))
            faces.append("f " + " ".join(corner))
        lines += ["o " + names[k], "usemtl atlas"] + faces
    with open(path, "w", newline="\n") as fh:
        fh.write("\n".join(lines) + "\n")
    return sum(len(by[k]) for k in by if names[k] in only)


def model_json(name, mesh=None, atlas=None, gui=0.62, rotation=(25, 205, 0), lift=0, folder="block", display=None):
    data = {
        "parent": "minecraft:block/block", "loader": "forge:obj",
        "model": "ndidisplays:meshes/%s.obj" % (mesh or name), "flip_v": True, "automatic_culling": False,
        "textures": {"atlas": "ndidisplays:block/%s" % (atlas or name + "_atlas"), "particle": "ndidisplays:block/camera_dark"},
        "display": {
            "gui": {"rotation": list(rotation), "translation": [0, lift, 0], "scale": [gui] * 3},
            "fixed": {"rotation": [0, 180, 0], "scale": [0.8] * 3}, "head": {"scale": [0.6] * 3},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375] * 3},
            "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4] * 3}}}
    data["display"].update(display or {})
    with open(os.path.join(ROOT, "models", folder, name + ".json"), "w", newline="\n") as fh:
        json.dump(data, fh, indent=2)
        fh.write("\n")
