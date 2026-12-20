package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.ChainHoistBlockEntity;
import dev.nano.ndidisplays.block.LedPanelBlock;
import dev.nano.ndidisplays.block.LedPanelBlockEntity;
import dev.nano.ndidisplays.block.NdiRouterBlockEntity;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.client.render.LedWallBaker;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import me.walkerknapp.devolay.DevolayFrameFourCCType;
import me.walkerknapp.devolay.DevolaySender;
import me.walkerknapp.devolay.DevolayVideoFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** The heavy corners: big walls under DMX, a router with nothing to show, 4K video, shader pack walls. */
final class Load {

    private static final int WIDE = 20;
    private static final int HIGH = 10;
    private static final BlockPos CORNER = Scenarios.STAGE.offset(-10, 0, 6);

    private static final long[] TIMES = new long[100_000];
    private static volatile int count = -1;
    private static long last;
    private static boolean listening;
    private static volatile LedPanelBlockEntity baking;

    private Load() {
    }

    static void register(List<Engine.Scenario> all) {
        all.add(new Engine.Scenario("load.dmx-wall", Load::dmxWall));
        all.add(new Engine.Scenario("load.router-without-source", Load::router));
        all.add(new Engine.Scenario("load.4k-video", Load::video));
        all.add(new Engine.Scenario("load.shader-pack-wall", Load::baker));
        all.add(new Engine.Scenario("load.hoists", Load::hoists));
    }

    private static void onFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            LedPanelBlockEntity be = baking;
            if (be != null) {
                LedWallBaker.request(be);
            }
            long now = System.nanoTime();
            int n = count;
            if (n >= 0 && n < TIMES.length) {
                TIMES[n] = now - last;
                count = n + 1;
            }
            last = now;
        }
    }

    private static double[] measure(Engine e, String what) {
        if (!listening) {
            listening = true;
            MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, TickEvent.RenderTickEvent.class, Load::onFrame);
        }
        limit(e, 260);
        e.ticks(60);
        count = 0;
        Engine.sleep(6000);
        int n = count;
        count = -1;
        limit(e, 120);
        long[] times = Arrays.copyOf(TIMES, n);
        Arrays.sort(times);
        double mean = Arrays.stream(times).average().orElse(0) / 1e6;
        double worst = Arrays.stream(times, n - Math.max(1, n / 100), n).average().orElse(0) / 1e6;
        double longest = n == 0 ? 0 : times[n - 1] / 1e6;
        Testkit.LOG.info("[testkit] load: {}", String.format(Locale.ROOT,
                "%s: %.2f ms a frame, worst 1%% %.2f ms, longest %.1f ms", what, mean, worst, longest));
        return new double[]{mean, worst, longest};
    }

    private static void limit(Engine e, int fps) {
        e.client(() -> {
            e.mc.options.framerateLimit().set(fps);
            e.mc.getWindow().setFramerateLimit(fps);
        });
    }

    private static void wall(Engine e, String source, int pattern) {
        e.server(() -> {
            for (BlockPos pos : panels()) {
                Scenarios.level(e).setBlock(pos, NdiDisplays.LED_PANEL.get().defaultBlockState()
                        .setValue(LedPanelBlock.FACING, Direction.NORTH), 3);
            }
            for (BlockPos pos : panels()) {
                var be = panel(Scenarios.level(e), pos);
                be.applyConfig(source, be.getPixelsPerBlock(), 1, be.getGamma(), pattern);
                be.setChanged();
                Scenarios.level(e).sendBlockUpdated(pos, be.getBlockState(), be.getBlockState(), 3);
            }
        });
        e.ticks(60);
    }

    private static List<BlockPos> panels() {
        return BlockPos.betweenClosedStream(CORNER, CORNER.offset(WIDE - 1, HIGH - 1, 0)).map(BlockPos::immutable).toList();
    }

    private static LedPanelBlockEntity panel(net.minecraft.world.level.Level level, BlockPos pos) {
        return (LedPanelBlockEntity) level.getBlockEntity(pos);
    }

    private static void dmxWall(Engine e) {
        Scenarios.home(e);
        wall(e, "Before", 1);
        e.server(() -> {
            for (BlockPos pos : panels()) {
                panel(Scenarios.level(e), pos).dmx().setSlot(1, "From the desk");
            }
        });
        for (boolean all : new boolean[]{false, true}) {
            long[] spent = new long[1];
            for (int i = 0; i < 40; i++) {
                int dimmer = 255 - i * 4;
                e.server(() -> {
                    long from = System.nanoTime();
                    for (BlockPos pos : all ? panels() : panels().subList(0, 1)) {
                        panel(Scenarios.level(e), pos).applyDmxFrame(dimmer, 40);
                    }
                    spent[0] += System.nanoTime() - from;
                });
                e.ticks(1);
            }
            Testkit.LOG.info("[testkit] load: {}", String.format(Locale.ROOT, "DMX fade on %d panels, %s patched: %.3f ms a frame",
                    WIDE * HIGH, all ? "all" : "one", spent[0] / 40e6));
            e.ticks(10);
            everywhere(e, 99);
        }
        // A panel changed by hand goes back to what the desk says, as it always did.
        e.server(() -> {
            panel(Scenarios.level(e), CORNER).dmx().setDimmer(7);
            panel(Scenarios.level(e), CORNER).applyDmxFrame(99, 40);
            panel(Scenarios.level(e), CORNER.offset(3, 3, 0)).applyDmxFrame(12, 40);
            panel(Scenarios.level(e), CORNER).applyDmxFrame(99, 40);
        });
        e.ticks(10);
        everywhere(e, 99);
        Scenarios.home(e);
    }

    private static void everywhere(Engine e, int dimmer) {
        for (boolean client : new boolean[]{false, true}) {
            Runnable look = () -> {
                for (BlockPos pos : panels()) {
                    var be = panel(client ? e.mc.level : Scenarios.level(e), pos);
                    e.check(be.dmx().getDimmer() == dimmer && be.getSourceName().equals("From the desk") && be.getTestPattern() == 0,
                            (client ? "client" : "server") + " panel " + pos + " is at " + be.dmx().getDimmer()
                                    + " '" + be.getSourceName() + "' pattern " + be.getTestPattern());
                }
            };
            if (client) {
                e.client(look);
            } else {
                e.server(look);
            }
        }
    }

    private static void router(Engine e) {
        needNdi();
        Scenarios.home(e);
        measure(e, "no router");
        e.server(() -> {
            var level = Scenarios.level(e);
            for (int i = 0; i < 4; i++) {
                BlockPos at = Scenarios.STAGE.offset(i * 2, 0, 0);
                level.setBlock(at, NdiDisplays.NDI_ROUTER.get().defaultBlockState(), 3);
                var be = (NdiRouterBlockEntity) level.getBlockEntity(at);
                be.applyConfig("Load router " + i, "No such source anywhere");
                be.setChanged();
                level.sendBlockUpdated(at, be.getBlockState(), be.getBlockState(), 3);
            }
        });
        double[] with = measure(e, "4 routers without a source");
        e.check(with[2] < 250, "a router looking for its source held the game for " + with[2] + " ms");
        Scenarios.home(e);
    }

    private static void video(Engine e) {
        needNdi();
        Scenarios.home(e);
        wall(e, "Load 4K", 1);
        measure(e, "wall, no video");
        int w = 3840;
        int h = 2160;
        AtomicBoolean on = new AtomicBoolean(true);
        AtomicBoolean green = new AtomicBoolean();
        Thread sender = new Thread(() -> {
            // One buffer per colour, left red / right blue, so a torn or shifted picture shows.
            ByteBuffer[] pictures = new ByteBuffer[2];
            for (int p = 0; p < 2; p++) {
                pictures[p] = MemoryUtil.memAlloc(w * h * 4);
                for (int i = 0; i < w * h; i++) {
                    pictures[p].putInt(i * 4, p == 1 ? 0xFF00FF00 : i % w < w / 2 ? 0xFFFF0000 : 0xFF0000FF);
                }
            }
            try (DevolaySender out = new DevolaySender("Load 4K", null, true, false);
                 DevolayVideoFrame frame = new DevolayVideoFrame()) {
                frame.setResolution(w, h);
                frame.setFourCCType(DevolayFrameFourCCType.BGRX);
                frame.setLineStride(w * 4);
                frame.setFrameRate(60, 1);
                while (on.get()) {
                    frame.setData(pictures[green.get() ? 1 : 0]);
                    out.sendVideoFrame(frame);
                }
            } finally {
                MemoryUtil.memFree(pictures[0]);
                MemoryUtil.memFree(pictures[1]);
            }
        }, "load-4k");
        sender.setDaemon(true);
        sender.start();
        try {
            wall(e, "Load 4K", 0);
            e.until("4K video", 30, () -> NdiManager.acquire("Load 4K").getVideoWidth() == w);
            measure(e, "wall with 4K video at 60");
            e.client(() -> {
                int[] left = texel(NdiManager.acquire("Load 4K").getTextureId(), 0, 0.25);
                int[] right = texel(NdiManager.acquire("Load 4K").getTextureId(), 0, 0.75);
                e.check(left[0] > 200 && left[2] < 60 && right[2] > 200 && right[0] < 60,
                        "left " + Arrays.toString(left) + " right " + Arrays.toString(right));
            });
            green.set(true);
            e.until("the next picture", 10, () -> {
                int[] c = texel(NdiManager.acquire("Load 4K").getTextureId(), 0, 0.25);
                return c[1] > 200 && c[0] < 60;
            });
        } finally {
            on.set(false);
            try {
                sender.join(5000);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
        Scenarios.home(e);
    }

    /** What a shader pack makes the wall do, without needing a pack: ask for its texture every frame. */
    private static void baker(Engine e) {
        Scenarios.home(e);
        wall(e, "", 4);
        measure(e, "shader pack wall, not drawn");
        LedPanelBlockEntity anchor = e.client(() -> panels().stream().map(p -> panel(e.mc.level, p))
                .filter(LedPanelBlockEntity::isRenderAnchor).findFirst().orElseThrow());
        try {
            baking = anchor;
            e.ticks(10);
            long before = LedWallBaker.drawn();
            measure(e, "shader pack wall, still picture");
            long drawn = LedWallBaker.drawn() - before;
            e.check(drawn <= 10, "a still picture was drawn " + drawn + " times");
            for (int[] step : new int[][]{{4, 0}, {5, 1}, {6, 2}}) {
                e.server(() -> panels().forEach(pos -> {
                    var be = panel(Scenarios.level(e), pos);
                    be.applyConfig("", be.getPixelsPerBlock(), 1, be.getGamma(), step[0]);
                    Scenarios.level(e).sendBlockUpdated(pos, be.getBlockState(), be.getBlockState(), 3);
                }));
                e.ticks(10);
                int[] c = e.client(() -> {
                    var at = LedWallBaker.request(anchor);
                    return texel(Minecraft.getInstance().getTextureManager().getTexture(at).getId(), -1, 0.5);
                });
                e.check(c[step[1]] > 30 && c[(step[1] + 1) % 3] < c[step[1]] / 4,
                        "pattern " + step[0] + " bakes as " + Arrays.toString(c));
            }
        } finally {
            baking = null;
        }
        Scenarios.home(e);
    }

    /** Red, green, blue halfway up a texture; mip -1 is its last one, the average of it all. */
    private static int[] texel(int texture, int mip, double across) {
        com.mojang.blaze3d.platform.GlStateManager._bindTexture(texture);
        int w = GL11C.glGetTexLevelParameteri(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_TEXTURE_WIDTH);
        int h = GL11C.glGetTexLevelParameteri(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_TEXTURE_HEIGHT);
        if (w <= 0 || h <= 0) {
            return new int[3];
        }
        int level = mip >= 0 ? mip : 31 - Integer.numberOfLeadingZeros(Math.max(w, h));
        int lw = Math.max(1, w >> level);
        int lh = Math.max(1, h >> level);
        ByteBuffer data = MemoryUtil.memAlloc(lw * lh * 4);
        try {
            GL11C.glPixelStorei(GL11C.GL_PACK_ROW_LENGTH, 0);
            GL11C.glPixelStorei(GL11C.GL_PACK_SKIP_ROWS, 0);
            GL11C.glPixelStorei(GL11C.GL_PACK_SKIP_PIXELS, 0);
            GL11C.glPixelStorei(GL11C.GL_PACK_ALIGNMENT, 4);
            GL11C.glGetTexImage(GL11C.GL_TEXTURE_2D, level, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, data);
            int at = (lh / 2 * lw + (int) (across * lw)) * 4;
            return new int[]{data.get(at) & 255, data.get(at + 1) & 255, data.get(at + 2) & 255};
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    private static void needNdi() {
        if (!NdiManager.isAvailable()) {
            throw new Scenarios.Skip("no NDI runtime");
        }
    }

    private static ChainHoistBlockEntity hoist(net.minecraft.world.level.Level level, BlockPos pos) {
        return (ChainHoistBlockEntity) level.getBlockEntity(pos);
    }

    /** A truss on four motors: what it costs parked, what it sends on the move, and that it still behaves. */
    private static void hoists(Engine e) {
        Scenarios.home(e);
        BlockPos truss = Scenarios.STAGE.offset(-4, 2, 4);
        List<BlockPos> motors = List.of(truss.offset(0, 9, 0), truss.offset(8, 9, 0), truss.offset(0, 9, 4), truss.offset(8, 9, 4));
        e.server(() -> {
            for (BlockPos pos : BlockPos.betweenClosed(truss, truss.offset(8, 0, 4))) {
                Scenarios.level(e).setBlock(pos, Blocks.OAK_PLANKS.defaultBlockState(), 3);
            }
            for (BlockPos pos : motors) {
                Scenarios.level(e).setBlock(pos, NdiDisplays.CHAIN_HOIST.get().defaultBlockState(), 3);
            }
        });
        e.ticks(10);
        AtomicInteger packets = new AtomicInteger();
        e.client(() -> e.mc.getConnection().getConnection().channel().pipeline().addBefore("packet_handler", "testkit_count",
                new ChannelInboundHandlerAdapter() {
                    @Override
                    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
                        if (msg instanceof ClientboundBlockEntityDataPacket p && p.getType() == NdiDisplays.CHAIN_HOIST_BE.get()) {
                            packets.incrementAndGet();
                        }
                        super.channelRead(ctx, msg);
                    }
                }));
        try {
            e.server(() -> {
                hoist(Scenarios.level(e), motors.get(0)).commandAttach();
                for (BlockPos pos : motors) {
                    e.check(hoist(Scenarios.level(e), pos).isAttached(), "a motor at " + pos + " does not hold the truss");
                }
            });
            e.ticks(20);
            BlockPos owner = e.server(() -> motors.stream().filter(p -> hoist(Scenarios.level(e), p).isOwner()).findFirst().orElseThrow());

            // Parked: what a tick costs the server.
            double[] parked = new double[1];
            e.server(() -> {
                var level = Scenarios.level(e);
                var be = hoist(level, owner);
                for (int i = 0; i < 3000; i++) {
                    if (i == 1000) {
                        parked[0] = System.nanoTime();
                    }
                    ChainHoistBlockEntity.tick(level, owner, be.getBlockState(), be);
                }
                parked[0] = (System.nanoTime() - parked[0]) / 2000e3;
            });

            // Moving: what it sends, and how far the players' numbers are from the server's.
            float from = e.server(() -> hoist(Scenarios.level(e), owner).getChainLength());
            packets.set(0);
            e.server(() -> ChainHoistBlockEntity.groupMove(motors.stream().map(p -> hoist(Scenarios.level(e), p)).toList(), true));
            e.ticks(20);
            float[] off = new float[1];
            for (int i = 0; i < 20; i++) {
                e.ticks(1);
                float[] there = e.server(() -> chains(e, Scenarios.level(e), motors));
                float[] here = e.client(() -> chains(e, e.mc.level, motors));
                for (int m = 0; m < there.length; m++) {
                    off[0] = Math.max(off[0], Math.abs(there[m] - here[m]));
                }
            }
            int sent = packets.get();
            float moved = from - e.server(() -> hoist(Scenarios.level(e), owner).getChainLength());
            e.check(moved > 0.05F, "the truss does not go up after being parked: " + moved);
            Testkit.LOG.info("[testkit] load: {}", String.format(Locale.ROOT,
                    "truss on 4 motors: parked %.2f us a tick; %d packets in about 40 ticks moving; readout at most %.3f m behind",
                    parked[0], sent, off[0]));
            e.check(off[0] < 0.75F, "the players' readout is " + off[0] + " m off");

            // Stop holds it where it is, and everyone agrees on the numbers. Detach puts it down whole.
            e.server(() -> hoist(Scenarios.level(e), owner).commandStop());
            e.ticks(40);
            float[] there = e.server(() -> chains(e, Scenarios.level(e), motors));
            float[] here = e.client(() -> chains(e, e.mc.level, motors));
            for (int m = 0; m < there.length; m++) {
                e.check(Math.abs(there[m] - here[m]) < 0.01F, "stopped, motor " + m + " reads " + here[m] + " for " + there[m]);
            }
            e.server(() -> hoist(Scenarios.level(e), owner).commandDetach());
            e.ticks(20);
            long planks = e.server(() -> BlockPos.betweenClosedStream(truss.offset(0, -1, 0), truss.offset(8, 9, 4))
                    .filter(p -> Scenarios.level(e).getBlockState(p).is(Blocks.OAK_PLANKS)).count());
            e.check(planks == 45, "the truss came down as " + planks + " of 45 blocks");
        } finally {
            e.client(() -> e.mc.getConnection().getConnection().channel().pipeline().remove("testkit_count"));
        }
    }

    private static float[] chains(Engine e, net.minecraft.world.level.Level level, List<BlockPos> motors) {
        float[] out = new float[motors.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = hoist(level, motors.get(i)).getChainLength();
        }
        return out;
    }
}
