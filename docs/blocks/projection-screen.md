# Motorised Projection Screen

A drop-down screen for the [Video Projector](/blocks/projector): a case with a motor in it, matte white cloth with a black mask round it, a tension cable down each side, and a weighted bar at the bottom. It goes up and down from its own menu, from the [Projection Screen Remote](/items/screen-remote), or with redstone.

## Registry ID

`ndidisplays:projection_screen`

## Crafting

See [Recipes](/reference/recipes) (`projection_screen.json`).

Iron ingots, redstone, white wool, black dye.

## Placement

| Click | Result |
|-------|--------|
| The underside of a block (ceiling, truss) | The case hangs from it, with the white side towards you |
| The side of a block | The case is fixed flat to that wall |

The block is the middle of the case. The case and the cloth reach out to both sides of it, as far as the picture is wide. They have no collision, so players walk through them.

## Menu

Right-click the case. Changes apply at once.

| Setting | Range | Meaning |
|---------|-------|---------|
| Picture width | 1 to 24 m | Width of the white area. The black mask comes on top |
| Aspect | 16:9, 16:10, 4:3, 1:1, 1.85:1, 2.39:1, 32:9, 9:16 | Shape of the white area |
| Speed | 0.05 to 2 m/s | How fast the cloth runs |
| Black drop | 0 to 16 m | Black cloth above the picture, to bring it down to eye level under a high ceiling |
| Set lower limit 1 m above the floor | | Works out the black drop for you |

The menu also shows the picture's size, how far the bar stops above the floor, and Up, Stop and Down keys. The screen stops by itself at both limits, and can be stopped anywhere between them.

## Projecting on it

Point a projector at the white side. The picture stays on the cloth while the screen moves, and only on the white: the mask and the back stay dark. A lowered screen keeps the light off whatever is behind it. Raise it, and the same projector lights the wall or the set behind.

To fill the screen, give the projector the same aspect and trim its lens until the picture reaches the black mask.

## Redstone

Works like the 12 V trigger input of a real screen. Power arriving at the block lowers the screen, power going away raises it. Only the change counts, so the remote still works while a lever is on.

## Limits

- With a shader pack on, projectors throw no picture, here or anywhere else.
- A screen can ride a Concert Stage Craft truss, but a projector's picture does not land on it until the truss has stopped.
