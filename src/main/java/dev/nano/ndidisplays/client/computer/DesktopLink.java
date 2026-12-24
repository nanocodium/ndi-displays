package dev.nano.ndidisplays.client.computer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.nano.ndidisplays.computer.SharedDesktops;
import dev.nano.ndidisplays.net.ComputerDesktopPacket;
import dev.nano.ndidisplays.net.NetworkHandler;
import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Keeps one desktop the same in every player's game.
 *
 * Whoever touched the machine last has it: their game sends what changed, all others show what they are
 * sent. Someone else's first click or key takes it over, so two people can take turns at one computer.
 */
public final class DesktopLink {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int MAX_TEXT = 8 * 1024 * 1024;
    private static final long DESK_MS = 66;
    private static final long APPS_MS = 200;
    private static final long UNATTENDED_MS = 1000;
    private static final long ASK_AGAIN_MS = 5000;

    private final ComputerOS os;
    /** What the others are known to have. */
    private final Map<String, String> known = new HashMap<>();
    private final Set<String> tooBig = new LinkedHashSet<>();
    private boolean mine;
    private boolean complete;
    private boolean anything;
    private long asked;
    private long touched;
    private long nextDesk;
    private long nextApps;

    DesktopLink(ComputerOS os) {
        this.os = os;
    }

    /** The player here used the machine. */
    void touch() {
        touched = System.currentTimeMillis();
        mine = true;
    }

    /** @param own this player owns the machine, so what was on their drive before is what it starts with */
    void tick(boolean own) {
        var connection = os.mc.getConnection();
        if (connection == null || !NetworkHandler.DESKTOPS.isRemotePresent(connection.getConnection())) {
            return; // a server without this: everyone has their own desktop, as before
        }
        long now = System.currentTimeMillis();
        if (!complete) {
            if (now - asked > ASK_AGAIN_MS) {
                asked = now;
                NetworkHandler.DESKTOPS.sendToServer(new ComputerDesktopPacket(os.pos, "", 0, 1, 0, new byte[0]));
            }
            return;
        }
        if (!anything && own) {
            mine = true;
        }
        if (!mine || now < nextDesk) {
            return;
        }
        boolean apps = now >= nextApps;
        nextDesk = now + (now - touched < 10_000 ? DESK_MS : UNATTENDED_MS);
        if (apps) {
            nextApps = now + APPS_MS;
        }
        send(os.parts(apps));
    }

    private void send(Map<String, String> parts) {
        parts.forEach((key, text) -> {
            if (!text.equals(known.get(key))) {
                known.put(key, text);
                byte[] data = pack(text);
                if (data.length > SharedDesktops.MAX_PART) {
                    if (tooBig.add(key)) {
                        LOGGER.warn("[ndidisplays] '{}' of computer '{}' is too big to share: {} KB", key, os.name, data.length / 1024);
                        os.notify("Too much here to show to other players");
                    }
                    return;
                }
                tooBig.remove(key);
                send(key, data);
            }
        });
        // At once, as an app that is opened again starts empty in the other games.
        known.keySet().removeIf(key -> {
            if (os.has(key)) {
                return false;
            }
            send(key, new byte[0]);
            return true;
        });
        anything = true;
    }

    private void send(String key, byte[] data) {
        int count = Math.max(1, (data.length + ComputerDesktopPacket.PIECE - 1) / ComputerDesktopPacket.PIECE);
        for (int i = 0; i < count; i++) {
            NetworkHandler.DESKTOPS.sendToServer(new ComputerDesktopPacket(os.pos, key, i, count, 0, Arrays.copyOfRange(data,
                    i * ComputerDesktopPacket.PIECE, Math.min(data.length, (i + 1) * ComputerDesktopPacket.PIECE))));
        }
    }

    /** A part someone else changed, or that was there before this game saw the machine. */
    void receive(String key, byte[] data, long age) {
        if (key.isEmpty()) {
            complete = true;
            return;
        }
        anything = true;
        mine = false;
        if (data.length == 0) {
            known.remove(key);
            return;
        }
        try {
            apply(os, key, data, age);
        } catch (Exception e) {
            LOGGER.warn("[ndidisplays] computer '{}' was sent a desktop it cannot read ({}): {}", os.name, key, e.toString());
        }
        String now = os.parts(!key.equals("desk")).get(key);
        if (now != null) {
            known.put(key, now);
        }
    }

    // ------------------------------------------------------------------ packing

    /** Times inside are on this computer's clock; the one it was packed at goes along to translate them. */
    public static byte[] pack(String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DeflaterOutputStream deflate = new DeflaterOutputStream(out)) {
            deflate.write((System.currentTimeMillis() + "\n" + text).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return out.toByteArray();
    }

    public static void apply(ComputerOS os, String key, byte[] data, long age) throws IOException {
        byte[] plain;
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(data))) {
            plain = in.readNBytes(MAX_TEXT + 1);
        }
        if (plain.length > MAX_TEXT) {
            throw new IOException("too long");
        }
        String text = new String(plain, StandardCharsets.UTF_8);
        int line = text.indexOf('\n');
        long shift = System.currentTimeMillis() - age - Long.parseLong(text.substring(0, line));
        JsonObject part = JsonParser.parseString(text.substring(line + 1)).getAsJsonObject();
        os.apply(key, part, shift);
    }
}
