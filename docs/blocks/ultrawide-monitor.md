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

A 32:9 source fills the panel. A narrower one, such as a 16:9 program feed, is shown whole in the middle with black at the sides.

## NDI behavior

**Receive.** Direct video, like the [Pro Monitor](/blocks/pro-monitor).

## Limits

One source per monitor.
