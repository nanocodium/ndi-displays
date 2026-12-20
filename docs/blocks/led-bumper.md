# LED Wall Bumper

The flying bar of an LED screen, as on real touring cabinets: a powder-coated 50 mm square tube with rounded edges, a pickup plate with five holes braced by gussets, a galvanised bow shackle through the centre hole, two red cam-lock levers with locating pins into the cabinet, and a yellow WLL 750 kg rating label. Neighbouring bumpers are bolted together by splice plates; bolted end plates close the outer ends.

Two ways to fit it:

- **On a wall.** Place it on top of an [LED Wall Panel](/blocks/led-panel): it takes the panel's facing and sits on the cabinet plane.
- **On a ceiling, pixels facing down.** Hang [LED floor tiles](/blocks/led-floor) on the ceiling (click the underside of a block, or of a bumper), then place bumpers on top of them: the bar lies flat in the middle of the cell, running across your view. A run of flat bumpers carries a whole LED ceiling, picture facing the audience below.

Placed anywhere else, it faces you.

## Registry ID

`ndidisplays:led_bumper`

## Crafting

See [Recipes](/reference/recipes) (`led_bumper.json`): one chain over three iron ingots gives two bumpers.

## Rigging with Concert Stage Craft

Needs Concert Stage Craft **1.1.1+** (its hoist API). Nothing to configure.

- **On a chain hoist.** Lower the hook into the bumper's cell, or, for a wall bar, into the cell right behind the screen line (the bar hugs that edge of its own cell). The hook is drawn down onto the shackle. Raise the hoist: the bumper and the whole wall hanging under it go up; lower it and they come down. Fly a wide wall on several bumpers and several hoists moved together.
- **Under a truss.** Put the bumper right under a truss block: the shackle is replaced by a truss adapter (two straps up to a half-coupler on the chord). The wall then travels with the truss when a tower or a hoist lifts it.
- **What follows.** CSC takes the bumper as a hoist load (`ndi*` namespace and the `concertstage:hoist_load` tag the mod ships), then every NDI block hanging under it: the wall cabinets, or the ceiling tiles of a flat run. A wall that also stands on the floor is not torn off the ground.

Without Concert Stage the bumper is a decorative, placeable bar, and the NDI [chain hoist](/blocks/chain-hoist) flies it like any other block.

## Limits

- Cardinal walls only: no bar for 45° wings.
- Facing down works with the LED floor tiles hung on the ceiling. A vertical [LED Wall Panel](/blocks/led-panel) cannot face down.
- While CSC moves a load it draws its hook plumb in the cell, so during the travel the hook hangs a little behind and above the shackle; it is back on the shackle when the hoist stops.
- One shackle per bumper, at the centre. No bridle, no load cell, no weight check.

## Integrations

[Concert Stage Craft](/reference/integrations) hoists and trusses.
