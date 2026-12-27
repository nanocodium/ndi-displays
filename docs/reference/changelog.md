# Changelog

This page follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
The same notes live in [`CHANGELOG.md`](https://github.com/nanocodium/ndi-displays/blob/main/CHANGELOG.md) at the repo root.

Current artifact: **`ndidisplays-1.20.1-1.4.1-beta.1-all.jar`** — Minecraft **1.20.1**, Forge **47.x**, Java 17.

## [Unreleased]

### Added

- **[LED Wall Bumper](/blocks/led-bumper) at any height under a truss**, up to 17 blocks. Right-click it with an empty hand to lower the whole bar a block at a time on longer straps, sneak and right-click to raise it. On top of a finished wall the click reaches up to the truss instead. The straps are blocks, so a tower or hoist that lifts the truss takes the wall along. Bumpers already placed stay as they are. Server and players need the same version.
- **Shared computers.** In multiplayer everyone now sees the same desktop on a computer: on its monitor, on the seat screen and in its NDI source. Windows, pointer, text, drawings, timers and the drive go through the server and are saved with the world. Notes and pictures on a computer's drive are therefore visible to the other players near it. In the browser only the typed address is shared. The server and each player need this version for it; without it the others can still join, with a desktop of their own.
- **Performance modes** on the options page and in the config: Low, Medium, High and Ultra, with single settings for models, LED pixels, projector beams and projector shadows. High is how it looked before.
- **Projector speakers.** The sound of an NDI source comes out of the projector showing it and fades with distance. Each projector has a switch and a volume in its menu, and the options page turns it off for you alone. The server relay carries the sound too, at about 24 KB/s per listener, and only while the source has any. Server and players need the same version.
- **Auto Fit** in the projector menu. It fits the picture to the projection screen in front of the lens, or squares it up on a flat wall, and says how close it got.
- **[Classroom Projector](/blocks/classroom-projector)** (`classroom_projector`). A small white projector. Under a ceiling it hangs on a telescopic pole, 0.35 to 4 m long, set in its menu. On a table or floor it sits on a small stand.
- **Projectors turn on their mount.** Pan turns the yoke and tilt swings the projector in it, standing or hung, and the light follows the lens. Before, only the light moved. A cable in the SDI socket on its back moves with it.
- **[Motorised Projection Screen](/blocks/projection-screen)** (`projection_screen`). A drop-down screen for the projector, hung under a ceiling or truss or fixed to a wall: motor case, white cloth with a black mask, tension cables and a weighted bar. Width (1 to 24 m), shape, speed and lower limit are set in its menu. The projector's picture stays on the cloth while it moves, and a lowered screen keeps the light off what is behind it. Redstone lowers and raises it.
- **[Projection Screen Remote](/items/screen-remote)** (`screen_remote`). Pair up to 16 screens by right-clicking them, then send them up or down, or stop them on the way.
- **Projectors light [LittleTiles](https://modrinth.com/mod/littletiles).** The picture lands on the tiles as they were carved, slopes included, so a thin panel works as a projection screen. Before, tiles only cast a shadow. Glass tiles are skipped, like glass blocks. Nothing changes without LittleTiles.
- **Server relay** for NDI, so NDI Bridge is no longer needed. The picture travels over the normal Minecraft connection: a player on another network, or with no NDI runtime, still sees a wall's source. The feeder is the dedicated server itself when it sits on the source's LAN, or a player who shares their sources (`relay.share` in the client config). Frames are JPEG at up to 960 px / 30 fps (`config/ndidisplays-relay.toml`), about 2.5 MB/s per viewer for moving video at full size. Every player acknowledges each frame, and a link that cannot keep up gets the same frame rate at a smaller, softer picture instead of falling behind. Relayed sources appear in the source picker. The options page has the relay mode and sharing switches.
- **RackWorks support, optional.** With [RackWorks](https://github.com/G0TH-mmy/Rackworks) 4.4 or newer, its BNC cables carry pictures from our cameras to the NDI router, switcher, projector and monitors. A **1U NDI Router** mounts in its racks with mains, SDI sockets, working front keys and a screen. Its laptop and tablet get an NDI Monitor app. Without RackWorks nothing else is missing.
- **Keys you can press.** The router, vision switcher, Active Cam desk and chain hoist work from the buttons on the block itself, and their small screens show what they are doing. The camera winch and the handheld camera have menus.
- **Drive the dolly and the jib by hand.** Take control in the camera's menu, or link the new **Camera Remote** (`camera_remote`) and use it from up to 128 blocks away. The movement keys drive the dolly back and forward, or swing and lift the jib. Jump stops the automatic movement where it is, and starts it again.
- **Handheld camera: V** looks through it while you keep walking. The wheel zooms. It can send up to 5120x1440.
- **Settings for slower machines**: model texture quality, single LEDs on or off, projector beam on or off.
- **Straighten** button in the projector menu.
- Cameras can send 2560x720 and 5120x1440, the shape of the ultrawide monitor.
- [LED Wall Bumper](/blocks/led-bumper) (`led_bumper`): the flying bar on top of an LED wall, or lying flat on LED ceiling tiles for a screen facing down. Shackle for a Concert Stage Craft chain hoist, or a truss adapter under a truss. The hoist lifts the bumper and the wall under it; its hook is drawn onto the shackle.
- [Pro Monitor](/blocks/pro-monitor#hanging-upside-down): click the underside of a block to hang it upside down by its foot. The picture stays upright, the hitbox follows, and it rides a lifted CSC truss.
- **Ultrawide Monitor** (`ndidisplays:ultrawide_monitor`). A curved 32:9 desk monitor, three blocks wide, showing one NDI source at its own resolution.
- **Projectors hang from trusses.** Click the underside of a block and the projector flies in a frame with a clamp in each corner. Under a Concert Stage Craft truss it rides the truss, and its NDI picture stays up while the truss moves.
- **New drone controls.** The left stick looks, the right stick moves and the triggers climb and descend. The D-pad no longer flies the drone, and a calibrated stick reads only its own axes, right to full push. Swap the sticks or pick RC modes 1 to 4 in the drone controller options. Cine, Normal and Sport flight modes, a hover brake, gimbal reset and return to home. The stick layout and climb button start at the new defaults; other saved bindings are kept.
- Every block and item model is remade as a detailed mesh with a baked high-resolution texture: cameras, jib, track dolly, cable cam, drone, shoulder rig, projector, winches, chain hoist, monitors, computer, web terminal, switcher, desks, remotes and LED cabinets. The sources are in `tools/models`. Camera rigs use lighter meshes at a distance.

### Changed

- **Cameras film under shader packs** (Oculus), with the pack's look: block cameras, drones and active cams. Before, they went black while a pack was on. All cameras together take up to 10 pictures a second, each as large as the game window, and each costs about as much as a frame of the game. If a pack cannot stand it, `-Dndidisplays.shaderCapture=false` in the Java arguments turns it off.
- **Less memory**: the big model textures are only loaded once something wearing them is seen, which saved about 240 MB of RAM in a test world without any. A projector's shadows take about half the graphics memory they did.
- **Projectors are lighter on the frame rate.** The lit surfaces stay on the graphics card instead of being laid out again every frame, and the beam does its smoke with a lookup.
- **The projector's beam** is drawn anew. It looks like a real projector in haze: shafts of light fan out from a white-hot lens, fade along the way and catch wisps of drifting smoke. The steps and stripes are gone, and white light stays white instead of turning green and pink.
- **Much less lag.**
  - Cameras draw only what they can see from where they stand, and skip what is hidden behind walls.
  - Cameras, drones, Active Cams, switchers and computers cost next to nothing while nothing shows their picture.
  - Several cameras take turns instead of all filming in the same frame, and sending their pictures no longer holds up the game.
  - The game never waits for a camera's picture. A camera skips a turn when the graphics card is behind, and cameras slow down together when filming is heavy for the graphics card, not only for the processor.
  - A fast handheld camera no longer keeps the other cameras from filming.
  - Camera, drone, hoist, work light and LED cabinet models stay on the graphics card instead of being sent again every frame.
  - Projector shadows are redrawn when something in the light moves, instead of every frame.
- Client and server must both run this version.
- LED panels, floors, ceilings and corners have a real 3D back: recessed frame, braces, power box, handles, sockets and cables.
- Work lights have a soft glow of their own, with or without Theatrical Extra Lights, in place of the wide streaky beam.
- Menus have a new look and a smooth, anti-aliased font.
- The computer's desktop is redrawn, with new Prompter, Calculator and Timer apps.
- A projector is placed level and square instead of at the angle you were looking.
- The projector beam shows the picture's colours and fades with distance.
- The ultrawide monitor is screen from edge to edge. **Picture** sets how other shapes fit: Fill, Stretch or Whole.
- The **NDI Router** is a small square box for a table or front-of-house desk. Placed routers keep their place and settings.
- The track dolly's camera is drawn where its picture is taken. It was drawn 60 cm too low.
- The PTZ camera's picture is taken at its lens, 8 cm lower than before.
- The jib operator sits on the seat, not in the air above it.
- `camera_dark.png` and `camera_base.png`, two 4096 px textures in the block atlas, are gone or tiny, which makes room for the new ones.

### Removed

- **The Equipment Rack and all its units.** Placed racks disappear when a world is opened with this version, together with the units in them, and units in inventories and chests are lost. Make a backup if you need them.

### Fixed

- **Shader packs under Oculus**: every camera picture upset the pack's clock, which could turn the whole world black for good.
- **Switching a shader pack on while cameras film** could make them draw into the wrong buffer.
- **The computer's NDI source showed a different desktop** than the player at the computer had in front of them. Every player's game ran its own copy, and the machine that sends NDI sent its own.
- The NDI button on a computer says so when this game is not the one that sends NDI.
- The project also builds in a git worktree next to a local Theatrical checkout.
- **Drone**: return to home started from a hover flew straight back without climbing to its safe height first. Under a ceiling it goes on home at the height it could reach, where it could get stuck pushing upwards.
- **Take control** in the Active Cam menu let the pilot go in mid-air, where the camera was when they took it. They are back at the desk.
- A second player could take an **Active Cam** from whoever was flying it. They are now told who has it. A pilot who drops out leaves it free.
- An **Active Cam** pilot whose connection dropped came back sitting in the air, on a second camera hanging from the same desk. They come back at the desk.
- **Active Cam menu**: Apply put back the height, speed and target from when the menu was opened, and forgot who the camera follows. It now changes only what you changed in it, and shows who is followed.
- **1U NDI Router**: its menu closed again the moment it opened.
- Small leftovers of a world stayed in memory after leaving it (Active Cam positions, LED walls under a shader pack), and a video stream that went from 4K to a small picture kept its 4K buffers.
- Settings changed in quick succession could be lost again when the config file was read back.
- **Projector**: with lens shift, the beam and the guide lines went the wrong way and part of the picture could be missing.
- **Active Cam desk**: a damaged or forged control message can no longer leave the camera pointing nowhere.
- **Projection screen**: the picture no longer shows on the back of the cloth.
- **Projector**: the light comes out of the lens glass instead of the middle of the block. Pictures already lined up shift a little and change size slightly, so they may need a trim.
- **Relayed video plays at full frame rate on a home connection.** It used to show one frame every second or so, seconds late, and held up the player's other game packets with it. Each frame was a fixed ~80 KB at 30 fps, about 20 Mbit/s per player, and the server only checked Netty's 64 KB send limit, so frames piled up in the system's buffers. Now every frame is acknowledged; a link sends the next one only while it has no queue, and the frame size follows what the slowest links can take (quality first, then width, never under 320 px). In a model of a 10 Mbit/s link with 40 ms ping: 14 fps 3.7 s late before, 29 fps 0.1 s late now; at 2 Mbit/s: 3 fps 13 s late before, 24 fps 0.3 s late now. Client and server must both have this version.
- A projector's beam in front of an LED wall could be missing, depending on where they stood.
- **NDI 6 on Windows is found.** With only NDI 6 installed, the mod said the NDI runtime was missing, because the library it uses looks for NDI 5 alone. It now also finds NDI 6, the usual install folders, and a runtime installed while the launcher was open. When NDI does not start, the log gives the real reason.
- Stage Tents curtains flickered on the player's screen while a camera filmed them, and a second camera did not see them at all.
- Zooming with OK Zoomer no longer zooms the cameras' pictures.
- Breaking an Active Cam desk, or losing its winches, while piloting left the player unable to walk.
- Text no longer overlaps or runs out of its box in the menus.
- A screen set to `MC Cam 1,-60,1` could pick up `MC Cam 1,-60,10`. The exact name now wins.
- A drone or camera with a broken angle or position in its save no longer freezes the game.
- Another mod's picture, or the player's own body, no longer appears over the game window or a camera feed. With mods that run cameras of their own (Concert Stage Craft) our render hook moved their drawing onto the player's screen halfway through. And when any mod left its framebuffer bound, the window was not cleared, so the previous image stayed on it.
- The game no longer crashes (`ArrayIndexOutOfBoundsException` in `RenderInfoMap`) when the render distance changes, or chunks load, while a camera is filming.
- Camera feeds are no longer white with Fabulous graphics.
- Camera feeds show blocks that stand alone in the air, such as a flown screen.
- Filming no longer switches the player's hand and block outline back on when another mod had hidden them.
- The game no longer crashes inside the NDI runtime while closing on Linux.
- An emoji in an NDI name no longer closes the game on Linux. NDI names are published without characters the runtime cannot carry.
- Computers and web terminals show their live picture on the monitor. It was drawn inside the case, where nobody could see it.
- The Pro Monitor's picture leans back with the panel instead of standing in front of it, and the monitor is exactly one block wide, so neighbours no longer overlap. It is about 20% smaller as a result. New monitors face the player who places them; monitors already placed do not turn.
- The server ignores Active Cam commands for chunks that are not loaded, and imported drone waypoints that are not real positions.
- Camera feeds no longer show only sky when a rig looks at terrain the operator's own view never reached. Captures build their visible chunk set from the lens over everything the client has built, still cull it with the camera frustum, and compile sections the player had never faced. On Embeddium/Sodium the renderer re-culls for the rig as well; `-Dndidisplays.embeddiumReuse=true` restores the old reuse of the player's list.
- [Pro Monitor](/blocks/pro-monitor) hitbox turns with the monitor when it faces east or west.

## [1.4.1-beta.1] - 2026-10-14

CurseForge beta.

### Added

- [LED floor](/blocks/led-floor): click the underside of a block and the tile hangs on the ceiling, picture facing down. Side clicks on a ceiling tile continue it. Ceiling tiles stitch together, not with the floor. Breaking one returns the floor item.

## [1.1.4] - 2026-10-12

Fifth CurseForge release. Stable.

### Added

- **Halogen Work Light** (`worklight`) and **Work Light Remote** (`worklight_remote`). A 2 kW flood in a tilting yoke: right-click switches it, sneak + right-click tilts 15° at a time. Block light 15, emissive tube and additive halo with no shader pack; a wide volumetric shaft with Extra Lights; a floor light with Shimmer. The remote's anvil name is its group.
- [On the same stage](/stage/) — Extra Lights companion (hang, hoist, volumetric beams), not a fixture dump.

### Changed

- [Projector](/blocks/projector) far throw ceiling is **1024** m (was 64). Default stays 24 m. The drape scan stays inside the beam cone.

### Fixed

- Projector beam haze is an additive shader of its own. `position_color` had drawn it as an opaque dark cone that flickered with block-entity order. The drape uses an additive or alpha program to match its blend mode.
- Kinetic winch parks: motion (target, speed, dimmer, colours) is one compact packet per player per tick, not a full block-entity sync per winch per frame.
- LED walls and floors: one panel scans and shares the result, and walls refresh on a stagger, so a large park no longer freezes the client every 2 s.
- A speaker flown on a chain hoist no longer leaves a second mesh where it took off. That copy was not a block. It is dropped once the cell is air.
- Extra Lights 1.4.12 volumetric beams draw again (18-argument beam data). Flown fixtures and the work light no longer fall back to a flat cone; the flood does not use the beige sheet.

## [1.1.3] - 2026-09-29

Fourth CurseForge release. Fixes white camera feeds with Theatrical Extra Lights volumetric beams.

### Added

- [Cameras](/blocks/cameras): **Take control** in the camera block's settings — view at the lens, mouse pans and tilts, scroll zooms, Esc exits. Pan / tilt / zoom sliders apply live.
- [Shoulder rig](/items/shoulder-camera) (`shoulder_camera`): sneak + right-click opens its settings — NDI source name, Live, resolution (540p / 720p / 1080p), frame rate (24 / 30 / 60), zoom. No pan / tilt: it follows your look. **V** toggles operator mode; scroll zooms while operating.
- [Curved screen](/blocks/curved-screen): **distance** slider (arc centre up to 512 m out) and **height offset** (up to 256 m either way) without moving the mount.
- `-Dndidisplays.debugFlownFixtures` JVM flag: diagnostic log for fixtures flown on [hoists](/blocks/chain-hoist) and [winches](/blocks/kinetic-winch).

### Changed

- [Curved screen](/blocks/curved-screen) radius and height to 256 m, [sphere screen](/blocks/sphere-screen) diameter to 512 m, on log sliders; denser mesh and wider view distance.
- Broadcast camera captures from the front of its blue lens.

### Fixed

- **White camera feeds with Extra Lights volumetric beams**: the shared raymarch beam pass is reset on both sides of a capture. Also removes the magenta viewfinder ghost on the player's screen.
- Flown fixtures ([payloads](/kinetics/payloads)): beams glide with the truss; pan, tilt, gobo, zoom and colour wheel stay live in flight; beam length from the drawn body; landing keeps the live look.
- [LED wall](/blocks/led-panel) settings (config, NDI card, crop) reach the whole merged screen across 90° corners and chamfers.
- Shoulder-rig capture and new [projector](/blocks/projector) shadow targets left the wrong framebuffer bound (no sky clear, smearing, world drawn over the pause menu).
- Capture setup failing on a client without Shimmer no longer leaves the game rendering into the camera's buffer.
- Camera operator view: head direction, eye height, mouse jitter.
- Shoulder rig **V** key now registers; rig zoom no longer overrides other cameras' zoom.

## [1.1.2-beta.1] - 2026-09-17

Third CurseForge beta.

### Added

- [Spherical LED Screen](/blocks/sphere-screen) (`sphere_screen`): video globe of configurable diameter, equirectangular wrap.
- [Curved screen](/blocks/curved-screen) **Mount: hidden** option.
- Creative tab icon.

- [Active Cam](/blocks/active-cam) (2D Spidercam): four [Camera Winches](/blocks/camera-winch), gondola, [controller](/blocks/active-cam-controller), FPV and drone-style waypoints.
- [LED inner corner](/blocks/led-panel#90-turns) (`led_inner_corner`) — concave wrap for room corners.
- Camera range slider (`cameraRange` / `cameraRangeUnlimited`) on the client options page.
- [For developers](/devs/) — [contributing](/devs/contributing), [interop & API](/devs/interop).

### Changed

- Chamfers and corner cabinets join the flats they physically touch (flat faces idealised at the cabinet's back edge); two flats touching at a convex 90° corner merge as a hard fold. Bending walls draw on the real screen planes with mitred joins and filled cabinet wedges; closed rings render once.

### Fixed

- Stale `led_corner_panel` loot table removed (parse error on every world load).

## [1.1.1-beta.1] - 2026-09-06

Second CurseForge beta. Includes upstream `main` through `150b536`.

### Added

- [OBS, Resolume, and the wall](/guide/ndi-software) — DistroAV output, in-game source patch clip, Resolume Arena NDI.
- Sculpted [shoulder camera](/items/shoulder-camera) (worn + item, live monitor in first person).
- Sculpted [blow-through](/blocks/blow-through-panel) cabinet + dedicated Shimmer bloom pass.
- Broadcast camera item mesh (inventory / tab).

### Changed

- First person shows the whole shoulder rig. Monitor copy is opaque.
- Blow-through is brighter against the bars; bloom uses the transparent MRT.
- Palette strips are 16 px (full atlas mip chain).
- Rack units are 12% wider and deeper, up to the slot pitch tall.
- Creative tab icon is the NDI configuration card.

### Fixed

- Chain hoist: fixtures keep their Theatrical patch after detach (no per-fixture Apply).
- Broadcast camera no longer invisible in the inventory.
- Shoulder first-person view no longer hides the worn rig.

## [1.1.0-beta.1] - 2026-09-04

First public CurseForge beta. Everything in this jar.

### Added

- [Chain Hoist](/blocks/chain-hoist) — flies an isolated island of real blocks. Each motor has its own chain (rake); group / remote moves keep the attitude. Theatrical fixtures stay patched in flight.
- [Hoist Remote](/items/hoist-remote) — e-stop, groups, UP / STOP / DOWN.
- `/hoist at` and `/hoist group` (permission 2).
- Server caps in [`ndidisplays-common.toml`](/reference/config#hoist).
- Tags `#ndidisplays:hoist_world` and `#ndidisplays:hoist_immovable`.
- LED corner cabinet in the creative tab ([LED Wall](/blocks/led-panel#90-turns)).
- This VitePress wiki (`docs/`) and a root [`CHANGELOG.md`](https://github.com/nanocodium/ndi-displays/blob/main/CHANGELOG.md).
- [LED Wall](/blocks/led-panel), [blow-through](/blocks/blow-through-panel), [floor](/blocks/led-floor) — merge into one processor canvas, including non-rectangular plans ([First wall](/guide/first-wall#shaped-walls)).
- [Round](/blocks/round-screen) and [curved](/blocks/curved-screen) mounts.
- [Video Projector](/blocks/projector) — drapes NDI onto world geometry (throw, keystone, shift, shadows).
- [Computer](/blocks/computer) — native OS, `MC Computer <name>`. Browser app needs [MCEF](/reference/integrations).
- [Vision Switcher](/blocks/vision-switcher) — eight inputs, PGM / PVW, CUT / AUTO, `MC Switcher <name>`.
- [Pro Monitor](/blocks/pro-monitor) — single-feed desk panel.
- Equipment Rack — six 1U slots, PDU power, rack router / web module.
- [NDI Router](/blocks/ndi-router), [Multiview](/blocks/multiview), [Winch Park Monitor](/blocks/winch-park-monitor), [Web Terminal](/blocks/web-terminal).
- [NDI Configuration Card](/items/ndi-config-card).
- [Cameras](/blocks/cameras) (`MC Cam|PTZ|Jib|Dolly`), [handheld](/items/handheld-camera), [shoulder](/items/shoulder-camera), [drone](/items/drone). Dolly column 0–3 m.
- [Kinetic LED Winch](/blocks/kinetic-winch) and [payloads](/kinetics/payloads).
- Articulated meshes; [broadcast mode](/guide/multiplayer); optional Shimmer / Theatrical.

### Changed

- Corner facing snaps only when both L wings already join.
- Path walls bake the same UV strips the world mesh uses (Iris / Oculus).
- Screens no longer emit vanilla block light. Optional Shimmer **screen lights** stay off unless `-Dndidisplays.screenLights=true` ([Config](/reference/config#screen-lights)).
- Dolly: Catmull-Rom rail, telescoping column, motion clock that survives lag.

### Fixed

- Corner collision is an L, not a full cube.
- Quarter-arc meets adjacent flats without a seam.
- Path-wall Shimmer bloom is one mesh, not a stack of chord quads.
- Video faces stop z-fighting cabinets at range.
- Projector beam starts at the lens; computer music dies with the machine; rack fronts follow the frame.

## [1.0.0] - 2026-09-03

Upstream `main` at `32d691b` before this beta. Notes for that tree now live under [1.1.0-beta.1].

[Unreleased]: https://github.com/nanocodium/ndi-displays/compare/1.4.1-beta.1...HEAD
[1.4.1-beta.1]: https://github.com/nanocodium/ndi-displays/compare/1.1.4...1.4.1-beta.1
[1.1.4]: https://github.com/nanocodium/ndi-displays/compare/1.1.3...1.1.4
[1.1.3]: https://github.com/nanocodium/ndi-displays/compare/1.1.2-beta.1...1.1.3
[1.1.2-beta.1]: https://github.com/nanocodium/ndi-displays/compare/1.1.1-beta.1...1.1.2-beta.1
[1.1.1-beta.1]: https://github.com/nanocodium/ndi-displays/compare/1.1.0-beta.1...HEAD
[1.1.0-beta.1]: https://github.com/nanocodium/ndi-displays/compare/32d691b...1.1.0-beta.1
[1.0.0]: https://github.com/nanocodium/ndi-displays/commit/32d691b
