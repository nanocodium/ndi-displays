# RackWorks

[RackWorks](https://github.com/G0TH-mmy/Rackworks) adds flight cases, rack gear and real cables. It is **optional**: without it, every block of this mod still works, and only what is on this page is missing. Needs RackWorks 4.4 or newer.

## BNC cables

Plug a RackWorks BNC cable from an output into an input, the way you patch any other RackWorks gear. The input then shows that camera. No name to type, and renaming the camera later does not break the patch.

| Device | Outputs | Inputs |
|--------|---------|--------|
| Broadcast, PTZ, jib and track cameras | 1 | — |
| [NDI Router](/blocks/ndi-router) | 1 | 2 |
| 1U NDI Router | 1 | 2 |
| [Vision Switcher](/blocks/vision-switcher) | 1 | 8 |
| [Projector](/blocks/projector) | — | 1 |
| [Pro Monitor](/blocks/pro-monitor) | — | 1 |
| [Ultrawide Monitor](/blocks/ultrawide-monitor) | — | 1 |

Pull the cable and the input is empty again. The picture still travels over NDI, so the rules for [who broadcasts](/guide/multiplayer) stay the same.

## 1U NDI Router

![The 1U NDI router between two blank panels](/img/blocks/rackworks_router.png)

`ndidisplays:ndi_router_1u`

The [NDI Router](/blocks/ndi-router) as a rack unit. It is exactly **one rack unit** high and mounts in any free slot of a RackWorks rack, like RackWorks' own gear.

- **Power:** it has powerCON in and through on the back and stays dark without mains.
- **Pictures:** two SDI inputs and one SDI output on the back.
- **Front:** look at it with an empty hand and press the numbered keys to pick a source. Right-click anywhere else on the front for its settings.
- The output is called `MC Router <position> U<slot>` until you give it a name.
- Settings stay in the unit when you take it out, and when the whole rack is picked up.

Crafted from an NDI Router between two iron ingots. The recipe only exists with RackWorks installed.

## NDI Monitor app

![The NDI Monitor app on a RackWorks laptop](/img/blocks/rackworks_monitor.png)

RackWorks' laptop and tablet get an **NDI Monitor** app. Pick a source from the list to watch it.
