"""Screen hardware: cabinet skins, the see-through panel, the boxes behind big screens, the cable cam desk."""
import json
import math
import os

from lib import ROOT, Model, model_json


def cabinet_back():
    """The back of an LED cabinet. The block draws the LED face and the plain sides; this is all that
    sits inside them, between z 14 and 16, kept lean because a wall has hundreds.
    frame: what stretches with the cabinet. gear: what keeps its shape on the wider 45 degree one."""
    m = Model("led_cabinet", 1024)
    z = 16.0
    m.part("frame")
    m.box("powder", 0.05, 0.05, 14.3, 15.95, 15.95, 14.65, 0)
    for a, b in ((0.0, 1.0), (15.0, 16.0)):                                           # die-cast frame
        m.box("powder_grey", a, 0, 14.6, b, 16, z, 0.085)
        m.box("powder_grey", 1.0, a, 14.6, 15.0, b, z, 0.085)
    for turn in (45, -45):
        with m.at((8, 8, 0), "z", turn):
            for s in (-1, 1):
                m.box("powder_grey", s * 4.6, -0.28, 14.6, s * 9.2, 0.28, 15.25, 0)
    for s in (-1, 1):
        m.box("powder_grey", 8 + s * 3.7, 7.7, 14.6, 8 + s * 7.05, 8.3, 15.15, 0)
        for t in (-1, 1):                                                                # corner locks
            m.slab("steel", "z", (8 + s * 6.4, 8 + t * 6.4), 1.5, 1.5, 0.3, 14.6, 15.6, 0)
            m.cyl("orange", "z", (8 + s * 6.4, 8 + t * 6.4, 0), 0.42, 15.6, 15.85, 8, 0)
            with m.details():
                m.box("void", 8 + s * 6.4 - 0.26, 8 + t * 6.4 - 0.05, 15.84, 8 + s * 6.4 + 0.26, 8 + t * 6.4 + 0.05, 15.87, 0)
    m.part("gear")
    m.slab("alu_dark", "z", (8, 8), 7.6, 9.4, 0.5, 14.6, 15.6, 0.085)                       # power and data box
    z = 15.6
    for k in range(4):
        for s in (-1, 1):
            m.screw((8 + s * 3.4, 4.0 + k * 2.66, z), "z", 1, 0.16)
    with m.details():
        for k in range(11):
            m.slab("void", "z", (8, 11.9 - k * 0.27), 5.4, 0.13, 0.06, z - 0.03, z + 0.02, 0)
        m.slab("screen", "z", (6.6, 8.1), 1.9, 1.0, 0.1, z - 0.05, z + 0.03, 0)
        m.cyl("glow_green", "z", (8.4, 8.1, 0), 0.14, z - 0.05, z + 0.05, 14)
        m.cyl("glow_amber", "z", (9.0, 8.1, 0), 0.14, z - 0.05, z + 0.05, 14)
    m.text("glow_green", "OK 41C", (6.6, 8.1, z + 0.04), 0.42, "south")
    m.text("print", "LED P2.6", (9.6, 7.0, z + 0.01), 0.62, "south")
    for x, c in ((5.7, "blue"), (10.3, "plastic_white")):                                # twist-lock power in, out
        m.cyl("plastic", "z", (x, 4.9, 0), 0.95, z - 0.05, z + 0.2, 14, 0)
        m.cyl(c, "z", (x, 4.9, 0), 0.78, z + 0.15, z + 0.35, 14, 0)
        with m.details():
            m.cyl("void", "z", (x, 4.9, 0), 0.5, z + 0.3, z + 0.37, 24, 0)
    for x in (7.3, 8.7):                                                                 # data in, out
        m.box("steel", x - 0.5, 4.4, z - 0.05, x + 0.5, 5.4, z + 0.22, 0)
        with m.details():
            m.box("void", x - 0.36, 4.6, z + 0.2, x + 0.36, 5.2, z + 0.24, 0)
    m.hdmi((6.9, 6.4, z), 1.2, flat=True)
    for s in (-1, 1):                                                                    # handles
        x = 8 + s * 5.3
        m.tube("alu", [(x, 5.3, 14.6), (x, 5.5, 15.6), (x, 10.5, 15.6), (x, 10.7, 14.6)], 0.26, 6, 0)
    m.tube("rubber", [(5.7, 4.1, 15.5), (5.2, 2.9, 15.3), (3.6, 2.0, 14.9), (2.2, 2.3, 14.8)], 0.2, 5, 1)
    m.tube("rubber", [(8.7, 4.5, 15.5), (9.2, 3.0, 15.2), (11.0, 2.0, 14.9), (13.8, 2.4, 14.8)], 0.14, 4, 1)
    return m


def cabinet():
    cabinet_back().picture("led_panel_back", 512, 15.2)                                  # flying tiles far away
    m = cabinet_back()
    m.hide(lambda n, c: n.z < -0.9 or (abs(n.x) > 0.9 and abs(c.x - 8) > 7.9) or (abs(n.y) > 0.9 and abs(c.y - 8) > 7.9))
    m.finish(quads=True, outputs={"led_cabinet_frame": (["frame"], (0, 0, 0), 1), "led_cabinet_gear": (["gear"], (0, 0, 0), 1)})


    sides = {k: "#side" for k in ("east", "west", "up", "down")}
    upright = ([0, 0, 14], [16, 16, 16])
    led_block("led_panel", [(*upright, dict(sides, north="#front"))], [((0, 0, 0), 1, (0, 0, 0))])
    led_block("led_ceiling", [([0, 14, 0], [16, 16, 16], dict({k: "#side" for k in ("north", "south", "east", "west")}, down="#front"))],
              [((-90, 0, 0), 1, (0, 0, 0))])
    led_block("led_floor", [([0, 0, 0], [16, 2, 16], dict({k: "#side" for k in ("north", "south", "east", "west")}, up="#front"))],
              [((90, 0, 0), 1, (0, 0, 0))])
    # The second slab of a corner is two pixels shorter, where it meets the first.
    led_block("led_corner", [(*upright, dict(sides, north="#side")), ([0, 0, 0], [2, 16, 14], {k: "#side" for k in ("north", "east", "up", "down")})],
              [((0, 0, 0), 1, (0, 0, 0)), ((0, -90, 0), 14 / 16, (0, 0, -1))])
    led_block("led_corner_inner", None, [((0, 180, 0), 1, (0, 0, 0)), ((0, 90, 0), 14 / 16, (0, 0, 1))])
    lean = -8 * math.sqrt(0.5)
    led_block("led_panel_diagonal", None, [((0, 45, 0), math.sqrt(2), (lean, 0, lean))])


def led_block(name, boxes, backs):
    """An LED block: flat faces as plain boxes, and the cabinet mesh for each back.
    boxes: (from, to, {face: texture}); None keeps the boxes in the file. backs: (turn about the
    block's centre, how much wider the frame is, move in pixels)."""
    path = os.path.join(ROOT, "models", "block", name + ".json")
    with open(path) as fh:
        old = json.load(fh)
    shell = old["children"]["shell"] if "children" in old else old
    textures = {"front": "ndidisplays:block/led_panel_front", "side": "ndidisplays:block/led_panel_side", "particle": "ndidisplays:block/led_panel_side"}
    if boxes is None:
        elements = shell["elements"]
        for e in elements:
            e["faces"] = {k: f for k, f in e["faces"].items() if f["texture"] != "#back"}
    else:
        elements = [{"from": a, "to": b, "faces": {k: {"texture": t} for k, t in faces.items()}} for a, b, faces in boxes]
    mesh = name + "_back"
    turned(mesh, backs)
    children = {
        "shell": {"parent": "minecraft:block/block", "textures": textures, "elements": elements},
        "back": {"parent": "minecraft:block/block", "loader": "forge:obj", "model": "ndidisplays:meshes/%s.obj" % mesh,
                 "flip_v": True, "automatic_culling": False,
                 "textures": {"atlas": "ndidisplays:block/led_cabinet_atlas", "particle": "ndidisplays:block/led_panel_side"}}}
    data = {k: old[k] for k in ("__comment",) if k in old}
    data.update({"parent": "minecraft:block/block", "loader": "forge:composite", "textures": {"particle": textures["particle"]}, "children": children})
    with open(path, "w", newline="\n") as fh:
        json.dump(data, fh, indent=2)
        fh.write("\n")


def turned(mesh, backs):
    """Writes the cabinet backs of one block as one mesh. Forge can turn a model itself, but not round
    the same point in every version."""
    lines, count = ["mtllib gear.mtl"], [0, 0, 0]
    for turn, wide, move in backs:
        x, y = math.radians(turn[0]), math.radians(turn[1])
        def spin(p):
            p = (p[0], p[1] * math.cos(x) - p[2] * math.sin(x), p[1] * math.sin(x) + p[2] * math.cos(x))
            return (p[0] * math.cos(y) + p[2] * math.sin(y), p[1], p[2] * math.cos(y) - p[0] * math.sin(y))
        for part in ("frame", "gear"):
            w = wide if part == "frame" else 1
            here = [0, 0, 0]
            with open(os.path.join(ROOT, "meshes", "led_cabinet_%s.obj" % part)) as fh:
                for line in fh:
                    word, *rest = line.split()
                    if word == "v":
                        here[0] += 1
                        p = [float(c) - 0.5 for c in rest]
                        p = spin((p[0] * w, p[1], p[2]))
                        lines.append("v " + " ".join("%.5f" % (c + 0.5 + m / 16) for c, m in zip(p, move)))
                    elif word == "vt":
                        here[1] += 1
                        lines.append(line.strip())
                    elif word == "vn":
                        here[2] += 1
                        n = [float(c) for c in rest]
                        n = (n[0] / w, n[1], n[2])
                        size = math.sqrt(sum(c * c for c in n)) or 1
                        lines.append("vn " + " ".join("%.3f" % c for c in spin([c / size for c in n])))
                    elif word == "f":
                        lines.append("f " + " ".join("/".join(str(int(i) + o) for i, o in zip(c.split("/"), count)) for c in rest))
                    elif word != "mtllib":
                        lines.append(line.strip())
            count = [a + b for a, b in zip(count, here)]
    with open(os.path.join(ROOT, "meshes", mesh + ".obj"), "w", newline="\n") as fh:
        fh.write("\n".join(lines) + "\n")


def skins():
    """Flat pictures for the faces of the LED cabinets that are flat."""
    z = 8.0
    m = Model("led_panel_side")
    m.box("alu_dark", 0, 0, z - 1, 16, 16, z, 0.07)
    m.picture("led_panel_side", 128, z)

    m = Model("led_panel_front")
    m.box("plastic", 0, 0, z - 1, 16, 16, z, 0.03)
    n = 32
    for i in range(n):
        for j in range(n):
            x, y = (i + 0.5) * 16 / n, (j + 0.5) * 16 / n
            m.box("plastic_grey", x - 0.1, y - 0.1, z - 0.1, x + 0.1, y + 0.1, z + 0.02, 0)
    m.picture("led_panel_front", 256, z)


def particles():
    """The small pictures left for break particles."""
    for name, mat in (("camera_dark", "powder"),):
        m = Model(name)
        m.box(mat, -4, -4, 6, 20, 20, 8, 0)
        m.picture(name, 32, 8)


def blow_through():
    """LED strips with air between them in an aluminium frame; the strips' faces are at z 14."""
    m = Model("blow_through_panel", 512)
    for x in (0.0, 15.2):
        m.box("alu_dark", x, 0, 14.0, x + 0.8, 16, 15.26, 0.06)
        for k in range(5):
            with m.details():
                m.slab("void", "z", (x + 0.4, 2.2 + k * 2.9), 0.26, 0.8, 0.12, 15.24, 15.28, 0)
    for y in (0.0, 15.33):
        m.box("alu_dark", 0.8, y, 14.0, 15.2, y + 0.67, 15.26, 0.06)
    for k in range(39):
        x = 0.86 + k * 0.3665
        m.box("plastic", x, 0.67, 14.0, x + 0.16, 15.33, 14.43, 0)
        with m.details():
            for j in range(40):
                m.box("plastic_white", x + 0.03, 0.85 + j * 0.3665, 13.98, x + 0.13, 0.96 + j * 0.3665, 14.02, 0)
    for y in (4.2, 11.8):
        m.box("alu", 0.8, y - 0.14, 14.43, 15.2, y + 0.14, 14.7, 0.03)
    m.box("alu_dark", 7.63, 0.67, 14.5, 8.37, 15.33, 15.25, 0.06)
    m.slab("plastic", "z", (8, 8.3), 1.1, 8.8, 0.3, 15.2, 15.62, 0.06)
    m.hdmi((8, 5.2, 15.62), 0.85)
    m.text("print", "AIR P5.7", (8, 8.2, 15.62), 0.6, "south", turn=90)
    with m.details():
        m.cyl("glow_green", "z", (8, 12.0, 0), 0.12, 15.6, 15.65, 14, 0)
    for s in (-1, 1):
        for y in (1.6, 14.4):
            m.screw((8 + s * 7.6, y, 15.26), "z", 1, 0.2)
    m.finish()
    model_json("blow_through_panel", gui=0.625, rotation=(30, 45, 0))


def mounts():
    """What holds a big screen: a processor on a plate, seen only from behind the picture."""
    m = Model("screen_mount", 512)
    for deep, name in ((0, "mount"),):
        m.part(name)
        m.slab("alu_dark", "z", (8, 8), 8.0, 8.0, 0.8, 7.3, 7.9, 0.08)
        m.slab("powder", "z", (8, 8), 6.8, 6.0, 0.7, 7.8, 10.4, 0.3)
        for s in (-1, 1):
            for t in (-1, 1):
                m.cyl("alu", "z", (8 + s * 3.6, 8 + t * 3.6, 0), 0.42, 7.8, 9.0, 18, 0.08)
                m.screw((8 + s * 3.6, 8 + t * 3.6, 9.0), "z", 1, 0.24)
            m.slab("steel", "x", (8, 9.4), 3.6, 0.7, 0.3, 8 + s * 3.4, 8 + s * 3.9, 0.1)
        m.slots("void", "south", (5.6, 10.1, 10.4), 0.7, 0.16, 6, 0.96)
        m.slots("void", "south", (5.6, 9.7, 10.4), 0.7, 0.16, 6, 0.96)
        m.slots("void", "south", (5.6, 9.3, 10.4), 0.7, 0.16, 6, 0.96)
        m.text("print", "NDI", (8, 8.2, 10.4), 1.3, "south")
        m.hdmi((8, 7.15, 10.4), 0.9)
        m.ring("gold", "z", (5.7, 6.3, 0), 0.2, 0.36, 10.35, 10.8, 18, 0.04)
        m.ring("gold", "z", (6.7, 6.3, 0), 0.2, 0.36, 10.35, 10.8, 18, 0.04)
        for x in (7.6, 8.8):
            m.box("steel", x, 5.9, 10.3, x + 0.9, 6.7, 10.5, 0.04)
            with m.details():
                m.box("void", x + 0.12, 6.0, 10.48, x + 0.78, 6.55, 10.52, 0)
        m.cyl("plastic", "z", (10.6, 6.3, 0), 0.4, 10.3, 10.6, 20, 0.05)
        with m.details():
            m.cyl("glow_green", "z", (10.6, 7.2, 0), 0.1, 10.38, 10.43, 12, 0)
    m.finish()
    for name in ("multiview", "round_screen", "curved_screen"):
        model_json(name, "screen_mount", "screen_mount_atlas", gui=1.0, rotation=(20, 25, 0))
    # the sphere hangs round a hub with a flange on every side
    m = Model("sphere_hub", 512)
    m.lathe("powder", "y", (8, 0, 8), [(1.6, 4.4), (2.9, 5.2), (3.6, 6.6), (3.75, 8), (3.6, 9.4), (2.9, 10.8), (1.6, 11.6)], 48)
    m.ring("alu_dark", "y", (8, 0, 8), 3.4, 4.6, 7.4, 8.6, 48, 0.12)
    for k in range(12):
        a = math.pi * k / 6
        m.screw((8 + 4.15 * math.cos(a), 8.6, 8 + 4.15 * math.sin(a)), "y", 1, 0.2)
    for axis in ("x", "z"):
        for s in (-1, 1):
            m.cyl("alu", axis, (8, 8, 8), 1.0, 8 + s * 3.4, 8 + s * 5.0, 28, 0.12)
            m.ring("steel", axis, (8, 8, 8), 0.9, 1.5, 8 + s * 4.5, 8 + s * 5.0, 28, 0.08)
    for y0, y1 in ((11.4, 12.9), (3.1, 4.6)):
        m.cyl("alu", "y", (8, 0, 8), 1.0, y0, y1, 28, 0.12)
    m.finish()
    model_json("sphere_screen", "sphere_hub", "sphere_hub_atlas", gui=1.0)


def park_monitor():
    """The winch overview: a rugged box with keys on its edge, read from the front (-z)."""
    m = Model("winch_park_monitor", 512)
    m.slab("powder", "z", (8, 8), 11.0, 8.6, 0.9, 7.3, 9.6, 0.3)
    for s in (-1, 1):
        m.slab("rubber", "z", (8 + s * 5.1, 8), 1.4, 9.2, 0.6, 7.2, 9.8, 0.25)
        m.tube("alu", [(8 + s * 4.6, 5.6, 9.5), (8 + s * 4.6, 5.8, 10.6), (8 + s * 4.6, 10.2, 10.6), (8 + s * 4.6, 10.4, 9.5)], 0.22, 10, 4)
    m.slab("screen", "z", (8, 8.4), 8.4, 6.4, 0.2, 7.26, 7.4, 0)
    m.text("glow_cyan", "WINCH PARK", (8, 10.9, 7.26), 0.6, "north")
    with m.details():
        for k in range(8):
            x = 11.4 - k * 0.97
            up = (1.0, 2.6, 1.8, 3.4, 2.2, 0.8, 3.0, 1.4)[k]
            m.box("plastic_grey", x - 0.08, 6.1, 7.24, x + 0.08, 10.2, 7.28, 0)
            m.box("glow_green" if k != 3 else "glow_amber", x - 0.26, 6.1 + up, 7.22, x + 0.26, 6.5 + up, 7.28, 0)
        for k in range(8):
            m.box("print_dim", 11.1 - k * 0.97 - 0.1, 5.6, 7.24, 11.5 - k * 0.97, 5.75, 7.28, 0)
    for k in range(6):
        m.slab("glow_red" if k == 0 else "plastic_grey", "z", (11.0 - k * 1.2, 4.45), 0.8, 0.5, 0.15, 7.05, 7.4, 0.06)
    m.slots("void", "south", (5.6, 8.0, 9.6), 0.7, 0.18, 6, 0.96)
    m.slots("void", "south", (5.6, 7.5, 9.6), 0.7, 0.18, 6, 0.96)
    m.hdmi((8, 5.6, 9.6), 1.1, word="HDMI")
    m.text("print", "WINCH PARK", (8, 9.2, 9.6), 0.75, "south")
    m.finish()
    model_json("winch_park_monitor", gui=1.0, rotation=(15, 205, 0))


def desk():
    """The cable cam pilot's desk: two sticks, speed lever, flight screen. The pilot stands at -z."""
    m = Model("active_cam_controller")
    for s in (-1, 1):
        m.prism("powder", "x", [(0, 4.2), (0, 12.6), (1.0, 13.0), (7.4, 12.4), (6.0, 2.2), (5.2, 2.0), (4.4, 4.8), (0.9, 5.4)], 8 + s * 6.1, 8 + s * 6.9, 0.14)
    for z in (4.6, 12.2):
        m.box("rubber", 1.3, 0, z - 0.5, 14.7, 0.4, z + 0.5, 0.12)
    m.prism("powder_grey", "x", [(4.8, 1.6), (5.9, 1.4), (7.5, 12.6), (6.2, 12.8)], 1.6, 14.4, 0.3)
    tilt = math.degrees(math.atan2(1.6, 11.2))
    with m.at((0, 5.92, 1.6), "x", -tilt):                                              # the sloping top: y 0, z runs away from the pilot
        m.slab("plastic", "y", (8, 5.0), 12.2, 9.4, 0.5, -0.1, 0.1, 0.04)
        for x, name in ((12.2, "PAN TILT"), (3.8, "FLY")):
            m.slab("alu_dark", "y", (x, 3.2), 3.0, 3.0, 0.6, 0.05, 0.25, 0.06)
            m.lathe("rubber", "y", (x, 0, 3.2), [(1.1, 0.2), (1.0, 0.45), (0.7, 0.6), (0.6, 0.85), (0.35, 0.95), (0.3, 1.3)], 30)
            m.lathe("plastic", "y", (x, 0, 3.2), [(0.26, 1.2), (0.32, 2.0), (0.5, 2.3), (0.52, 2.9), (0.36, 3.15), (0.0001, 3.15)], 26, False)
            m.cyl("red", "y", (x, 0, 3.2), 0.2, 3.1, 3.3, 16, 0.06)
            m.text("print", name, (x, 0.1, 1.2), 0.5, "up")
        m.slab("alu_dark", "y", (8, 3.4), 1.5, 4.2, 0.3, 0.05, 0.2, 0.05)                  # speed lever
        with m.details():
            m.box("void", 7.9, 0.18, 1.6, 8.1, 0.22, 5.2, 0)
            for k in range(9):
                m.box("print", 8.35, 0.18, 1.7 + k * 0.42, 8.6, 0.22, 1.76 + k * 0.42, 0)
        m.box("steel", 7.9, 0.1, 3.7, 8.1, 1.1, 3.95, 0.03)
        m.slab("orange", "y", (8, 3.82), 1.0, 0.6, 0.2, 1.0, 1.45, 0.1)
        for k in range(5):
            g = ("glow_red", "glow_green", "plastic_white", "plastic_white", "glow_amber")[k]
            m.slab(g, "y", (11.0 - k * 1.5, 6.6), 1.1, 0.8, 0.15, 0.05, 0.32, 0.06)
            m.text("void", ("REC", "PLAY", "STOP", "LOOP", "FLY")[k], (11.0 - k * 1.5, 0.32, 6.6), 0.36, "up")
        m.cyl("yellow", "y", (2.9, 0, 7.2), 1.0, 0.05, 0.25, 30, 0.04)
        m.cyl("red", "y", (2.9, 0, 7.2), 0.75, 0.2, 0.8, 30, 0.14)
        m.cyl("alu", "y", (13.1, 0, 7.2), 0.6, 0.1, 0.7, 30, 0.1)
        with m.details():
            m.box("orange", 13.06, 0.69, 6.7, 13.14, 0.72, 7.2, 0)
    # flight screen on a short arm
    m.cyl("alu_dark", "y", (8, 0, 12.2), 0.6, 7.0, 8.4, 24, 0.08)
    with m.at((8, 8.0, 11.9), "x", 14):
        m.slab("plastic", "z", (0, 1.4), 11.6, 5.6, 0.4, -0.3, 0.5, 0.12)
        m.slab("screen", "z", (0, 1.45), 11.0, 5.0, 0.1, -0.34, -0.2, 0)
    m.tube("rubber", [(10.0, 6.6, 12.7), (11.2, 4.4, 13.5), (11.6, 1.6, 13.4), (12.4, 0.3, 14.2)], 0.16, 8, 5)
    m.finish()
    model_json("active_cam_controller", gui=0.68, rotation=(30, 205, 0))


MODELS = {"led_cabinet": cabinet, "led_skins": skins, "particles": particles, "blow_through_panel": blow_through, "mounts": mounts,
          "winch_park_monitor": park_monitor, "active_cam_controller": desk}
