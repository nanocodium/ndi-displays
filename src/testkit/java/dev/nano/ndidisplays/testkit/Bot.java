package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.net.NetworkHandler;
import dev.nano.ndidisplays.net.RelayAckPacket;
import dev.nano.ndidisplays.net.RelayChunkPacket;
import dev.nano.ndidisplays.net.RelayUploadPacket;
import dev.nano.ndidisplays.net.ScreenDmxPacket;
import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.socket.nio.NioSocketChannel;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.CompressionDecoder;
import net.minecraft.network.CompressionEncoder;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.Varint21FrameDecoder;
import net.minecraft.network.Varint21LengthFieldPrepender;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.game.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.network.HandshakeMessages;
import net.minecraftforge.network.NetworkDirection;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * One player without a game: a real connection that logs in as a Forge client does, answers what it
 * must to stay in, and remembers only what the checks need. Ten of them fit in a few megabytes.
 */
final class Bot extends SimpleChannelInboundHandler<ByteBuf> {

    /** How much of one kind of packet came in. */
    static final class Tally {
        final AtomicLong packets = new AtomicLong();
        final AtomicLong bytes = new AtomicLong();
    }

    interface FrameSink {
        void frame(Bot bot, String name, int frameId, byte[] jpeg);
    }

    private static final ResourceLocation MOD_CHANNEL = new ResourceLocation(NdiDisplays.MODID, "main");
    private static final Int2ObjectMap<Class<? extends Packet<?>>> INCOMING =
            ConnectionProtocol.PLAY.getPacketsByIds(PacketFlow.CLIENTBOUND);
    static final int CHUNK = kind(new RelayChunkPacket("", 0, 0, 1, new byte[1]));
    private static final int AUDIO = kind(new dev.nano.ndidisplays.net.RelayAudioPacket("", 48000, new byte[1]));
    /** Relayed sound that arrived, and whether this player was last asked for some. */
    volatile int soundsHeard;
    volatile boolean askedForSound;
    private static final int UPLOAD = kind(new RelayUploadPacket("", false, 0, 0, 0, 0, false));
    private static final int SCREEN_DMX = screenDmx();
    private static final ResourceLocation DESKTOPS = new ResourceLocation(NdiDisplays.MODID, "desktops");
    /** What this player was told is on a computer, by part. */
    final Map<String, byte[]> desktop = new ConcurrentHashMap<>();
    final java.util.concurrent.atomic.AtomicInteger desktopsWhole = new java.util.concurrent.atomic.AtomicInteger();

    final String name;
    /** What arrived over the wire, compressed, with everything in it. */
    final AtomicLong wire = new AtomicLong();
    final Map<String, Tally> tallies = new ConcurrentHashMap<>();
    /** The last thing each LED panel and each motor was said to be. */
    final Map<BlockPos, Integer> dimmers = new ConcurrentHashMap<>();
    final Map<BlockPos, Float> chains = new ConcurrentHashMap<>();
    /** Sources the server wants from this player right now. */
    final Map<String, Boolean> uploads = new ConcurrentHashMap<>();
    /** Plays with a version from before computers were shared. */
    boolean older;
    /** The key of the last message shown to this player. */
    volatile String said;
    volatile boolean playing;
    volatile String lost;
    volatile FrameSink sink;
    private volatile Channel channel;
    private final Map<String, byte[][]> partial = new ConcurrentHashMap<>();
    private final Map<String, Integer> partialId = new ConcurrentHashMap<>();

    Bot(String name) {
        this.name = name;
    }

    private static int kind(Object message) {
        var packet = (ClientboundCustomPayloadPacket) NetworkHandler.CHANNEL.toVanillaPacket(message, NetworkDirection.PLAY_TO_CLIENT);
        return packet.getData().readUnsignedByte();
    }

    /** Versions before this packet existed can be tested too. */
    private static int screenDmx() {
        try {
            return kind(new ScreenDmxPacket(0, "", 0, new long[0]));
        } catch (NoClassDefFoundError older) {
            return -1;
        }
    }

    void connect(EventLoopGroup loop, int port) throws Exception {
        channel = new Bootstrap().group(loop).channel(NioSocketChannel.class)
                .option(ChannelOption.TCP_NODELAY, true)
                .option(ChannelOption.SO_RCVBUF, 256 * 1024)
                .handler(new ChannelInitializer<>() {
                    @Override
                    protected void initChannel(Channel ch) {
                        ch.pipeline().addLast("count", new ChannelInboundHandlerAdapter() {
                            @Override
                            public void channelRead(ChannelHandlerContext ctx, Object msg) {
                                wire.addAndGet(((ByteBuf) msg).readableBytes());
                                ctx.fireChannelRead(msg);
                            }
                        }).addLast("split", new Varint21FrameDecoder()).addLast("prepend", new Varint21LengthFieldPrepender())
                                .addLast("bot", Bot.this);
                    }
                }).connect("127.0.0.1", port).sync().channel();
        FriendlyByteBuf hello = start(0);
        new ClientIntentionPacket("127.0.0.1", port, ConnectionProtocol.LOGIN).write(hello);
        channel.writeAndFlush(hello);
        FriendlyByteBuf login = start(0);
        new ServerboundHelloPacket(name, Optional.empty()).write(login);
        channel.writeAndFlush(login);
    }

    void leave() throws InterruptedException {
        channel.close().await(5, TimeUnit.SECONDS);
    }

    /** Stops or resumes reading, as a connection that cannot keep up does. */
    void read(boolean on) {
        channel.config().setAutoRead(on);
    }

    /** Sends one of the mod's own messages. */
    void send(Object message) {
        var channel = message instanceof dev.nano.ndidisplays.net.ComputerDesktopPacket
                ? NetworkHandler.DESKTOPS : NetworkHandler.CHANNEL;
        send(channel.toVanillaPacket(message, NetworkDirection.PLAY_TO_SERVER));
    }

    private void send(Packet<?> packet) {
        FriendlyByteBuf out = start(ConnectionProtocol.PLAY.getPacketId(PacketFlow.SERVERBOUND, packet));
        packet.write(out);
        channel.writeAndFlush(out);
    }

    private static FriendlyByteBuf start(int id) {
        FriendlyByteBuf out = new FriendlyByteBuf(Unpooled.buffer());
        out.writeVarInt(id);
        return out;
    }

    void forget() {
        tallies.clear();
        wire.set(0);
    }

    long packets(String kind) {
        Tally tally = tallies.get(kind);
        return tally == null ? 0 : tally.packets.get();
    }

    long bytes(String kind) {
        Tally tally = tallies.get(kind);
        return tally == null ? 0 : tally.bytes.get();
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, ByteBuf msg) {
        FriendlyByteBuf in = new FriendlyByteBuf(msg);
        int size = in.readableBytes();
        int id = in.readVarInt();
        if (playing) {
            play(id, size, in);
        } else {
            login(ctx, id, in);
        }
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        if (lost == null) {
            lost = "connection closed";
        }
        playing = false;
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        lost = LogWatch.trace(cause);
        ctx.close();
    }

    private void login(ChannelHandlerContext ctx, int id, FriendlyByteBuf in) {
        switch (id) {
            case 0 -> lost = "refused: " + in.readUtf();
            case 2 -> playing = true;
            case 3 -> {
                int threshold = in.readVarInt();
                ctx.pipeline().addBefore("bot", "decompress", new CompressionDecoder(threshold, true));
                ctx.pipeline().addBefore("bot", "compress", new CompressionEncoder(threshold));
            }
            case 4 -> handshake(in);
            default -> lost = "login packet " + id + " is not one a player without an account can answer";
        }
    }

    /** Forge's own questions: which mods, and did the registries and configs arrive. */
    private void handshake(FriendlyByteBuf in) {
        int question = in.readVarInt();
        in.readResourceLocation();
        ResourceLocation about = in.readResourceLocation();
        in.readVarInt();
        int kind = in.readUnsignedByte();
        if (kind == 5) {
            return; // the mod list for show: wants no answer
        }
        FriendlyByteBuf answer = new FriendlyByteBuf(Unpooled.buffer());
        if (kind == 1) {
            answer.writeByte(2);
            var reply = new HandshakeMessages.C2SModListReply();
            if (older) {
                reply.getChannels().remove(DESKTOPS);
            }
            reply.encode(answer);
        } else {
            answer.writeByte(99);
        }
        FriendlyByteBuf out = start(2);
        out.writeVarInt(question);
        out.writeBoolean(true);
        out.writeResourceLocation(about);
        out.writeVarInt(answer.readableBytes());
        out.writeBytes(answer);
        channel.writeAndFlush(out);
    }

    private void play(int id, int size, FriendlyByteBuf in) {
        Class<?> type = INCOMING.get(id);
        if (type == ClientboundCustomPayloadPacket.class) {
            ResourceLocation to = in.readResourceLocation();
            if (to.equals(MOD_CHANNEL)) {
                int kind = in.readUnsignedByte();
                count(kind == CHUNK ? "relay" : kind == SCREEN_DMX ? "screens" : "mod", size);
                ours(kind, in);
            } else if (to.equals(DESKTOPS)) {
                in.readUnsignedByte();
                count("desktops", size);
                desktop(in);
            } else {
                count("other", size);
            }
        } else if (type == ClientboundBlockEntityDataPacket.class) {
            var packet = new ClientboundBlockEntityDataPacket(in);
            count("blocks", size);
            blockEntity(packet.getPos(), packet.getType(), packet.getTag());
        } else if (type == ClientboundLevelChunkWithLightPacket.class) {
            var packet = new ClientboundLevelChunkWithLightPacket(in);
            count("chunks", size);
            packet.getChunkData().getBlockEntitiesTagsConsumer(packet.getX(), packet.getZ())
                    .accept((pos, kind, tag) -> blockEntity(pos.immutable(), kind, tag));
        } else {
            count("other", size);
            if (type == ClientboundLoginPacket.class) { // only now does the server listen
                send(new ServerboundClientInformationPacket("en_us", 4, ChatVisiblity.FULL, true, 0,
                        HumanoidArm.RIGHT, false, false));
            } else if (type == ClientboundKeepAlivePacket.class) {
                send(new ServerboundKeepAlivePacket(in.readLong()));
            } else if (type == ClientboundPlayerPositionPacket.class) {
                var packet = new ClientboundPlayerPositionPacket(in);
                send(new ServerboundAcceptTeleportationPacket(packet.getId()));
                send(new ServerboundMovePlayerPacket.PosRot(packet.getX(), packet.getY(), packet.getZ(),
                        packet.getYRot(), packet.getXRot(), false));
            } else if (type == ClientboundSystemChatPacket.class) {
                if (new ClientboundSystemChatPacket(in).content().getContents() instanceof TranslatableContents text) {
                    said = text.getKey();
                }
            } else if (type == ClientboundDisconnectPacket.class) {
                lost = "kicked: " + in.readUtf(262144);
            }
        }
    }

    private void count(String kind, int size) {
        Tally tally = tallies.computeIfAbsent(kind, k -> new Tally());
        tally.packets.incrementAndGet();
        tally.bytes.addAndGet(size);
    }

    private void blockEntity(BlockPos pos, BlockEntityType<?> type, CompoundTag tag) {
        if (tag == null) {
            return;
        }
        if (type == NdiDisplays.CHAIN_HOIST_BE.get()) {
            chains.put(pos, tag.getFloat("Chain"));
        } else if (tag.contains("DmxDimmer")) {
            dimmers.put(pos, tag.getInt("DmxDimmer"));
        }
    }

    private void desktop(FriendlyByteBuf in) {
        var packet = dev.nano.ndidisplays.net.ComputerDesktopPacket.decode(in);
        if (packet.key().isEmpty()) {
            desktopsWhole.incrementAndGet();
        } else if (packet.data().length == 0) {
            desktop.remove(packet.key());
        } else {
            desktop.put(packet.key(), packet.data());
        }
    }

    private void ours(int kind, FriendlyByteBuf in) {
        if (kind == SCREEN_DMX) {
            ScreenDmxPacket packet = ScreenDmxPacket.decode(in);
            for (long panel : packet.panels()) {
                dimmers.put(BlockPos.of(panel), packet.dimmer());
            }
        } else if (kind == UPLOAD) {
            RelayUploadPacket packet = RelayUploadPacket.decode(in);
            uploads.put(packet.name(), packet.active());
            askedForSound = packet.audio();
        } else if (kind == AUDIO) {
            soundsHeard++;
        } else if (kind == CHUNK) {
            RelayChunkPacket chunk = RelayChunkPacket.decode(in);
            if (partialId.getOrDefault(chunk.name(), -1) != chunk.frameId()) {
                partialId.put(chunk.name(), chunk.frameId());
                partial.put(chunk.name(), new byte[chunk.count()][]);
            }
            byte[][] parts = partial.get(chunk.name());
            parts[chunk.index()] = chunk.data();
            int total = 0;
            for (byte[] part : parts) {
                if (part == null) {
                    return;
                }
                total += part.length;
            }
            byte[] whole = new byte[total];
            int at = 0;
            for (byte[] part : parts) {
                System.arraycopy(part, 0, whole, at, part.length);
                at += part.length;
            }
            // As a real client does: the server paces the next frames by these.
            send(new RelayAckPacket(chunk.name(), chunk.frameId()));
            FrameSink to = sink;
            if (to != null) {
                to.frame(this, chunk.name(), chunk.frameId(), whole);
            }
        }
    }
}
