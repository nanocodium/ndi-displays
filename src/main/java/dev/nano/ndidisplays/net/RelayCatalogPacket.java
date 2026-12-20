package dev.nano.ndidisplays.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client: which NDI sources the server can relay right now, and whether the relay
 * is on at all. Sent on login and whenever the list changes.
 */
public record RelayCatalogPacket(boolean enabled, List<String> names) {

    public static final int MAX_NAME = 256;
    public static final int MAX_NAMES = 512;

    public static void encode(RelayCatalogPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.enabled);
        writeNames(buf, msg.names, MAX_NAMES);
    }

    public static RelayCatalogPacket decode(FriendlyByteBuf buf) {
        boolean enabled = buf.readBoolean();
        return new RelayCatalogPacket(enabled, readNames(buf, MAX_NAMES));
    }

    public static void handle(RelayCatalogPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                dev.nano.ndidisplays.client.relay.RelayClient.onCatalog(msg.enabled, msg.names));
        ctx.get().setPacketHandled(true);
    }

    static void writeNames(FriendlyByteBuf buf, List<String> names, int max) {
        int count = Math.min(names.size(), max);
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            buf.writeUtf(clip(names.get(i)), MAX_NAME);
        }
    }

    static List<String> readNames(FriendlyByteBuf buf, int max) {
        int count = buf.readVarInt();
        if (count < 0 || count > max) {
            throw new IllegalArgumentException("too many NDI names: " + count);
        }
        List<String> names = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            names.add(buf.readUtf(MAX_NAME));
        }
        return names;
    }

    static String clip(String name) {
        return name.length() > MAX_NAME ? name.substring(0, MAX_NAME) : name;
    }
}
