# Camera Remote

Drives a [jib](/blocks/cameras#jib-camera) or a [track dolly](/blocks/cameras#track-dolly) by hand from up to 128 blocks away, and aims any placed camera.

## Registry ID

`ndidisplays:camera_remote`

## Crafting

See [Recipes](/reference/recipes) (`camera_remote.json`).

Sticks, iron nuggets, redstone, blue dye.

## Use

| Action | Result |
|--------|--------|
| Right-click a camera | Link the remote to it |
| Right-click the air | Take control of the linked camera |

While in control:

| Input | Dolly | Jib |
|-------|-------|-----|
| Forward / back keys (W / S) | Drive along the rail | Arm up / down |
| Left / right keys (A / D) | - | Swing the arm |
| Jump key (Space) | Stop it, or let it run by itself again | Stop it, or let it sweep by itself again |
| Mouse | Pan and tilt | Pan and tilt |
| Scroll | Zoom | Zoom |
| V | Your own eyes or through the lens | Your own eyes or through the lens |
| Esc | Leave. It stays where you put it | Leave. It stays where you put it |

The arrow keys work too. The dolly drives at the speed set in its menu.

**Take control** in the camera's own menu does the same without a remote, from within 64 blocks. The **Movement** button next to it only switches between automatic and by hand.

## Multiplayer

Everyone sees the same movement. If the operator disconnects with a key held, the rig stops within two seconds. Build and claim rules are the same as for the hoist remote.
