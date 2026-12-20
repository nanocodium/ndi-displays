# NDI Router

![NDI router](/img/blocks/ndi_router.png)

A little square box that sits on a table or a front-of-house desk. It publishes a **stable output name** and forwards whichever source is patched to it. Uses NDI routing — no decode, no re-encode, no extra GPU cost.

Rename the output once in OBS; re-patch the router when the show changes.

## Registry ID

`ndidisplays:ndi_router`

## Crafting

See [Recipes](/reference/recipes) (`ndi_router.json`).

## Configuration

Press the numbered keys on the front to pick a source; the small screen shows what is patched. Right-click anywhere else for the settings: output name, patched source and test pattern.

## NDI behavior

**Send (route).** Output name is what OBS should lock to. Input is any discovered source. Forwarding is an NDI route, not a Minecraft texture.

## Multiplayer

Only the [broadcast](/guide/multiplayer) client should publish router outputs, same as cameras.

## Limits

Routing still needs the Runtime. No LED simulation on the block itself.

## Integrations

Optional: [RackWorks](/stage/rackworks) adds two BNC inputs, one output, and a 1U version for racks.
