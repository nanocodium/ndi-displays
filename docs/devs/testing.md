# Test engine

The mod has an in-game test engine. It starts a real Minecraft with a real modpack, builds scenes, presses every button it can find, sends broken data, films things, and checks the pixels. It runs without showing a window, so you can keep working.

It is a separate test mod (`src/testkit`). It is never part of the shipped jar, and does nothing unless the runner asks for it.

## Running it

Linux, with a GPU, `kwin_wayland`, `dbus-run-session`, and a Minecraft 1.20.1 Forge profile installed by the Modrinth app.

```bash
./gradlew jarJar testkitJar
tools/testkit.py --env plain
tools/testkit.py --pack "My Stage Pack" --env stage --env full
```

`--pack` is a Modrinth profile name, or any folder with a `mods/` folder in it. Its jars are only linked to. The game runs in a scratch folder: no world, option or config of yours is opened.

| Option | Use |
|--------|-----|
| `--env` | Which mods run beside this one; repeat for several. `--list` shows them all |
| `--only frame,capture` | Only scenarios whose names start like this |
| `--without <jar prefix>` | Leave one mod out, to find the one that conflicts |
| `--jar <file>` | Test another build, such as the last release |
| `--seed`, `--rounds` | Different random input, or more of it |
| `--ndi <folder>` | Where the NDI runtime is, when it is not installed where the mod finds it |
| `--shaders <zip>` | Shader pack to switch on, with `--env shaders` and a pack that has Oculus. Its settings come along from `<zip>.txt` beside it |
| `--show` | Show the window |

Each environment gets a folder with `testkit/report.json`, screenshots of anything that looked wrong, and the game's log. The runner exits with 1 when a scenario fails or the game crashes, also when it crashes while closing. NDI traffic stays in a private group on this machine.

## What is checked

| Scenarios | What they do |
|-----------|--------------|
| `frame.*` | Another mod leaves its framebuffer bound, or runs its own cameras. The player's screen must not show any of it |
| `capture.*` | Camera feeds see the world, and leave the player's picture, chunks, graphics mode and view settings alone |
| `compat.*` | Blocks of the other installed mods, seen through a camera; RackWorks' cables, racks and laptop app |
| `blocks.*` | Every state of every block, the edges of the world, pistons and explosions, and that each screen shows its picture on the side it was placed from |
| `items.*`, `entities.*`, `gui.*` | Every item used on everything, every entity's life, random input in every screen |
| `ui.*` | Every menu's text fits, every button does something, and the keys and screens on the blocks work |
| `net.relay` | A camera's picture goes through the Minecraft server and back |
| `net.slow-source` | A source that arrives too slowly moves to the relay, one that is slow by itself comes back, and a closed screen stops pulling its video |
| `net.*`, `save.*` | Damaged packets and save data, and positions in chunks that are not loaded |
| `load.*` | What video, DMX, LED walls and hoists cost, with the times in the log |
| `world.*` | Changing dimension, reloading resources |

## A server full of players

`tools/testserver.py` starts a real dedicated server with ten players on it. The players are network connections that log in as a Forge client does, not games, so it needs no window and no graphics card, and about 1.1 GB of memory in all.

```bash
tools/testserver.py --eula
```

`--eula` says that you agree to the [Minecraft EULA](https://aka.ms/MinecraftEULA), as every server needs. It needs a JDK 17. The server listens on this machine only, and closes when the test ends.

| Scenario | What it does |
|----------|--------------|
| `server.join` | Everyone logs in |
| `server.wall` | A DMX fade on 200 LED panels. Everyone must end on the right level, also a player who was far away |
| `server.hoists` | Four trusses on 16 motors, run by players. Everyone must read the same chain length |
| `server.relay` | One player's video to all the others. Every frame must arrive whole and in order, one slow player must not hold up the rest, and another player takes over when the sender leaves |
| `server.leave` | Everyone leaves at once, and someone comes back |

It also prints how long a server tick took, how much each player was sent, and how much memory was used. `--players 30` makes the crowd bigger. `--classes <folder>` tests the mod as compiled in another checkout, to compare two versions. An error that the mod logs fails the scenario.

The players draw nothing, so this says nothing about frame rate or pictures. The scenarios are in `Crowd.java`.

## Adding a scenario

Write a method in `Scenarios.java` that takes the `Engine`, and add it to `register`. `e.server(...)` and `e.client(...)` run code on those threads; `e.atFrameStart(...)` and `e.atFrameEnd(...)` run inside a frame. Call `e.problem("...")` to report a fault and carry on.

## Screens and meshes

A live picture is a quad drawn over the block's mesh, with its corners typed into the renderer. `tools/check_screen_planes.py` checks that each one still lies on its glass, and needs no game. Run it after changing a mesh.
