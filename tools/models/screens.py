"""The motorised projection screen and its handset. Centimetres, front +z, like the camera rigs."""
import math

from lib import Model, model_json
from cameras import drawn, front, held


def rounded_case(w=24.0, h=26.0, r=3.2, steps=4):
    """Section of the case as (y, z): an extruded box, round at the front, tight at the back."""
    out = []
    for cy, cz, rr, a in ((h - r, w / 2 - r, r, 0), (h - 1.0, 1.0 - w / 2, 1.0, 270), (1.0, 1.0 - w / 2, 1.0, 180), (r, w / 2 - r, r, 90)):
        n = steps if rr > 2 else 1
        for k in range(n + 1):
            t = math.radians(a + 90 * (1 - k / n))
            out.append((cy + rr * math.cos(t), cz + rr * math.sin(t)))
    return out


def case(m, x0, x1):
    m.prism("powder", "x", rounded_case(), x0, x1, 0)
    # the slot the cloth comes out of
    m.box("void", x0, -0.04, 1.6, x1, 0.1, 7.6, 0)
    with m.details():
        for y in (6.2, 19.8):                              # rail grooves along the front
            m.box("void", x0, y - 0.35, 11.96, x1, y + 0.35, 12.05, 0)
        m.box("powder_grey", x0, -0.06, 1.2, x1, 0.02, 1.7, 0)
        m.box("powder_grey", x0, -0.06, 7.5, x1, 0.02, 8.0, 0)


def bar(m, x0, x1, y=0.0, z=0.0):
    """The weighted batten; the cloth goes into its top."""
    m.prism("alu_dark", "x", [(y + a, z + b) for a, b in ((0.0, -0.9), (0.0, 0.9), (-0.8, 1.5), (-4.0, 1.5), (-5.0, 0.8), (-5.0, -0.8), (-4.0, -1.5), (-0.8, -1.5))], x0, x1, 0)
    with m.details():
        m.box("alu", x0, y - 2.7, z + 1.46, x1, y - 2.2, z + 1.53, 0)


def cap(m, side, motor):
    m.prism("plastic", "x", [((y - 13) * 1.04 + 13, z * 1.04) for y, z in rounded_case()], 0, side * 3.4, 0.6, 2)
    for y, z in ((4.0, -8.5), (4.0, 7.5), (22.0, -8.5), (22.0, 7.5)):
        m.screw((side * 3.4, y, z), "x", side, 0.55)
    if not motor:
        m.cyl("alu_dark", "x", (0, 13, 0), 2.6, side * 3.2, side * 3.9, 26, 0.2)
        return
    face = "east" if side > 0 else "west"
    m.slab("plastic_grey", "x", (15.0, 0), 9.0, 12.0, 1.0, side * 3.2, side * 4.8, 0.3)      # receiver and limit switches
    m.text("print", "SCREEN MOTOR", (side * 4.8, 17.6, 0), 1.15, face)
    m.text("print_dim", "230V~ 50Hz  RF 433MHz", (side * 4.8, 16.0, 0), 0.8, face)
    with m.details():
        m.cyl("glow_green", "x", (0, 13.2, -3.8), 0.35, side * 4.7, side * 4.95, 14, 0)
        for z, c in ((0.4, "yellow"), (3.4, "plastic_white")):
            m.cyl(c, "x", (0, 13.2, z), 0.7, side * 4.7, side * 4.95, 18, 0)
            m.box("void", side * 4.9, 13.1, z - 0.5, side * 5.0, 13.3, z + 0.5, 0)
    m.cyl("plastic", "x", (0, 6.0, -5.0), 1.1, side * 3.2, side * 5.2, 18, 0.2)
    m.tube("rubber", [(side * 5.0, 6.0, -5.0), (side * 6.8, 6.6, -5.6), (side * 7.0, 14.0, -8.0), (side * 6.0, 24.0, -9.0), (side * 5.6, 28.8, -9.0)], 0.5, 9, 5)


def projection_screen():
    """Extrusions are a metre long, repeated and fitted to the screen's width by the renderer."""
    m = Model("projection_screen", 2048, cm=True)
    with front(m):
        m.part("body", 0)
        case(m, -50, 50)
        m.part("bar", 200)
        bar(m, -50, 50)
        for name, side, aside in (("end_l", -1, 400), ("end_r", 1, 480)):
            m.part(name, aside)
            cap(m, side, side < 0)
        m.part("bracket_top", 560)
        m.box("steel", -3, 25.9, -10.5, 3, 26.6, 10.5, 0.12)
        for z in (-7.0, 7.0):
            m.cyl("zinc", "y", (0, 0, z), 0.6, 26.4, 29.0, 14, 0)
            m.cyl("zinc", "y", (0, 0, z), 1.2, 26.5, 27.4, 6, 0.1)
        m.box("steel", -4, 28.4, -10.5, 4, 29.0, 10.5, 0.12)
        m.part("bracket_wall", 640)
        m.box("steel", -4, 2.0, -14.0, 4, 28.0, -13.4, 0.12)
        m.box("steel", -3, 25.9, -14.0, 3, 26.6, 4.0, 0.12)
        m.box("steel", -3, 8.0, -13.8, 3, 18.0, -11.8, 0.12)
        for name, side, aside in (("bar_l", -1, 720), ("bar_r", 1, 760)):
            m.part(name, aside)
            m.box("plastic", 0, -5.3, -1.8, side * 2.4, 0.3, 1.8, 0.4)
            m.cyl("steel", "y", (side * 0.4, 0, 0), 0.45, 0.2, 2.2, 12, 0.1)                   # cable tensioner
        # the item: a small one, half way down
        m.part("icon", 900)
        with m.at((0, 0, 0)):
            case(m, -38, 38)
            for s in (-1, 1):
                with m.at((s * 38, 0, 0)):
                    cap(m, s, s < 0)
            m.box("cloth", -35, -46, 4.2, 35, 0.5, 4.8, 0)
            m.box("plastic_white", -31, -42, 4.7, 31, -8, 5.0, 0)
            bar(m, -36, 36, -46, 4.5)
    game = {"projection_screen": drawn(lambda n: n != "icon")}
    m.finish("entity", outputs=dict(game, projection_screen_item=held(1.05, -11, ["icon"])))
    m.finish_copy("projection_screen_atlas")
    model_json("projection_screen", "projection_screen_item", "projection_screen_atlas", gui=0.95, rotation=(15, 205, 0), folder="item")


def screen_remote():
    m = Model("screen_remote", 512, cm=True)
    with front(m):
        m.part("remote")
        m.slab("plastic", "z", (0, 8.0), 5.6, 16.0, 1.6, -1.1, 1.1, 0.5, 6)
        m.slab("plastic_grey", "z", (0, 8.0), 4.8, 15.0, 1.3, 1.0, 1.3, 0.12, 6)
        m.cyl("glow_red", "z", (0, 14.4, 0), 0.28, 1.2, 1.45, 14, 0.05)
        m.text("print", "SCREEN", (0, 13.3, 1.3), 0.85, "south")
        for y in (11.0, 8.0, 5.0):
            m.slab("rubber", "z", (0, y), 3.6, 2.3, 0.7, 1.2, 1.75, 0.18, 4)
        with m.details():
            m.prism("print", "z", [(-0.75, 10.55), (0.75, 10.55), (0, 11.55)], 1.7, 1.8, 0)
            m.box("print", -0.5, 7.5, 1.7, 0.5, 8.5, 1.8, 0)
            m.prism("print", "z", [(-0.75, 5.45), (0, 4.45), (0.75, 5.45)], 1.7, 1.8, 0)
        m.text("print_dim", "RF 433", (0, 2.4, 1.3), 0.7, "south")
    m.finish(outputs={"screen_remote_item": held(5.0, 8)})
    model_json("screen_remote", "screen_remote_item", "screen_remote_atlas", gui=0.95, rotation=(10, 205, 0), folder="item")


MODELS = {"projection_screen": projection_screen, "screen_remote": screen_remote}
