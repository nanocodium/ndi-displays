# Multiplayer

Install the mod on the **server**. It needs no NDI runtime, no config and no extra ports.

**Receiving** works for every client with the [NDI Runtime](/guide/install) and LAN access. Players who have neither get the picture through the [server relay](#server-relay).

**Broadcasting** (cameras, drone, handheld, web terminal, router outputs) must come from **one** machine. Otherwise every client publishes a duplicate of every camera and renders it again.

```toml
# config/ndidisplays-client.toml
[broadcast]
    mode = "ALWAYS"   # operator machine only
    handheld = true
```

| `broadcast.mode` | Behaviour |
|------------------|-----------|
| `AUTO` (default) | Broadcast in singleplayer or when hosting a LAN world. Silent as a client on a dedicated server. |
| `ALWAYS` | Always broadcast. Set this on the video operator’s machine. |
| `NEVER` | Receive only. |

The [handheld camera](/items/handheld-camera) is named per player (`MC Handheld <player>`) and has its own switch (`broadcast.handheld`, default `true`), so several operators can each carry one.

Drones publish as `MC Drone <id>` from the **same client** that broadcasts the other rigs.

## Server relay

The relay replaces NDI Bridge. It carries the picture over the normal Minecraft connection, so a player on another network sees the source too. They need no NDI runtime and no open port. It carries the sound for [projector speakers](/blocks/projector#sound) as well.

Someone has to feed each relayed source. The server picks the feeder:

1. **The server itself.** This needs a dedicated server on the same LAN as the source, with the NDI runtime installed. The source is received and encoded once, however many players watch it.
2. **A player who shares it.** The operator machine at the venue sets `relay.share = "ALWAYS"`. The server asks it to upload a source only while someone is watching that source.

```toml
# config/ndidisplays-client.toml — the machine that sees OBS / Resolume
[relay]
    share = "ALWAYS"
```

Each client keeps receiving NDI itself when it can. With `relay.mode = "AUTO"` (the default), a wall uses the relay only for a source this machine cannot see, or sees but cannot receive fast enough, such as one on the other side of a VPN. It goes back to direct reception when the relay is no faster. Relayed sources appear in the source picker next to the local ones.

Format and cost are the server's call, in `config/ndidisplays-relay.toml`:

| Key | Default | Meaning |
|-----|---------|---------|
| `enabled` | `true` | Master switch. |
| `serverNdi` | `true` | Dedicated server only: receive NDI on the server machine. |
| `maxWidth` | `960` | Frames are scaled down to this width. |
| `fps` | `30` | Highest frame rate per source. |
| `quality` | `0.72` | JPEG quality. |
| `audio` | `true` | Relay sound too. |

Sound is only sent while the source is making some, and only to players with a projector playing it in earshot. It costs about 24 KB/s for each of them. A source without sound, or one that has been silent for a second, costs nothing extra.

At the defaults, each viewer of moving video costs up to about **2.5 MB/s** (20 Mbit/s) of server upload; a still picture costs almost nothing. The feeder's upload is about the same as one viewer, whatever the number of viewers.

Every player acknowledges each frame. A link with a queue skips frames until it is clear, and the server shrinks the frames until the links keep up: JPEG quality first, then width, down to 320 px. So a slow link, or a server hosted on a home connection, keeps the frame rate at a softer picture, and the delay stays near one network round trip plus about 40 ms of encode and decode. In a small group one slow player pulls the size down for everyone; from eight players up, one slow player only loses frames.

::: warning Sharing is public to the server
With `share = "ALWAYS"`, anyone on the server can put any NDI source on your LAN on a wall. Turn it on only on a machine whose sources are meant for the show.
:::

Full defaults: [Client config](/reference/config).
