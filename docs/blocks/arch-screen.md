# Arched LED Screen

![Arched LED screen on a Concert Stage roof](/img/blocks/arch_screen.png)

A flat screen that bends up in the middle, for the front of an arched stage roof. (The [Curved LED Screen](/blocks/curved-screen) wraps round you instead.)

## Registry ID

`ndidisplays:arch_screen`

## Crafting

See [Recipes](/reference/recipes) (`arch_screen.json`).

## On a Concert Stage roof

Place it on or near the arch, within 8 blocks, from the side the audience is on. It takes the span, rise and truss depth of the roof and sits just in front of the end truss. After changing the roof, open the menu and press **Match CSC Roof**, then Apply.

Only arcs are matched, not gables or slopes. Roof ends past the trusses (the overhang) stay bare.

## Configuration

Right-click the mount: source, pitch, test pattern, brightness, crop, DMX, and

| Setting | Range |
|---------|-------|
| Span | 1 to 128 m |
| Rise | 0.1 to 64 m, at most half the span |
| Height | 0.25 to 16 m, across the band |
| Shape | **Arched band**: the picture bends along the arch. **Filled, flat bottom**: the screen also fills the space under the arch, and the picture stays straight with its corners cut off |
| Forward, height and side offset | 128 m either way, from the mount |
| Mount | Shown or hidden |

## NDI behavior

**Receive only.**

## Multiplayer

Client receive. Config on the server. Server and players need the same version.

## Integrations

[Concert Stage Craft](/reference/integrations) (optional, for the roof). Shimmer (optional). Theatrical 2ch screen DMX (optional).
