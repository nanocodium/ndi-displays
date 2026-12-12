"""Renders block models to pictures, to look at a model without starting the game.

    blender -b -P tools/preview_models.py -- OUT_DIR MODEL [MODEL ...] [--view X,Y,Z]

Run from the repository root. MODEL is a name from models/block (computer, ndi_router, ...),
item/NAME, or mesh/NAME for a mesh drawn by a renderer.
The camera looks at the model from the direction --view (default -1,0.9,-1.6: the front, which is
-z, from the viewer's right and above).
"""
import json
import math
import os
import sys

import bpy
from mathutils import Matrix, Vector

ASSETS = "src/main/resources/assets/ndidisplays/"


def path_of(ref, folder, ext):
    space, _, name = ref.partition(":")
    if not name:
        space, name = "minecraft", space
    return None if space != "ndidisplays" else ASSETS + folder + name + ext


def load(name):
    """The model with its parents merged in."""
    out = {}
    while name:
        data = json.load(open(ASSETS + "models/" + name + ".json"))
        textures = dict(data.get("textures", {}), **out.get("textures", {}))
        out = dict(data, **out)
        out["textures"] = textures
        parent = data.get("parent", "")
        name = parent.split(":", 1)[1] if parent.startswith("ndidisplays:") else None
    return out


def texture(model, key):
    while key.startswith("#"):
        key = model["textures"].get(key[1:], "")
    return path_of(key, "textures/", ".png")


def material(png, cache):
    if png not in cache:
        m = bpy.data.materials.new(png or "missing")
        m.use_nodes = True
        nodes, links = m.node_tree.nodes, m.node_tree.links
        bsdf = next(n for n in nodes if n.type == "BSDF_PRINCIPLED")
        bsdf.inputs["Roughness"].default_value = 0.9
        if png and os.path.exists(png):
            tex = nodes.new("ShaderNodeTexImage")
            tex.image = bpy.data.images.load(os.path.abspath(png))
            tex.interpolation = "Linear"
            links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
            links.new(tex.outputs["Alpha"], bsdf.inputs["Alpha"])
        else:
            bsdf.inputs["Base Color"].default_value = (0.8, 0.1, 0.8, 1)
        cache[png] = m
    return cache[png]


def faces_of(model):
    """(corners, uvs, picture) for every face; v counts from the top of the picture."""
    if "model" in model:
        obj = ASSETS + model["model"].split(":", 1)[1]
        key, pics, v, vt = "", {}, [], []
        mtl = os.path.join(os.path.dirname(obj), next(l.split()[1] for l in open(obj) if l.startswith("mtllib")))
        for line in open(mtl):
            p = line.split()
            if p[:1] == ["newmtl"]:
                key = p[1]
            elif p[:1] == ["map_Kd"]:
                pics[key] = texture(model, p[1])
        for line in open(obj):
            p = line.split()
            if p[:1] == ["v"]:
                v.append(tuple(map(float, p[1:4])))
            elif p[:1] == ["vt"]:
                vt.append((float(p[1]), 1 - float(p[2]) if model.get("flip_v") else float(p[2])))
            elif p[:1] == ["usemtl"]:
                key = p[1]
            elif p[:1] == ["f"]:
                i = [[int(n) - 1 for n in q.split("/")[:2]] for q in p[1:]]
                if len(i) == 4 and i[3][0] == i[2][0]:
                    i = i[:3]
                yield [v[a] for a, _ in i], [vt[b] for _, b in i], pics.get(key)
        return
    for el in model.get("elements", []):
        (x0, y0, z0), (x1, y1, z1) = el["from"], el["to"]
        turn = Matrix.Identity(4)
        if "rotation" in el:
            r = el["rotation"]
            o = Vector(r["origin"])
            turn = Matrix.Translation(o) @ Matrix.Rotation(math.radians(r["angle"]), 4, r["axis"].upper()) @ Matrix.Translation(-o)
        corners = {
            "north": ((x1, y1, z0), (x1, y0, z0), (x0, y0, z0), (x0, y1, z0)),
            "south": ((x0, y1, z1), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1)),
            "west": ((x0, y1, z0), (x0, y0, z0), (x0, y0, z1), (x0, y1, z1)),
            "east": ((x1, y1, z1), (x1, y0, z1), (x1, y0, z0), (x1, y1, z0)),
            "up": ((x0, y1, z0), (x0, y1, z1), (x1, y1, z1), (x1, y1, z0)),
            "down": ((x0, y0, z1), (x0, y0, z0), (x1, y0, z0), (x1, y0, z1))}
        default = {"north": (16 - x1, 16 - y1, 16 - x0, 16 - y0), "south": (x0, 16 - y1, x1, 16 - y0),
                   "west": (z0, 16 - y1, z1, 16 - y0), "east": (16 - z1, 16 - y1, 16 - z0, 16 - y0),
                   "up": (x0, z0, x1, z1), "down": (x0, 16 - z1, x1, 16 - z0)}
        for side, face in el["faces"].items():
            u0, v0, u1, v1 = face.get("uv", default[side])
            uv = [(u0, v0), (u0, v1), (u1, v1), (u1, v0)]
            k = face.get("rotation", 0) // 90
            uv = uv[k:] + uv[:k]
            pts = [tuple(c / 16 for c in (turn @ Vector(p))) for p in corners[side]]
            yield pts, [(a / 16, b / 16) for a, b in uv], texture(model, face["texture"])


def render(name, out, view):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    verts, polys, uvs, pics, cache, slots = [], [], [], [], {}, []
    if name.startswith("mesh/"):
        name = name[5:]
        model = {"model": "ndidisplays:meshes/%s.obj" % name, "flip_v": True,
                 "textures": {"atlas": "ndidisplays:entity/%s_atlas" % name.replace("_far", "")}}
    else:
        model = load(name if "/" in name else "block/" + name)
        name = name.split("/")[-1]
    for pts, uv, pic in faces_of(model):
        polys.append(range(len(verts), len(verts) + len(pts)))
        verts += [(x, -z, y) for x, y, z in pts]
        uvs += [(u, 1 - v) for u, v in uv]
        mat = material(pic, cache)
        if mat not in slots:
            slots.append(mat)
        pics.append(slots.index(mat))
    if not verts:
        print("%s: nothing to show, the mod draws it in code" % name)
        return
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(verts, [], [list(p) for p in polys])
    layer = mesh.uv_layers.new()
    for loop, uv in enumerate(uvs):
        layer.data[loop].uv = uv
    for mat in slots:
        mesh.materials.append(mat)
    for poly, slot in zip(mesh.polygons, pics):
        poly.material_index = slot
    scene.collection.objects.link(bpy.data.objects.new(name, mesh))
    lo = Vector([min(v[i] for v in verts) for i in range(3)])
    hi = Vector([max(v[i] for v in verts) for i in range(3)])
    centre, size = (lo + hi) / 2, (hi - lo).length
    cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
    way = Vector((view[0], -view[2], view[1])).normalized()
    cam.location = centre + way * size * 2.2
    cam.rotation_euler = (-way).to_track_quat("-Z", "Y").to_euler()
    cam.data.angle = 0.5
    cam.data.clip_start = 0.01
    scene.collection.objects.link(cam)
    scene.camera = cam
    sun = bpy.data.objects.new("sun", bpy.data.lights.new("sun", "SUN"))
    sun.data.energy = 3
    sun.rotation_euler = (-(way + Vector((0.5, 0.3, 0.8)))).to_track_quat("-Z", "Y").to_euler()
    scene.collection.objects.link(sun)
    scene.world = bpy.data.worlds.new("w")
    scene.world.use_nodes = True
    scene.world.node_tree.nodes["Background"].inputs[0].default_value = (0.55, 0.6, 0.68, 1)
    scene.view_settings.view_transform = "Standard"
    scene.render.engine = "CYCLES"
    scene.cycles.samples = 24
    scene.cycles.use_denoising = False
    scene.render.resolution_x, scene.render.resolution_y = 640, 480
    scene.render.filepath = os.path.join(os.path.abspath(out), name + ".png")
    bpy.ops.render.render(write_still=True)


def main():
    args = sys.argv[sys.argv.index("--") + 1:]
    view = (-1.0, 0.9, -1.6)
    if "--view" in args:
        i = args.index("--view")
        view = tuple(map(float, args[i + 1].split(",")))
        del args[i:i + 2]
    os.makedirs(args[0], exist_ok=True)
    for name in args[1:]:
        render(name, args[0], view)


main()
