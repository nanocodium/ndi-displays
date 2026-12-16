# Handheld Camera

![Handheld camera](/img/items/handheld_camera.png)

Item, not a block. While held, the client publishes the player's view as `MC Handheld <player>`. Several players can each carry one.

## Registry ID

`ndidisplays:handheld_camera`

## Crafting

See [Recipes](/reference/recipes) (`handheld_camera.json`).

## Configuration

Press **V** to look through it. You keep walking and aiming as usual, the mouse wheel zooms, and **V** lowers it again. Other players see you holding the camera up.

Right-click for its menu: live on/off, resolution (up to 5120x1440), frame rate and lens. The same settings are in the [client config](/reference/config).

## NDI behavior

**Send** while the item is held: `MC Handheld <player>`.

## Multiplayer

Named per player, so several operators can each carry one without clashing. Still only machines that are allowed to broadcast will publish ([Multiplayer](/guide/multiplayer)).

## Limits

First-person view of the holding player. Unloaded chunks are black. Capture budget shared with other live rigs.

## Integrations

None required.
