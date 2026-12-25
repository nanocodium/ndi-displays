# Computer

![Computer](/img/blocks/computer.png)

A placeable desk machine with its own **native OS** — wallpaper, icons, windows, taskbar, cursor — drawn with Minecraft GUI calls into a private framebuffer. That one texture feeds three consumers: the in-world monitor, the sit-down screen, and the NDI output.

The OS is **not** a browser. Placement records the **owner**. Right-click sits down at the machine. A lock is decided on the **server**, so a locked computer stays locked no matter what a client claims.

## Registry ID

`ndidisplays:computer`

## Crafting

See [Recipes](/reference/recipes) (`computer.json`).

## Configuration

Identity (name, 480p / 720p / 1080p, fps, broadcast on/off, lock) lives on the block. What is on the screen and on the drive is kept by the server with the world, so every player sees the same desktop and it is still there after a restart.

Idle machines sleep after ~10 s with no viewer; music stops with them.

### Apps

| App | What it does |
|-----|----------------|
| Notes | Real notepad; saves onto the machine's drive |
| Files | Lists saved notes / paint canvases |
| Browser | Full web page — **needs [MCEF](/reference/integrations)** |
| Paint | Pixel canvas |
| Images | Fetches a picture over HTTP |
| Music | Plays vanilla records at the block |
| NDI Monitor | Any live LAN source, in a window (that desktop is itself an NDI source) |
| Prompter | Scrolls a script in large letters |
| Calculator | A calculator |
| Timer | Stopwatch and countdown |
| Terminal | `help`, `echo`, `date`, `name`, `sources`, `files`, `open <app>`, `sysinfo`, `clear` |
| Settings | Name, resolution, FPS, NDI toggle, wallpaper |

Double-click maximises a window. The desktop is laid out in logical ~640×360 and scaled to the output, so 480p and 1080p keep the same layout.

## NDI behavior

**Send.** `MC Computer <name>` (or the position if the name is blank). Only the [broadcast](/guide/multiplayer) machine should publish.

## Multiplayer

Sit-down and lock are server-authoritative. Other clients can look at the chassis; they pull the NDI name if they want the desktop on a wall.

Everyone sees the same desktop: on the monitor in the world, on the seat screen and in the NDI source. The game of whoever used the computer last sends what changed (windows, pointer, typed text, drawings, timers) to the server, and the server passes it on. Two people can take turns; the last one to touch it wins. The server and every player need a version of the mod that has this; someone without it can still join, but sees a desktop of their own.

- **NDI comes from one machine**, the one with `broadcast.mode = "ALWAYS"`. When that is not yours, the NDI button in the seat screen says so.
- **The drive is shared.** Anyone near the computer gets its notes and pictures sent to their game. The first time the owner is near a computer from an older version, the owner's own drive becomes the shared one. What another player had on theirs is kept next to it on their disk, ending in `.before-sharing`.
- **Pictures from your own disk** are sent along as a copy, at most 1280 pixels wide. Yours stays as it is. A desktop has room for about 480 KB of them in total; one that does not fit is only on your disk.
- **The browser** shares the address that was typed, not the page: links followed from there, scrolling and logins stay in each player's own browser. For a page that has to look the same for everyone, use a source from a real PC.

## Limits

- A wall of computers costs their combined refresh rates, not a fixed per-frame tax.
- Browser app is a black window without MCEF. The rest of the OS still works.
- Do not confuse this with the [Web Terminal](/blocks/web-terminal), which *is* a browser-only NDI box.

## Integrations

**MCEF** — Browser app only. [Shimmer](/reference/integrations) — none.
