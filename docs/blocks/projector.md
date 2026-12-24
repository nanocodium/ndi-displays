# Video Projector

![Video projector](/img/blocks/projector.png)

Not a cabinet: a **light source with an image in it**. The block is the chassis; the picture is draped onto whatever world geometry the frustum hits — occlusion included — the way a real projector hits a cyc or a building.

Placement sets it **level and square**, throwing the way you face. **Straighten** in its menu puts it back there after you have aimed it. Fresh units come up on the **alignment grid**. Right-click opens the lens GUI.

Pan turns the projector on its mount and tilt swings it in the yoke, so you can see where it points. The SDI socket is on the back of the unit, and its cable follows.

## Hanging it

Click the **underside** of a block, such as a truss, and the projector hangs from it in a yoke under a flying frame, with a clamp in each corner. Under a [Concert Stage Craft](/reference/integrations) truss it goes up and down with the truss, and keeps its picture while it moves: the same NDI stream stays connected, and the light follows the lens.

## Registry ID

`ndidisplays:projector`

## Crafting

See [Recipes](/reference/recipes) (`projector.json`). Iron, glass, LED panel.

## Configuration

| Field | Meaning |
|-------|---------|
| Source | NDI name or substring (same matching as walls) |
| Pattern | Alignment grid by default; switch to **NDI Video** when the throw is framed |
| Yaw / pitch | World-absolute aim. Pitch ±85° |
| FOV | Vertical lens angle, 10–120° (default 40°) — this is the zoom |
| Aspect | Default 16:9 |
| Near / far | Throw. Far is also the geometry-scan budget, **2–1024** m (default 24) |
| Keystone H / V | Image-plane tilt, ±0.6 |
| Lens shift H / V | Fraction of frame, ±1.0 |
| Brightness | 0–1 (default 0.9) |
| Feather | Soft-edge width, up to 0.4 of the frame |
| Additive | Overlap blend: add light (`true`, default) or replace |
| Show frustum | Calibration wireframe |
| Speaker | Play the NDI source's sound out of the projector (default on) |
| Volume | Loudness of the speaker, 0–100% (default 100%) |

The [NDI Configuration Card](/items/ndi-config-card) can write the stored source onto the projector.

## Auto Fit

**Auto Fit** in the menu lines the picture up for you. It looks for a [projection screen](/blocks/projection-screen) within 80° of where the lens points and sets pan, tilt, zoom, shape, keystone and lens shift so the corners land on the corners of the cloth, as if it were all the way down. Without a screen it squares the picture up on the flat wall the lens points at, no larger than it was and not past the wall's edge.

The menu says how close it got. From far off to the side the corrections run out: move the projector straighter in front. Apply keeps the result, Cancel undoes it.

## NDI behavior

**Receive.** The drape is a world-space mesh, not an LED processor canvas. Shadows use a 2048 map (depth bias `-Dndidisplays.projectorShadowBias`, default `0.06` m). The beam starts at the glass of the lens and opens at the frustum angles. It shows as shafts of light in drifting haze and stops at whatever stands in it. Turn the light in the air off with `graphics.projectorBeam` in the [config](/reference/config#graphics).

## Sound

With **NDI Video** showing, the sound of the source comes out of the projector. It is loud close up, a quarter as strong halfway out, and gone at 48 blocks for this one, 24 for the [Classroom Projector](/blocks/classroom-projector). It is on by default.

- **Speaker** in the menu turns it off for that projector, for everyone.
- `sound.projectorSound` in the [config](/reference/config#sound), also on the options page, turns it off for you alone.
- The game's Jukebox/Note Blocks slider sets how loud it is for you.

Several projectors on one source play it once, from the direction of the nearest ones. The four loudest sources play at a time. A source with more than two channels is heard by its first two, mixed into one. Sound trails the picture by about a fifth of a second, a little more on a machine that stutters. Through the [server relay](/guide/multiplayer#server-relay) it trails a little more.

## Multiplayer

Every viewing client rebuilds the drape locally. Source name lives on the server.

## Limits

- Far throw is a performance budget: the drape scan stays inside the frustum cone (not a cube). 1024 m is allowed; keep it only as far as the surface you actually hit.
- Does not merge with LED walls. One projector, one frustum.
- Needs the NDI Runtime on the viewer for live video (patterns still draw without it).

## Integrations

[LittleTiles](https://modrinth.com/mod/littletiles) builds catch the picture on their real shape, slopes included, so a thin tile panel makes a projection screen. Glass tiles are not lit, like glass blocks. Tiles that are moving, such as an opening door, are not lit.

With [RackWorks](/stage/rackworks), a BNC cable patches it directly. [Concert Stage Craft](/reference/integrations) trusses carry it. [Shimmer](/reference/integrations) bloom does not apply (this is not an LED mesh).
