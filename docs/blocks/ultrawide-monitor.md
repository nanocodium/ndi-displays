# Ultrawide Monitor

![Ultrawide monitor](/img/blocks/ultrawide_monitor.png)

A curved 32:9 desk monitor, **three blocks wide**. It shows one NDI source at the resolution it arrives in.

Place it like a bed: the block you click is the middle, and it needs the cells to its left and right free. Breaking any part takes the whole monitor down and gives back one item.

## Registry ID

`ndidisplays:ultrawide_monitor`

## Crafting

See [Recipes](/reference/recipes) (`ultrawide_monitor.json`).

## Configuration

Right-click any part: pick the source, set brightness. The [NDI Configuration Card](/items/ndi-config-card) writes its stored name onto it.

The whole panel is screen: 32:9, the shape of a real 5120x1440 monitor. A camera set to **5120x1440** or **2560x720** fits it exactly. For any other shape, **Picture** picks what happens:

| Picture | Result for a 16:9 feed |
|---------|------------------------|
| Fill (default) | Edge to edge, top and bottom cut off |
| Stretch | Edge to edge, pulled wide |
| Whole | All of it, dark at the sides |

## NDI behavior

**Receive.** Direct video, like the [Pro Monitor](/blocks/pro-monitor). With [RackWorks](/stage/rackworks), a BNC cable patches it directly.

## Limits

One source per monitor.
