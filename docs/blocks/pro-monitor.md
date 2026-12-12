# Pro Monitor

![Pro monitor](/img/blocks/pro_monitor.png)

Production monitor: a desk display that shows **one** NDI source on its panel — the [multiview](/blocks/multiview)'s single-feed sibling, for director's desks, green rooms, and gallery walls.

It is one block wide and faces you when you place it, so a row of them makes a continuous strip.

Pure receiver: source name and brightness. No LED pitch, no bezels.

## Hanging upside down

Click the **underside** of a block (a truss chord, a ceiling) and the monitor hangs from it by its foot, the way a monitor is flown under a truss: base plate up, screen down, turned 180°. The picture is turned back, so it still reads the right way up. The hitbox follows. Under a Concert Stage Craft truss it travels with the truss when the rig is lifted.

## Registry ID

`ndidisplays:pro_monitor`

## Crafting

See [Recipes](/reference/recipes) (`pro_monitor.json`).

## Configuration

Right-click: pick the source, set brightness (0.1–1). The [NDI Configuration Card](/items/ndi-config-card) writes its stored name onto the panel.

Park it next to a [Vision Switcher](/blocks/vision-switcher) and point it at `MC Switcher <name>` for a program monitor.

## NDI behavior

**Receive.** Direct video, same family as the multiview.

## Multiplayer

Every viewing client pulls the named source. Settings live on the server.

## Limits

One source per block. Use a [Multiview](/blocks/multiview) when you need 2×2 / 3×3.

## Integrations

With [RackWorks](/stage/rackworks), a BNC cable patches it directly. Hung under a [Concert Stage Craft](/reference/integrations) truss, it rides the truss.

## Floor Wedge Monitor

`ndidisplays:wedge_monitor` is the same screen in a wedge that lies on the stage, leaning back 50° so a performer can look down at it. It has the same menu, takes the NDI Config Card and has an SDI socket on its back. Craft it from a Pro Monitor over three iron ingots.
