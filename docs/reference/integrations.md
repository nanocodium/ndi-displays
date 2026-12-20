# Integrations

All optional. The mod loads without them.

| Mod | Side | What you get | Without it |
|-----|------|----------------|------------|
| [Shimmer](https://www.curseforge.com/minecraft/mc-mods/shimmer) `1.20.1-0.2.0+` | Client | Live wall/floor/curve content in the bloom pipeline | Still video, no extra bloom |
| [Theatrical](https://github.com/theatricalmod/Theatrical) | Both | Winches and screens as DMX consumers; Extra Lights fixtures on a winch hook; fixtures on a [chain hoist](/blocks/chain-hoist) stay patched and keep their beams in flight | Manual winch GUI only; hoist still flies generic blocks |
| [Theatrical Extra Lights](/stage/extra-lights) | Client (beams) + Theatrical | Volumetric shafts on flown fixtures. Companion page — not a fixture catalog | Classic Theatrical cone, or no beam |
| SEF (Stage Entertainment Furnitures) | Both | Speakers and line arrays fly with wrench poses; mixer / processor patches remapped after landing. **Official jar — no fork** | Hoist still flies everything else; audio routing must be re-patched by hand |
| Concert Stage Craft (1.1.1+) | Both | [LED bumpers](/blocks/led-bumper) and every NDI block hung under a truss or a hook ride its chain hoists; the hook is drawn down onto the bumper shackle; a [Pro Monitor](/blocks/pro-monitor) hangs upside down under a truss | Bumpers and hung monitors are still placed; nothing lifts them but the NDI [chain hoist](/blocks/chain-hoist) |
| [RackWorks](/stage/rackworks) (4.4+) | Both | BNC cables carry pictures between cameras, routers, switchers, projectors and monitors; a 1U NDI router for its racks; an NDI Monitor app on its laptop and tablet | No 1U router, no cables; everything is patched by NDI name |
| Xaero Minimap / World Map | Client | Import world waypoints into a drone path | Path GUI without the import button |
| MCEF | Client | [Web Terminal](/blocks/web-terminal) and the Computer [Browser](/blocks/computer) app | Those surfaces stay dark; the rest of the Computer OS still runs |

`mods.toml` marks shimmer, theatrical, rackworks, xaerominimap, and xaeroworldmap as **non-mandatory**. MCEF is a dev/runtime extra (not listed there); see the repo `libs/` note.

DMX channel maps: [DMX](/kinetics/dmx).

Other mod authors: do not re-implement NDI or LED cabinets. Read [Interop & API](/devs/interop) and [Contributing](/devs/contributing).
