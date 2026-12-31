# Client config

File: `config/ndidisplays-client.toml` (client only).

Values below are the **defaults** from `ClientConfig.java`.

## `[broadcast]`

| Key | Default | Meaning |
|-----|---------|---------|
| `mode` | `AUTO` | `AUTO` — broadcast in singleplayer / LAN host only. `ALWAYS` — operator machine on a dedicated server. `NEVER` — receive only. |
| `handheld` | `true` | Publish `MC Handheld <player>` while the item is held. Several players can each carry one. |
| `handheldResolution` | `1` | Handheld output: `0` 540p, `1` 720p, `2` 1080p, `3` 2560x720, `4` 5120x1440. |
| `handheldFps` | `30` | Handheld frame rate, 1–60. |
| `handheldLens` | `60.0` | Handheld lens angle in degrees, 5–100. |
| `cameraRange` | `96` | Blocks from the player beyond which a camera stops sending. Its NDI source goes idle and resumes when you come back. Cameras only see what your render distance has loaded. |
| `cameraRangeUnlimited` | `false` | Ignore `cameraRange`; every active camera in the loaded world keeps sending. |

The range settings are also on the mod's options page: Mods, NDI Stage Displays, Config.

See [Multiplayer](/guide/multiplayer).

## `[graphics]`

For slower and stronger machines. All of it is also on the options page.

| Key | Default | Meaning |
|-----|---------|---------|
| `performance` | `CUSTOM` | `LOW`, `MEDIUM`, `HIGH` or `ULTRA` sets everything below at once, and the keys below are ignored. `CUSTOM` uses them. |
| `modelQuality` | `HIGH` | Texture detail of the mod's models. `MEDIUM` needs a quarter of the video memory, `LOW` a sixteenth. `ULTRA` keeps distant models in full detail for longer. |
| `ledPixels` | `true` | Draw every single LED of walls, floors and tiles. Off shows the plain picture, which is much lighter. |
| `projectorBeam` | `true` | Show a projector's light in the air. |
| `projectorBeamDetail` | `HIGH` | How finely that light is worked out, `LOW` to `ULTRA`. Counts most when standing in several beams. |
| `projectorShadows` | `HIGH` | Sharpness of the shadows in a projector's light and how often they are redone, `LOW` to `ULTRA`. |

What the modes set:

| | `LOW` | `MEDIUM` | `HIGH` | `ULTRA` |
|---|---|---|---|---|
| `modelQuality` | `LOW` | `MEDIUM` | `HIGH` | `ULTRA` |
| `ledPixels` | off | on | on | on |
| `projectorBeam` | off | on | on | on |
| `projectorBeamDetail` | – | `MEDIUM` | `HIGH` | `ULTRA` |
| `projectorShadows` | `LOW` | `MEDIUM` | `HIGH` | `ULTRA` |

Out of the box the keys add up to `HIGH`. The modes do not touch what cameras send: their size and frame rate are set on each camera.

## `[sound]`

| Key | Default | Meaning |
|-----|---------|---------|
| `projectorSound` | `true` | Hear the sound of NDI sources out of [projectors](/blocks/projector#sound). Also on the options page. |

## `[relay]`

| Key | Default | Meaning |
|-----|---------|---------|
| `mode` | `AUTO` | `AUTO`: draw a source from the server relay only when this machine cannot see it, or gets less than half its frames. `ALWAYS`: prefer the relay. `OFF`: local NDI only. |
| `share` | `AUTO` | Upload this machine's NDI sources for players who cannot receive them. `AUTO`: only when hosting a LAN world. `ALWAYS`: the venue / operator machine. `NEVER`: never. |

Both are also on the mod's options page. See [Server relay](/guide/multiplayer#server-relay).

## `[drone_pad]`

Values are `button:N`, `axis:N`, `unbound`, or stick tokens `left` / `right`. Sticks can also be raw axis pairs from the calibration wizard.

| Key | Default |
|-----|---------|
| `climbTrigger` | `axis:5` |
| `descend` | `axis:4` |
| `exit` | `button:1+button:6` |
| `waypoint` | `button:3` |
| `menu` | `button:7` |
| `pathPlay` | `unbound` |
| `pathStop` | `unbound` |
| `modeNext` | `button:5` |
| `modePrev` | `button:4` |
| `gimbalReset` | `button:10` |
| `brake` | `button:9` |
| `stickModeV2` | `FPS` (also `FPS_SWAPPED`, `MODE_1` to `MODE_4`) |
| `moveStick` (left stick axes) | `left` |
| `lookStick` (right stick axes) | `right` |
| `joystickGuid` | `""` (empty) |
| `invertLookY` | `false` |

Calibrate in the drone pad options / stick wizard. [Drone](/items/drone).

## `[active_cam_pad]`

Separate from `drone_pad` so both can stay bound. [Active Cam](/blocks/active-cam).

| Key | Default |
|-----|---------|
| `record` | `button:0` |
| `estop` | `button:1` |
| `menu` | `button:7` |
| `pathPlay` | `unbound` |
| `pathStop` | `unbound` |
| `moveStick` | `left` |
| `lookStick` | `right` |
| `zoomIn` | `axis:5` |
| `zoomOut` | `axis:4` |
| `joystickGuid` | `""` (empty) |
| `invertLookY` | `false` |

## Screen lights

Not a toml key. Content-coloured wash in front of LED walls (Shimmer) is a JVM flag, **off** by default — it reads as ugly ambient light on nearby architecture more often than as a video wall lighting a stage. Bloom on the cabinet itself is unaffected.

```
-Dndidisplays.screenLights=true
```

Add that to the client JVM arguments (launcher / `user_jvm_args.txt`). [LED Wall](/blocks/led-panel).

## JVM flags (client)

Dev / operator overrides. Gradle `runClient` also accepts `-PdebugCapture` and `-PperfLog`.

| Property | Default | Meaning |
|----------|---------|---------|
| `ndidisplays.screenLights` | `false` | Shimmer colour wash from LED walls |
| `ndidisplays.projectorShadowBias` | `0.06` | Projector shadow-map depth bias, metres |
| `ndidisplays.captureLoad` | `0.5` | Max fraction of wall-clock time spent capturing rigs |
| `ndidisplays.targetGameFps` | `50` | FPS the adaptive capture budget tries to protect |
| `ndidisplays.maxCapturesPerFrame` | `4` | Ceiling for adaptive captures per game frame |
| `ndidisplays.capturesPerFrame` | unset | Hard override; disables adaptive budgeting |
| `ndidisplays.noCapture` | `false` | Disable every rig capture (screens still receive) |
| `ndidisplays.debugCapture` | `false` | Log each rig's capture geometry once |
| `ndidisplays.perfLog` | `false` | Log capture cost and delivered feed rates |
| `ndidisplays.embeddiumReuse` | `false` | Let captures reuse the player's Sodium section list (faster, but rigs can see only what the player's view reached) |
| `ndidisplays.volumetricBeam` | `true` | Extra Lights volumetric beams on flown fixtures. Handshake: [Extra Lights](/stage/extra-lights). |

# Server / common config

File: `config/ndidisplays-common.toml` (common — the server is authoritative).

## `[hoist]`

Chain hoist size and speed caps. Hitting a cap is a fault, never a partial lift. Defaults from `HoistConfig.java`.

| Key | Default | Meaning |
|-----|---------|---------|
| `maxBlocks` | `256` | Maximum blocks in one flown structure (1–4096). |
| `maxSizeX` | `32` | Bounding box on X, blocks (1–128). |
| `maxSizeY` | `48` | Bounding box on Y, blocks (1–128). |
| `maxSizeZ` | `32` | Bounding box on Z, blocks (1–128). |
| `maxChainLength` | `32.0` | Longest chain one motor can pay out, metres. |
| `defaultSpeed` | `0.12` | Working speed of a newly placed hoist, m/s. |
| `maxSpeed` | `1.0` | Fastest speed the pendant will accept, m/s. |
| `maxTiltDegrees` | `35.0` | Steepest rake a multi-motor hang may be held at. A motor that would exceed it stops (`OBSTRUCTED`). A raked load stays in the air until it is levelled. |
| `maxMotorsPerRig` | `8` | Motors allowed on one structure. |

[Chain Hoist](/blocks/chain-hoist).

## `[relay]`

File: `config/ndidisplays-relay.toml` (common, the server decides).

| Key | Default | Meaning |
|-----|---------|---------|
| `enabled` | `true` | Relay NDI pictures to players over the Minecraft connection. |
| `serverNdi` | `true` | Dedicated server only: receive sources on the server machine (needs the NDI runtime there). |
| `maxWidth` | `960` | Relayed frames are scaled to this width, pixels (160–3840). |
| `fps` | `30` | Highest frame rate per relayed source (1–60). |
| `quality` | `0.72` | JPEG quality (0.1–1.0). |

[Server relay](/guide/multiplayer#server-relay).
