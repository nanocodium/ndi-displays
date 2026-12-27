# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- **LED Wall Bumper at any height under a truss**, up to 17 blocks. Right-click it with an empty hand to lower the whole bar a block at a time on longer straps, sneak and right-click to raise it. On top of a finished wall the click reaches up to the truss instead. The straps are blocks, so a tower or hoist that lifts the truss takes the wall along. Bumpers already placed stay as they are. Server and players need the same version.
- **Shared computers.** In multiplayer everyone now sees the same desktop on a computer: on its monitor, on the seat screen and in its NDI source. Windows, pointer, text, drawings, timers and the drive go through the server and are saved with the world. Notes and pictures on a computer's drive are therefore visible to the other players near it. In the browser only the typed address is shared. The server and each player need this version for it; without it the others can still join, with a desktop of their own.
- **Performance modes** on the options page and in the config: Low, Medium, High and Ultra, with single settings for models, LED pixels, projector beams and projector shadows. High is how it looked before.
- **Projector speakers.** The sound of an NDI source comes out of the projector showing it and fades with distance. Each projector has a switch and a volume in its menu, and the options page turns it off for you alone. The server relay carries the sound too, at about 24 KB/s per listener, and only while the source has any. Server and players need the same version.
- **Auto Fit** in the projector menu. It fits the picture to the projection screen in front of the lens, or squares it up on a flat wall, and says how close it got.
- **Classroom Projector** (`classroom_projector`). A small white projector. Under a ceiling it hangs on a telescopic pole, 0.35 to 4 m long, set in its menu. On a table or floor it sits on a small stand.
- **Projectors turn on their mount.** Pan turns the yoke and tilt swings the projector in it, standing or hung, and the light follows the lens. Before, only the light moved. A cable in the SDI socket on its back moves with it.
- **Motorised Projection Screen** (`projection_screen`). A drop-down screen for the projector, hung under a ceiling or truss or fixed to a wall: motor case, white cloth with a black mask, tension cables and a weighted bar. Width (1 to 24 m), shape, speed and lower limit are set in its menu. The projector's picture stays on the cloth while it moves, and a lowered screen keeps the light off what is behind it. Redstone lowers and raises it.
- **Projection Screen Remote** (`screen_remote`). Pair up to 16 screens by right-clicking them, then send them up or down, or stop them on the way.
- **Projectors light [LittleTiles](https://modrinth.com/mod/littletiles).** The picture lands on the tiles as they were carved, slopes included, so a thin panel works as a projection screen. Before, tiles only cast a shadow. Glass tiles are skipped, like glass blocks. Nothing changes without LittleTiles.

### Changed

- **Cameras film under shader packs** (Oculus), with the pack's look: block cameras, drones and active cams. Before, they went black while a pack was on. All cameras together take up to 10 pictures a second, each as large as the game window, and each costs about as much as a frame of the game. If a pack cannot stand it, `-Dndidisplays.shaderCapture=false` in the Java arguments turns it off.
- The surfaces a projector lights stay on the graphics card between frames, so a large or finely carved wall costs next to no frame time.

### Changed

- **Less memory**: the big model textures are only loaded once something wearing them is seen, which saved about 240 MB of RAM in a test world without any. A projector's shadows take about half the graphics memory they did.
- **Projectors are lighter on the frame rate.** The lit surfaces stay on the graphics card instead of being laid out again every frame, and the beam does its smoke with a lookup.
- **The projector's beam** is drawn anew. It looks like a real projector in haze: shafts of light fan out from a white-hot lens, fade along the way and catch wisps of drifting smoke. The steps and stripes are gone, and white light stays white instead of turning green and pink.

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
- With Oculus installed, the glowing lenses of Concert Stage Craft fixtures no longer float in the sky while an NDI camera is filming. They were left over from the camera's picture and drawn again in the player's view.

## [2.0.0] - 2026-12-21

Major update: remade models, new menus, server relay and RackWorks support. Ship **`ndidisplays-1.20.1-2.0.0-all.jar`**. Client and server must both run this version.

### Added

- **Server relay** for NDI, so NDI Bridge is no longer needed. The picture travels over the normal Minecraft connection: a player on another network, or with no NDI runtime, still sees a wall's source. The feeder is the dedicated server itself when it sits on the source's LAN, or a player who shares their sources (`relay.share` in the client config). Frames are JPEG at up to 960 px / 30 fps (`config/ndidisplays-relay.toml`), about 2.5 MB/s per viewer for moving video at full size. Every player acknowledges each frame, and a link that cannot keep up gets the same frame rate at a smaller, softer picture instead of falling behind. Relayed sources appear in the source picker. The options page has the relay mode and sharing switches.
- **RackWorks support, optional.** With [RackWorks](https://github.com/G0TH-mmy/Rackworks) 4.4 or newer, its BNC cables carry pictures from our cameras to the NDI router, switcher, projector and monitors. A **1U NDI Router** mounts in its racks with mains, SDI sockets, working front keys and a screen. Its laptop and tablet get an NDI Monitor app. Without RackWorks nothing else is missing.
- **Keys you can press.** The router, vision switcher, Active Cam desk and chain hoist work from the buttons on the block itself, and their small screens show what they are doing. The camera winch and the handheld camera have menus.
- **Drive the dolly and the jib by hand.** Take control in the camera's menu, or link the new **Camera Remote** (`camera_remote`) and use it from up to 128 blocks away. The movement keys drive the dolly back and forward, or swing and lift the jib. Jump stops the automatic movement where it is, and starts it again.
- **Handheld camera: V** looks through it while you keep walking. The wheel zooms. It can send up to 5120x1440.
- **Settings for slower machines**: model texture quality, single LEDs on or off, projector beam on or off.
- **Straighten** button in the projector menu.
- Cameras can send 2560x720 and 5120x1440, the shape of the ultrawide monitor.
- **LED Wall Bumper** (`ndidisplays:led_bumper`). The steel flying bar of an LED screen, as a detailed mesh: rounded square tube, pickup plate with five holes and gussets, galvanised bow shackle, cam-lock levers and locating pins, splice plates between neighbours, bolted end plates, WLL rating label. Placed on an LED panel it takes the panel's plane; side by side, bumpers join into one bar. Placed on LED ceiling tiles, it lies flat and flies an LED ceiling with its pixels facing down. Concert Stage Craft 1.1.1+ hoists lift it with the whole wall hanging under it, and draw their hook down onto the shackle. A hook one cell behind the screen line also takes it. Right under a truss, the shackle becomes a truss adapter with a half-coupler and the wall rides the truss. The block is in the `concertstage:hoist_load` tag.
- **Pro Monitor hung upside down.** Click the underside of a block (a truss chord, a ceiling) and the monitor hangs from its foot, turned 180°. The picture is turned back so it reads upright, and the hitbox follows. Under a Concert Stage Craft truss it travels with the truss.
- **Ultrawide Monitor** (`ndidisplays:ultrawide_monitor`). A curved 32:9 desk monitor, three blocks wide, showing one NDI source at its own resolution.
- **Floor Wedge Monitor** (`ndidisplays:wedge_monitor`). A confidence monitor in a wedge that lies on the stage and looks up at the performer. Same settings as the Pro Monitor.
- **HDMI ports** on the backs of the screens, projector, routers, vision switcher and computer. They are part of the model; nothing plugs into them.
- **Projectors hang from trusses.** Click the underside of a block and the projector flies in a frame with a clamp in each corner. Under a Concert Stage Craft truss it rides the truss, and its NDI picture stays up while the truss moves.
- **New drone controls.** The left stick looks, the right stick moves and the triggers climb and descend. The D-pad no longer flies the drone, and a calibrated stick reads only its own axes, right to full push. Swap the sticks or pick RC modes 1 to 4 in the drone controller options. Cine, Normal and Sport flight modes, a hover brake, gimbal reset and return to home. The stick layout and climb button start at the new defaults; other saved bindings are kept.
- Every block and item model is remade as a detailed mesh with a baked high-resolution texture: cameras, jib, track dolly, cable cam, drone, shoulder rig, projector, winches, chain hoist, monitors, computer, web terminal, switcher, desks, remotes and LED cabinets. The sources are in `tools/models`. Camera rigs use lighter meshes at a distance.

### Changed

- **Computer drives belong to the machine** (world or server, dimension and position), not its name, so same-named computers no longer overwrite each other. Old name-keyed drives are copied on first start. A computer moved elsewhere starts with a fresh drive.
- The computer's Images app and wallpaper accept plain Windows, UNC, Unix and `~/` paths (quotes from "Copy as path" are stripped) and bare `www.` addresses.
- NDI Configuration Card: the selection may be at most 512 blocks tall, and the player must be within 128 blocks of it to apply.
- **Much less lag.**
  - Cameras draw only what they can see from where they stand, and skip what is hidden behind walls.
  - Cameras, drones, Active Cams, switchers and computers cost next to nothing while nothing shows their picture.
  - Several cameras take turns instead of all filming in the same frame, and sending their pictures no longer holds up the game.
  - The game never waits for a camera's picture. A camera skips a turn when the graphics card is behind, and cameras slow down together when filming is heavy for the graphics card, not only for the processor.
  - A fast handheld camera no longer keeps the other cameras from filming.
  - Camera, drone, hoist, work light and LED cabinet models stay on the graphics card instead of being sent again every frame.
  - Projector shadows are redrawn when something in the light moves, instead of every frame.
  - 4K video no longer makes the game stutter: the picture goes to the graphics card in the background.
  - A router without a source no longer freezes the game for half a second at a time.
  - A DMX fade on an LED wall sends one small packet instead of one for every panel.
  - LED walls showing a still picture under a shader pack are not drawn again every frame.
- **Lighter multiplayer.**
  - The server relay sends a still picture twice a second instead of 30 times, packs each frame once however many players watch, and players unpack several sources at the same time.
  - Moving chain hoists send less than a third as much, and a parked truss costs the server less.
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

- Naming a computer `MC Computer ` (trailing space) crashed the game when its Start menu opened.
- Very large irregular LED walls and floors re-scanned up to 65,536 blocks per panel every couple of seconds on the render thread. Shape scans now stop at the tile limit.
- Typing `NaN` or `Infinity` into the chain hoist settings slipped past every clamp and could break the hoist or the save. Rejected on both client and server.
- One damaged rig entry wiped the whole hoist rig registry. NaN chain lengths and out-of-order or NaN Active Cam keyframes are repaired on load.
- The screen crop packet skipped the permission check, so spectators, adventure players or players inside claims could recrop any wall within 64 blocks.
- Two players could take the same jib seat. Boarding now also requires being within 8 blocks and in the same dimension; queued boardings are cleared on logout and server stop.
- Dedicated-server relay receivers stayed connected to every source ever relayed; a stopped worker and its replacement could publish the same source with colliding frame ids.
- A player sharing a source could be chosen as its own relay feeder and be sent its own frames back. Shared sources are now always drawn locally.
- A source both shown on a wall and shared to the relay was received twice off the LAN.
- The relay client could recreate an NDI receiver after logout.
- After a dimension change, computers and vision switchers in the old dimension kept rendering, broadcasting and pinning the old level in memory.
- Typing `r` or Shift in chat released the Active Cam; Active Cam control state survived disconnect; a replaced Active Cam controller could go dark.
- The drone lost the player's camera view on disconnect, and return to home got stuck climbing into a ceiling.
- Switching or unplugging a gamepad caused phantom look or climb input.
- Breaking a hoist motor force-loaded the next motor's chunk; that motor now takes over the rig when its chunk loads, and followers no longer load it either.
- Work lights placed from pick-block stacks or pasted structures were missing from their group.
- Settings screens stayed open after their block was broken, and Apply could overwrite a new block placed at the same spot.
- Additive projectors left the blend function at ONE/ONE for later renderers.
- A Theatrical fixture that throws no longer escapes the compat guard.
- Computer pictures refuse PNGs larger than 8192 px before decoding.
- Loading a picture from a Windows path in the computer failed with "unknown protocol: c".
- **Relayed video plays at full frame rate on a home connection.** It used to show one frame every second or so, seconds late, and held up the player's other game packets with it. Each frame was a fixed ~80 KB at 30 fps, about 20 Mbit/s per player, and the server only checked Netty's 64 KB send limit, so frames piled up in the system's buffers. Now every frame is acknowledged; a link sends the next one only while it has no queue, and the frame size follows what the slowest links can take (quality first, then width, never under 320 px). In a model of a 10 Mbit/s link with 40 ms ping: 14 fps 3.7 s late before, 29 fps 0.1 s late now; at 2 Mbit/s: 3 fps 13 s late before, 24 fps 0.3 s late now. Client and server must both have this version.
- A projector's beam in front of an LED wall could be missing, depending on where they stood.
- **NDI 6 on Windows is found.** With only NDI 6 installed, the mod said the NDI runtime was missing, because the library it uses looks for NDI 5 alone. It now also finds NDI 6, the usual install folders, and a runtime installed while the launcher was open. When NDI does not start, the log gives the real reason.
- Stage Tents curtains flickered on the player's screen while a camera filmed them, and a second camera did not see them at all.
- Zooming with OK Zoomer no longer zooms the cameras' pictures.
- Breaking an Active Cam desk, or losing its winches, while piloting left the player unable to walk.
- Text no longer overlaps or runs out of its box in the menus.
- A screen set to `MC Cam 1,-60,1` could pick up `MC Cam 1,-60,10`. The exact name now wins.
- A damaged packet could give a projector an invalid angle.
- A drone or camera whose save held a broken angle or position froze the whole game as soon as it filmed. Broken values are now replaced, and a camera outside the world is skipped.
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
- Camera feeds no longer show only sky when the rig looks at terrain the operator's own view never reached. Captures used to render the player's occlusion-reached chunk set; they now build a set from the lens over everything the client has built, and still cull it with the camera frustum. Sections the player had never faced are also compiled for the feed. On Embeddium/Sodium the renderer now re-culls for the rig as well; `-Dndidisplays.embeddiumReuse=true` restores the old reuse of the player's section list at the cost of the same bug.
- The Pro Monitor hitbox turns with the monitor when it faces east or west.

## [1.4.1-beta.1] - 2026-10-14

CurseForge beta. Ship **`ndidisplays-1.20.1-1.4.1-beta.1-all.jar`**.

### Added

- LED floor tiles hang from the ceiling. Click the underside of a block with the floor item and the slab sticks to the top of the cell, picture facing down into the room. Click the side of a tile already on the ceiling to continue it. Ceiling tiles stitch into one screen with each other, not with the floor. Breaking one gives the floor item back.

## [1.1.4] - 2026-10-12

Fifth CurseForge release. Stable. Ship **`ndidisplays-1.20.1-1.1.4-all.jar`**.

### Added

- **Halogen Work Light** (`ndidisplays:worklight`) and **Work Light Remote** (`ndidisplays:worklight_remote`). A 2 kW flood in a tilting yoke. Right-click switches it; sneak + right-click tilts 15° at a time, down to 90°, then back to level. On: block light 15, an emissive tube and an additive halo, with no shader pack. With Theatrical Extra Lights, a wide warm volumetric shaft. With Shimmer, a coloured point light on the floor in front of the lamp. The remote's anvil name is its group: tap lamps to patch them, right-click the air to toggle; unnamed, it switches the room.
- Wiki **On the same stage** (`docs/stage/`): Extra Lights as a companion (winch hang, hoist flight, volumetric beam contract), not a fixture catalog.

### Changed

- Projector far throw ceiling is **1024** m (was 64). Default stays 24 m. The drape scan stays inside the beam cone, so a long throw no longer walks a cube and freezes the client.

### Fixed

- Projector beam haze is its own additive shader instead of `position_color`, whose alpha blend drew it as an opaque dark cone that flickered with block-entity order. The drape picks an additive or alpha-blend program to match its blend mode.
- Large kinetic-winch parks no longer stutter under DMX. Target, speed, dimmer and colours go out in one compact packet per player per tick, instead of a full block-entity sync per winch per frame. The chunk save mark is set once per tick.
- LED walls and floors no longer freeze the client. One panel scans and hands the result to the whole wall, and the refresh is staggered per wall, instead of every panel re-running the flood fill together every 2 s.
- A speaker flown on a chain hoist left a second mesh where it took off. That copy was not a block, so it could not be mined. Once the cell is air the leftover mesh is dropped; the cabinet on the chain is the one that moves.
- Extra Lights 1.4.12 volumetric beams draw again. The beam data constructor takes 18 arguments (next gobo, wheel transition); the old 16-argument call never resolved, so flown fixtures and the work light fell back to a flat cone. The flood is a wide volumetric shaft and does not fall back to a beige sheet.

## [1.1.3] - 2026-09-29

Fourth CurseForge release. Ship **`ndidisplays-1.20.1-1.1.3-all.jar`**. Fixes the white camera feeds seen with Theatrical Extra Lights 1.4.x volumetric beams.

### Added

- **Camera operator view**: a **Take control** button in the camera block's settings puts your view at the lens. The mouse pans and tilts, the scroll wheel zooms, Esc hands the camera back. The pan, tilt and zoom sliders now move the shot live, without pressing Apply.
- **Shoulder rig settings** (`ndidisplays:shoulder_camera`): sneak + right-click with the rig worn or held opens the block cameras' settings screen — NDI source name, Live switch, resolution (540p / 720p / 1080p), frame rate (24 / 30 / 60 fps) and zoom. No pan or tilt: the rig follows where you look. Settings live on the item, so they travel with it. **V** toggles operator mode (viewfinder overlay; keybind under *NDI Stage Displays*), and the scroll wheel zooms the lens while operating.
- Curved screen: a **distance** slider puts the arc's centre up to 512 m in front of the mount, and a **height offset** raises or lowers the arc up to 256 m without moving the mount.
- `-Dndidisplays.debugFlownFixtures` logs how fixtures flown on hoists and winches are tracked and drawn; a ghost renderer that throws is reported once instead of silently dropping the fixture.

### Changed

- Curved screen radius and height reach 256 m and the sphere screen diameter 512 m, on logarithmic sliders so the small end stays precise. Both get a denser mesh and a wider view distance, so a stadium-sized screen stays drawn from across the map.
- The broadcast camera's feed is captured from the front of its articulated blue lens, so the shot matches where the model points.

### Fixed

- **Camera feeds no longer blow out to white when Theatrical Extra Lights' volumetric beams are on.** Extra Lights draws its raymarched beams through one renderer shared by every fixture in view. A camera capture left that renderer's beam counter and scene-depth copy mid-flight, so beams piled up and were drawn against the other view's depth: a saturated white wash on the feed, a magenta ghost of the viewfinder image on the player's screen. Captures now reset the pass on both sides.
- Fixtures flown on chain hoists and kinetic winches (Theatrical and Extra Lights): beams glide with the truss instead of jumping at block boundaries; pan, tilt, gobo, zoom and colour wheel stay live in flight, because the proxy now syncs its full NBT; beam length is measured from the drawn body each tick rather than Theatrical's whole-block cell; landing keeps the fixture's live look.
- LED wall settings (processor config, NDI card, crop window) apply to the whole merged screen across 90° corners and chamfers instead of stopping at the bend.
- After a shoulder-rig capture, or when a projector first created its shadow target, the game kept rendering into the wrong framebuffer: no sky clear, old frames smearing into streaks, world pixels painted over the pause menu. Both now hand the screen back.
- A compat hook failing during capture setup (for example on a client without Shimmer) could leave the game rendering into the camera's buffer, at the camera's size, for good. Setup now runs inside the capture's own cleanup, and Shimmer is only touched when it is installed.
- Operator view on the camera block: head direction, eye height and mouse jitter.
- Shoulder rig: the **V** key was never registered (Forge did not dispatch the mode's own event subscribers), and with operator mode on the rig's zoom overrode other cameras' zoom in their feeds.

## [1.1.2-beta.1] - 2026-09-17

Third CurseForge beta. Ship **`ndidisplays-1.20.1-1.1.2-beta.1-all.jar`**.

### Added

- **Spherical LED screen** (`ndidisplays:sphere_screen`) — one mount drawing a video globe of configurable diameter (0.5–512 m). The source wraps round it as an equirectangular map (frame centre on the facing side, seam at the back); native size is the unrolled 2:1 surface at the chosen pitch. Same processor GUI as the round screen, plus crop, NDI card and Theatrical 2ch DMX.
- Curved screen: **Mount: hidden** option makes the centre hub invisible (small hitbox stays so it can be reopened), leaving only the video arc.
- **LED inner corner** (`ndidisplays:led_inner_corner`) — concave quarter-cylinder for in-corners. Same block as the outer cabinet (`convex=false`). Swap recipes; sneak + empty hand flips a placed one.
- Apple Silicon Macs get live NDI: the bundled Devolay binding now includes a macOS arm64 native, built by the `Build Devolay macOS arm64` workflow and repacked into `thirdparty/devolay-2.1.0.1.jar`.
- Camera range is configurable: `cameraRange` (blocks) and `cameraRangeUnlimited` in the client config, with a slider and switch on the mod's options page. Cameras past the range stop sending until the player returns.
- **Active Cam** (2D Spidercam): four Camera Winches, gondola, controller, FPV and drone-style waypoints.
- Wiki **For developers** (`docs/devs/`): contributing, Keep a Changelog rules, interop contract for Theatrical / Extra Lights / SEF. Root `CONTRIBUTING.md` points at it.

### Fixed

- Stale `led_corner_panel` loot table (and its orphaned blockstate / models) removed: it named an item that no longer exists and logged a loot-table parse error on every world load. The corner cabinet's real loot table (`led_corner`) already drops the outer or inner corner item.
- Two flat runs meeting at a convex 90° corner merge into one screen (hard fold) when their cabinets touch at the shared back corner; previously cardinal-to-cardinal turns were refused and such an L was always two walls. Back-to-back (180°) flats still never merge.
- Chamfers and corner cabinets join the flats they physically touch. The wall scanner idealised a flat cabinet's face at the *front* edge of its block, 0.875 m in front of the real 2/16 slab at the back, so a bend only chained when the next cabinet was placed a block away from the one it continued, and a closed ring drew once per cabinet (every panel took itself for the anchor) and z-fought. The face is now the cabinet's own back edge, and a closed ring is canonicalised so all its panels agree on one anchor. Corner cabinets' quarter-arcs start where the neighbouring flat's cabinet ends, one cell over from before.
- Bending walls draw each column on its cabinet's screen plane — flats and chamfers a slab in front of their back edge / diagonal (the chamfer slab now runs forward from the diagonal instead of straddling it), arcs on the quarter-round — with the joins mitred and the cabinet wedge behind each mitre filled in, so the picture is continuous around a bend instead of floating 0.875 m ahead of the flats and hiding inside the chamfers.

## [1.1.1-beta.1] - 2026-09-06

Second CurseForge beta. Ship **`ndidisplays-1.20.1-1.1.1-beta.1-all.jar`**. Includes [nanocodium/ndi-displays](https://github.com/nanocodium/ndi-displays) `main` through `150b536` (their post-1.1.0-beta.1 work was not in their changelog).

### Added

- Wiki guide [OBS, Resolume, and the wall](docs/guide/ndi-software.md): DistroAV output, in-game source patch clip, Resolume Arena NDI.
- Sculpted **shoulder rig** mesh (worn + item): pad on the shoulder, screen at the eye, live NDI on the monitor in third and first person.
- Sculpted **blow-through cabinet** mesh: rail profiles, strip bars behind the video face, rear brace. Dedicated Shimmer MRT bloom shader for the transparent wall.
- Dedicated **broadcast camera** item mesh so the inventory slot is no longer empty.

### Changed

- First person shows the whole shoulder rig, not only the finder. The monitor copy is opaque (sky horizon had alpha 0).
- Blow-through picture is brighter and taller against the cabinet bars; coverage ~60%; bloom goes through the transparent MRT, not a solid-wall pass.
- Palette atlas strips are 16 px tall so the block atlas keeps its full mip chain.
- Rack units are 12% wider and deeper and grow to the slot pitch, filling the frame instead of floating in it.
- Creative tab icon is the NDI configuration card (the LED panel read as empty on the dark tab).

### Fixed

- Chain hoist: Theatrical fixtures (and screens / winches on the same load) stay patched after detach. Place was loading NBT after `setLevel`, so the DMX consumer never re-joined the network.
- Broadcast camera item inherited a particles-only block model and vanished in the inventory / JEI.
- Shoulder first-person finder no longer hides the rest of the worn rig.

## [1.1.0-beta.1] - 2026-09-04

First public CurseForge beta. Ship **`ndidisplays-1.20.1-1.1.0-beta.1-all.jar`**.

### Added

- **Chain hoist** (`ndidisplays:chain_hoist`) — a stage motor that flies an isolated island of real blocks (truss, scenery, Theatrical fixtures, LED cabinets, SEF). Each motor runs its own chain, so raising one corner rakes the hang. A group command or remote keeps the attitude. Theatrical fixtures stay patched and keep their beams in flight.
- **Hoist remote** (`ndidisplays:hoist_remote`) — yellow belly-box: latched e-stop, group selector, UP / STOP / DOWN, pick-up / set down. Reach 192 blocks, same build and claim rules as the pendant.
- **`/hoist at`** and **`/hoist group`** (permission 2) for cue-style operation from the console or a function file.
- Server caps in `config/ndidisplays-common.toml` under `[hoist]` (`maxBlocks`, bounding box, `maxChainLength`, `maxTiltDegrees`, `maxMotorsPerRig`). Hitting a cap is a fault, never a partial lift.
- Block tags `#ndidisplays:hoist_world` and `#ndidisplays:hoist_immovable` so terrain and immovable furniture are never cargo.
- LED corner cabinet (`ndidisplays:led_corner`) registered in the creative tab, with a shapeless recipe from a flat panel.
- VitePress wiki under `docs/` (block catalog, recipes, config, troubleshooting) plus this file at the repo root.
- **LED wall / blow-through / floor** cabinets that merge into one processor canvas (pitch, gamma, bezels, subpixels, crop window). Merge span 256. Same-kind neighbours stitch even when the plan is not a clean rectangle (crosses, L-runs, stairs). Shaped flood-fill caps at 8192 tiles.
- **Round** and **curved** LED mounts (radius, opening angle, 360° column, concave / convex).
- **Video projector** (`ndidisplays:projector`) — not a cabinet: a lens that drapes NDI onto world geometry (FOV, throw 2–64 m, keystone, lens shift, feather, additive overlap, frustum wireframe, 2048-map shadows). Fresh units come up on the alignment grid.
- **Computer** (`ndidisplays:computer`) — placeable desk OS drawn natively (Notes, Files, Paint, Images, Music, NDI Monitor, Terminal, Settings). Publishes `MC Computer <name>` at 480p / 720p / 1080p. Owner lock is server-side. Optional **Browser** app needs MCEF.
- **Vision switcher** (`ndidisplays:vision_switcher`) — eight inputs, program / preview, CUT and AUTO (mix / dip / wipe, 0.5 / 1 / 2 s). Output `MC Switcher <name>` is composited on the broadcast GPU. Server owns the buses.
- **Pro monitor** (`ndidisplays:pro_monitor`) — single-feed desk panel (source + brightness). Sibling of the multiview.
- **Equipment rack** (`ndidisplays:equipment_rack`) — six 1U slots. Units are items (web, PDU, switch, patch, recorder, sync, blank, rack router). The rack runs only while a PDU is seated and on. Default router name `MC Rack Router <pos> U<n>`.
- **NDI router** and **rack router** — stable output name, NDI route (no decode).
- **Multiview** (2×2 / 3×3) and **Winch Park Monitor**.
- **Web Terminal** — full-page browser as `MC Web <label>` (MCEF on the broadcast client).
- **NDI Configuration Card** — pick a source, apply to screens / projector / pro monitor, bound a winch park, stitch / linked / twin.
- **Broadcast, PTZ, jib, track dolly**, handheld, shoulder, and **NDI drone** (FPV, waypoints, optional Xaero). Default names: `MC Cam|PTZ|Jib|Dolly <pos>`, `MC Handheld <player>`, `MC Shoulder <player>`, `MC Drone <id>`. Dolly column 0–3 m.
- **Kinetic LED winch** — trapezoidal fly, LED tile / slat / sphere / mirror / Theatrical fixture, park stitch, optional DMX.
- Articulated OBJ meshes (cameras, drone, winch, projector beam, desk PC, router, terminal, switcher 16:9 panels, rack units) with palette atlases.
- Client `broadcast.mode` (`AUTO` / `ALWAYS` / `NEVER`) so one machine publishes on a dedicated server.
- Optional Shimmer bloom; optional Theatrical DMX on winches and screens.

### Changed

- LED corner placement only snaps facing when both wings of the L already join (score ≥ 2), so a single neighbour no longer rotates the wrap onto the wrong cell.
- Path walls (including 90° corners) bake the same UV strips the world mesh uses, so Iris / Oculus no longer flatten the turn into an AABB.
- LED walls no longer emit vanilla block light. The shader stays emissive (ignores world lighting).
- Content-coloured **screen lights** (Shimmer wash on the floor in front of a wall) exist but stay **off** unless `-Dndidisplays.screenLights=true`.
- Dolly rides a Catmull-Rom rail (leans into bends). Open runs ping-pong; closed rings loop. Motion clock survives server lag; the column telescopes with the model.
- Capture path is Fabulous-safe and budgeted (round-robin live rigs).

### Fixed

- Corner collision is an L-shaped voxel, not a full cube.
- Quarter-arc tessellation pins first and last vertices to the scanner endpoints, so the curve meets adjacent flats without a seam.
- Shimmer bloom for path walls is one mesh submit instead of dozens of chord quads (that read as a second screen and froze the client).
- Wall scanner no longer treats a cell as a neighbour of itself when scoring endpoints.
- Video faces depth-biased so they stop z-fighting their cabinets at range.
- Projector beam starts at the chassis lens and opens at the frustum angles; image samples at full resolution.
- Computer browser surface follows its window; music stops when the machine sleeps. Double-click maximises.
- Rack unit fronts follow the frame facing (geometry-checked, not guessed).
- Shaped / bending walls light and UV from each column's own face instead of a single billboard.

## [1.0.0] - 2026-09-03

Upstream [nanocodium/ndi-displays](https://github.com/nanocodium/ndi-displays) `main` at `32d691b` before this beta. Notes for that tree now live under [1.1.0-beta.1].

[Unreleased]: https://github.com/nanocodium/ndi-displays/compare/2.0.0...HEAD
[2.0.0]: https://github.com/nanocodium/ndi-displays/compare/1.4.1-beta.1...2.0.0
[1.4.1-beta.1]: https://github.com/nanocodium/ndi-displays/compare/1.1.4...1.4.1-beta.1
[1.1.4]: https://github.com/nanocodium/ndi-displays/compare/1.1.3...1.1.4
[1.1.3]: https://github.com/nanocodium/ndi-displays/compare/1.1.2-beta.1...1.1.3
[1.1.2-beta.1]: https://github.com/nanocodium/ndi-displays/compare/1.1.1-beta.1...1.1.2-beta.1
[1.1.1-beta.1]: https://github.com/nanocodium/ndi-displays/compare/1.1.0-beta.1...HEAD
[1.1.0-beta.1]: https://github.com/nanocodium/ndi-displays/compare/32d691b...1.1.0-beta.1
[1.0.0]: https://github.com/nanocodium/ndi-displays/commit/32d691b
