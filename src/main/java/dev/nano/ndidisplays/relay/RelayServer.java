package dev.nano.ndidisplays.relay;

import com.mojang.logging.LogUtils;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.net.NetworkHandler;
import dev.nano.ndidisplays.net.RelayAckPacket;
import dev.nano.ndidisplays.net.RelayAudioPacket;
import dev.nano.ndidisplays.net.RelayCatalogPacket;
import dev.nano.ndidisplays.net.RelayChunkPacket;
import dev.nano.ndidisplays.net.RelayUploadPacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server half of the NDI relay: carries NDI pictures to players over the Minecraft
 * connection, so nobody needs NDI Bridge or a route to the source's LAN.
 *
 * For every source some player is drawing but cannot receive locally, one feeder is chosen:
 * the dedicated server's own NDI receiver when it sees the source, otherwise one player who
 * offered it. The feeder's JPEG frames are forwarded slice by slice to every viewer.
 *
 * Every viewer acknowledges each frame it gets whole, and a {@link RelayPacer} per viewer sends
 * the next frame only while that viewer's link has no real queue; otherwise the frame is skipped
 * whole, so the relay drops frames rather than building up delay in front of the player's game
 * packets. The skips feed one {@link RelayBudget} per source, which the feeder's encoder meets by
 * lowering quality and size: a slow link gets the full frame rate at a smaller picture instead of
 * one frame now and then. The server acknowledges uploaded frames to the feeder the same way.
 */
@Mod.EventBusSubscriber(modid = NdiDisplays.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RelayServer {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** A subscription the client stopped renewing lapses after this long. */
    private static final long SUBSCRIPTION_TIMEOUT_MS = 12_000;
    /** A source nobody has watched for this long is stopped. */
    private static final int MAINTAIN_INTERVAL_TICKS = 20;
    /** How often links are looked at and frame budgets adjusted (ticks). */
    private static final int BUDGET_INTERVAL_TICKS = 10;
    /** The feeder hears about a new budget once it differs this much from the last one it got. */
    private static final double BUDGET_RESEND_CHANGE = 0.1;

    /** The feeder id used when the server's own NDI receiver feeds a source. Random, as some clients join with an all-zero id. */
    static final UUID SERVER_FEEDER = UUID.randomUUID();

    private record Subscription(Set<String> names, Set<String> heard, long seenAt) {
    }

    /** One relayed source: who feeds it, and who is watching. */
    static final class Feed {
        final String name;
        /** The uploading player, or {@link #SERVER_FEEDER}. Written on the game thread. */
        volatile UUID feeder;
        /** Viewers, snapshotted on the game thread for the network threads to read. */
        volatile List<ServerPlayer> viewers = List.of();
        /** Per viewer: the frame currently being forwarded to them, or absent while skipping. */
        final Map<UUID, Integer> forwarding = new ConcurrentHashMap<>();
        /** Per viewer: whether their link can take the next frame, from their acknowledgements. */
        final Map<UUID, RelayPacer> pacers = new ConcurrentHashMap<>();
        /** Bytes per frame that the viewers' links can take. */
        final RelayBudget budget = new RelayBudget();
        /** The budget last sent to an uploading feeder. Game thread. */
        int toldBudget;
        /** Viewers who can hear it. */
        volatile List<ServerPlayer> listeners = List.of();
        /** Whether the uploading feeder was asked for the sound. Game thread. */
        boolean toldAudio;
        /** Server-fed sources number their own frames. */
        final java.util.concurrent.atomic.AtomicInteger nextFrameId =
                new java.util.concurrent.atomic.AtomicInteger();

        Feed(String name, UUID feeder) {
            this.name = name;
            this.feeder = feeder;
        }
    }

    private static final Map<UUID, Subscription> SUBSCRIPTIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, List<String>> OFFERS = new ConcurrentHashMap<>();
    private static final Map<String, Feed> FEEDS = new ConcurrentHashMap<>();
    private static volatile List<String> catalog = List.of();
    private static volatile boolean catalogEnabled;
    private static volatile MinecraftServer server;
    private static int tickCounter;
    private static int budgetCounter;

    private RelayServer() {
    }

    // ---- lifecycle -------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        server = event.getServer();
        catalog = List.of();
        catalogEnabled = false;
        if (FMLEnvironment.dist.isDedicatedServer() && RelayConfig.enabled() && RelayConfig.serverNdi()) {
            ServerNdi.start();
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (Feed feed : FEEDS.values()) {
            if (SERVER_FEEDER.equals(feed.feeder)) {
                ServerNdi.stopFeed(feed.name);
            }
        }
        FEEDS.clear();
        SUBSCRIPTIONS.clear();
        OFFERS.clear();
        catalog = List.of();
        server = null;
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sendCatalog(player);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        SUBSCRIPTIONS.remove(id);
        OFFERS.remove(id);
        maintain();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || server == null) {
            return;
        }
        if (++tickCounter >= MAINTAIN_INTERVAL_TICKS) {
            tickCounter = 0;
            maintain();
        }
        if (++budgetCounter >= BUDGET_INTERVAL_TICKS) {
            budgetCounter = 0;
            adjustBudgets();
        }
    }

    // ---- client requests (game thread) -----------------------------------------------------

    public static void onSubscribe(ServerPlayer player, List<String> names, List<String> heard) {
        Set<String> wanted = new LinkedHashSet<>(names);
        Set<String> audible = new LinkedHashSet<>(heard);
        Subscription old = SUBSCRIPTIONS.put(player.getUUID(),
                new Subscription(wanted, audible, System.currentTimeMillis()));
        if (old == null || !old.names.equals(wanted) || !old.heard.equals(audible)) {
            maintain(); // start or stop feeds now, not up to a second later
        }
    }

    public static void onOffer(ServerPlayer player, List<String> names) {
        List<String> old = OFFERS.put(player.getUUID(), List.copyOf(names));
        if (!Objects.equals(old, names)) {
            maintain();
        }
    }

    // ---- frames (network threads) ----------------------------------------------------------

    /** A slice from an uploading player: forwarded only if that player is this source's feeder. */
    public static void onUploadChunk(ServerPlayer player, RelayChunkPacket chunk) {
        Feed feed = FEEDS.get(chunk.name());
        if (feed == null || !player.getUUID().equals(feed.feeder)) {
            return;
        }
        // Slices are cut to one size, so the first one tells the whole frame's size closely enough.
        int frameBytes = chunk.count() * chunk.data().length;
        if (chunk.index() == 0) {
            feed.budget.sent(frameBytes);
        }
        forward(feed, chunk, frameBytes);
        if (chunk.index() == chunk.count() - 1) {
            // The whole frame is here (slices arrive in order): the feeder paces its uploads by this.
            NetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    new RelayAckPacket(chunk.name(), chunk.frameId()));
        }
    }

    /** Sound from an uploading player. */
    public static void onUploadAudio(ServerPlayer player, RelayAudioPacket sound) {
        Feed feed = FEEDS.get(sound.name());
        if (feed != null && player.getUUID().equals(feed.feeder)) {
            forward(feed, sound);
        }
    }

    /** Sound from the server's own NDI receiver. */
    static void publishServerAudio(RelayAudioPacket sound) {
        Feed feed = FEEDS.get(sound.name());
        if (feed != null && SERVER_FEEDER.equals(feed.feeder)) {
            forward(feed, sound);
        }
    }

    /** Whether anyone can hear a source. */
    static boolean hasListeners(String name) {
        Feed feed = FEEDS.get(name);
        return feed != null && !feed.listeners.isEmpty();
    }

    private static void forward(Feed feed, RelayAudioPacket sound) {
        Packet<?> packet = null;
        long now = System.currentTimeMillis();
        for (ServerPlayer listener : feed.listeners) {
            RelayPacer pacer = feed.pacers.get(listener.getUUID());
            if (listener.hasDisconnected() || pacer != null && pacer.stalled(now)) {
                continue;
            }
            if (packet == null) {
                packet = NetworkHandler.CHANNEL.toVanillaPacket(sound, NetworkDirection.PLAY_TO_CLIENT);
            }
            listener.connection.send(packet);
        }
    }

    /** A viewer has a whole frame. */
    public static void onAck(ServerPlayer player, String name, int frameId) {
        Feed feed = FEEDS.get(name);
        if (feed != null) {
            RelayPacer pacer = feed.pacers.get(player.getUUID());
            if (pacer != null) {
                pacer.ack(System.currentTimeMillis(), frameId);
            }
        }
    }

    /** Bytes per frame the source's viewers can take, for the server's own encoder; 0 when nobody watches. */
    static int budgetFor(String name) {
        Feed feed = FEEDS.get(name);
        return feed == null ? 0 : feed.budget.get();
    }

    /** A whole frame from the server's own NDI receiver. */
    static void publishServerFrame(String name, byte[] jpeg) {
        Feed feed = FEEDS.get(name);
        if (feed == null || !SERVER_FEEDER.equals(feed.feeder) || feed.viewers.isEmpty()) {
            return;
        }
        int frameId = feed.nextFrameId.getAndIncrement() & 0x3FFFFFFF;
        int size = RelayChunkPacket.DOWNLOAD_CHUNK;
        int count = (jpeg.length + size - 1) / size;
        if (count > RelayChunkPacket.MAX_CHUNKS) {
            return;
        }
        feed.budget.sent(jpeg.length);
        for (int i = 0; i < count; i++) {
            byte[] part = Arrays.copyOfRange(jpeg, i * size, Math.min(jpeg.length, (i + 1) * size));
            forward(feed, new RelayChunkPacket(name, frameId, i, count, part), jpeg.length);
        }
    }

    /** Whether the server's own receiver should spend time on a frame: someone can take it right now. */
    static boolean hasViewers(String name) {
        Feed feed = FEEDS.get(name);
        if (feed != null) {
            long now = System.currentTimeMillis();
            for (ServerPlayer viewer : feed.viewers) {
                if (viewer.hasDisconnected()) {
                    continue;
                }
                RelayPacer pacer = feed.pacers.get(viewer.getUUID());
                if (pacer == null || pacer.wouldAdmit(now)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void forward(Feed feed, RelayChunkPacket chunk, int frameBytes) {
        Packet<?> packet = null; // written out once, however many are watching
        long now = System.currentTimeMillis();
        for (ServerPlayer viewer : feed.viewers) {
            if (viewer.hasDisconnected()) {
                continue;
            }
            UUID id = viewer.getUUID();
            if (chunk.index() == 0) {
                // Decide per frame, never per slice: half a frame is useless to the viewer.
                // A link that has a queue skips this one whole, so the delay stays near the
                // link's own round trip instead of growing behind a slow line.
                RelayPacer pacer = feed.pacers.computeIfAbsent(id, k -> new RelayPacer());
                if (pacer.admit(now, chunk.frameId(), frameBytes)) {
                    feed.forwarding.put(id, chunk.frameId());
                } else {
                    feed.forwarding.remove(id);
                    continue;
                }
            } else {
                Integer current = feed.forwarding.get(id);
                if (current == null || current != chunk.frameId()) {
                    continue;
                }
            }
            if (packet == null) {
                packet = NetworkHandler.CHANNEL.toVanillaPacket(chunk, NetworkDirection.PLAY_TO_CLIENT);
            }
            viewer.connection.send(packet);
        }
    }

    // ---- bookkeeping (game thread) ---------------------------------------------------------

    private static void maintain() {
        MinecraftServer srv = server;
        if (srv == null) {
            return;
        }
        boolean enabled = RelayConfig.enabled();
        long now = System.currentTimeMillis();
        SUBSCRIPTIONS.entrySet().removeIf(e -> now - e.getValue().seenAt > SUBSCRIPTION_TIMEOUT_MS
                || srv.getPlayerList().getPlayer(e.getKey()) == null);
        OFFERS.keySet().removeIf(id -> srv.getPlayerList().getPlayer(id) == null);

        // Catalog: what the server could relay if asked.
        Set<String> names = new TreeSet<>();
        if (enabled) {
            names.addAll(ServerNdi.sourceNames());
            OFFERS.values().forEach(names::addAll);
        }
        List<String> newCatalog = List.copyOf(names);
        if (enabled != catalogEnabled || !newCatalog.equals(catalog)) {
            catalog = newCatalog;
            catalogEnabled = enabled;
            for (ServerPlayer player : srv.getPlayerList().getPlayers()) {
                sendCatalog(player);
            }
        }

        // Who wants what.
        Map<String, List<ServerPlayer>> wanted = new HashMap<>();
        if (enabled) {
            for (Map.Entry<UUID, Subscription> e : SUBSCRIPTIONS.entrySet()) {
                ServerPlayer viewer = srv.getPlayerList().getPlayer(e.getKey());
                if (viewer == null) {
                    continue;
                }
                for (String name : e.getValue().names) {
                    if (names.contains(name)) {
                        wanted.computeIfAbsent(name, k -> new ArrayList<>()).add(viewer);
                    }
                }
            }
        }

        // Stop feeds nobody watches any more.
        for (Feed feed : new ArrayList<>(FEEDS.values())) {
            if (!wanted.containsKey(feed.name)) {
                stopFeed(srv, feed);
                FEEDS.remove(feed.name);
            }
        }

        // Start, keep, or re-elect a feeder for every watched source.
        Set<String> serverSees = new HashSet<>(ServerNdi.sourceNames());
        for (Map.Entry<String, List<ServerPlayer>> e : wanted.entrySet()) {
            String name = e.getKey();
            Feed feed = FEEDS.get(name);
            UUID feeder = chooseFeeder(srv, name, feed == null ? null : feed.feeder, serverSees);
            if (feeder == null) {
                if (feed != null) {
                    stopFeed(srv, feed);
                    FEEDS.remove(name);
                }
                continue;
            }
            if (feed == null || !feeder.equals(feed.feeder)) {
                if (feed != null) {
                    stopFeed(srv, feed);
                }
                feed = new Feed(name, feeder);
                FEEDS.put(name, feed);
                startFeed(srv, feed);
            }
            feed.viewers = List.copyOf(e.getValue());
            feed.listeners = RelayConfig.audio() ? feed.viewers.stream().filter(p -> {
                Subscription s = SUBSCRIPTIONS.get(p.getUUID());
                return s != null && s.heard.contains(name);
            }).toList() : List.of();
            if (feed.toldAudio == feed.listeners.isEmpty()) {
                feed.toldAudio = !feed.toldAudio;
                tellUploader(srv, feed);
            }
            Set<UUID> ids = new HashSet<>();
            feed.viewers.forEach(p -> ids.add(p.getUUID()));
            feed.forwarding.keySet().retainAll(ids);
            feed.pacers.keySet().retainAll(ids);
        }
    }

    /**
     * Twice a second: how each viewer's link coped, turned into the next frame budget per source.
     * An uploading player is told when it changes enough to matter; the server's own receiver
     * reads it for every frame.
     */
    private static void adjustBudgets() {
        MinecraftServer srv = server;
        if (srv == null) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Feed feed : FEEDS.values()) {
            int links = 0;
            int congested = 0;
            for (ServerPlayer viewer : feed.viewers) {
                RelayPacer pacer = feed.pacers.get(viewer.getUUID());
                if (pacer == null) {
                    continue;
                }
                RelayPacer.Report report = pacer.takeReport();
                if (report.offered() == 0 && report.inFlight() == 0) {
                    continue; // nothing was sent: says nothing about the link
                }
                links++;
                if (report.congested()) {
                    congested++;
                }
            }
            int budget = feed.budget.update(now, congested, links);
            if (SERVER_FEEDER.equals(feed.feeder)) {
                continue;
            }
            if (feed.toldBudget > 0
                    && Math.abs(budget - feed.toldBudget) < feed.toldBudget * BUDGET_RESEND_CHANGE) {
                continue;
            }
            ServerPlayer uploader = srv.getPlayerList().getPlayer(feed.feeder);
            if (uploader != null) {
                feed.toldBudget = budget;
                NetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> uploader),
                        new RelayUploadPacket(feed.name, true, RelayConfig.maxWidth(), RelayConfig.fps(),
                                RelayConfig.quality(), budget, feed.toldAudio));
            }
        }
    }

    /** The server itself when it sees the source; else the current feeder if it still can; else anyone who offers it. */
    private static UUID chooseFeeder(MinecraftServer srv, String name, UUID current, Set<String> serverSees) {
        if (serverSees.contains(name)) {
            return SERVER_FEEDER;
        }
        if (current != null && !SERVER_FEEDER.equals(current)) {
            List<String> offered = OFFERS.get(current);
            if (offered != null && offered.contains(name) && srv.getPlayerList().getPlayer(current) != null) {
                return current;
            }
        }
        for (Map.Entry<UUID, List<String>> e : OFFERS.entrySet()) {
            if (e.getValue().contains(name) && srv.getPlayerList().getPlayer(e.getKey()) != null) {
                return e.getKey();
            }
        }
        return null;
    }

    private static void startFeed(MinecraftServer srv, Feed feed) {
        if (SERVER_FEEDER.equals(feed.feeder)) {
            LOGGER.info("[ndidisplays] relaying NDI source '{}' from this server's receiver", feed.name);
            ServerNdi.startFeed(feed.name);
            return;
        }
        ServerPlayer uploader = srv.getPlayerList().getPlayer(feed.feeder);
        if (uploader != null) {
            LOGGER.info("[ndidisplays] relaying NDI source '{}' uploaded by {}", feed.name,
                    uploader.getGameProfile().getName());
            feed.toldBudget = feed.budget.get();
            NetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> uploader),
                    new RelayUploadPacket(feed.name, true, RelayConfig.maxWidth(), RelayConfig.fps(),
                            RelayConfig.quality(), feed.toldBudget, feed.toldAudio));
        }
    }

    /** Tells an uploading player what is wanted of them now. */
    private static void tellUploader(MinecraftServer srv, Feed feed) {
        ServerPlayer uploader = SERVER_FEEDER.equals(feed.feeder) ? null : srv.getPlayerList().getPlayer(feed.feeder);
        if (uploader != null) {
            NetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> uploader),
                    new RelayUploadPacket(feed.name, true, RelayConfig.maxWidth(), RelayConfig.fps(),
                            RelayConfig.quality(), feed.toldBudget, feed.toldAudio));
        }
    }

    private static void stopFeed(MinecraftServer srv, Feed feed) {
        feed.viewers = List.of();
        feed.listeners = List.of();
        if (SERVER_FEEDER.equals(feed.feeder)) {
            ServerNdi.stopFeed(feed.name);
            return;
        }
        ServerPlayer uploader = srv.getPlayerList().getPlayer(feed.feeder);
        if (uploader != null) {
            NetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> uploader),
                    new RelayUploadPacket(feed.name, false, 0, 0, 0.0F, 0, false));
        }
    }

    private static void sendCatalog(ServerPlayer player) {
        NetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new RelayCatalogPacket(catalogEnabled, catalog));
    }
}
