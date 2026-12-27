package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.activecam.ActiveCamHeadMode;
import dev.nano.ndidisplays.activecam.ActiveCamMenu;
import dev.nano.ndidisplays.activecam.ActiveCamMode;
import dev.nano.ndidisplays.block.ActiveCamControllerBlockEntity;
import dev.nano.ndidisplays.block.ChainHoistBlockEntity;
import dev.nano.ndidisplays.block.LedPanelBlock;
import dev.nano.ndidisplays.block.LedPanelBlockEntity;
import dev.nano.ndidisplays.net.ActiveCamActionPacket;
import dev.nano.ndidisplays.net.ActiveCamInputPacket;
import dev.nano.ndidisplays.net.ChainHoistCommandPacket;
import dev.nano.ndidisplays.net.RelayChunkPacket;
import dev.nano.ndidisplays.net.RelayOfferPacket;
import dev.nano.ndidisplays.net.RelaySubscribePacket;
import dev.nano.ndidisplays.relay.RelayCodec;
import io.netty.channel.nio.NioEventLoopGroup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The dedicated server's side of the test engine: a real server with a crowd of {@link Bot}s on it.
 * See {@code tools/testserver.py}.
 */
final class Crowd {

    private static final int PLAYERS = Integer.getInteger("ndidisplays.testkit.players", 10);
    private static final BlockPos WALL = new BlockPos(-10, -58, 12);
    private static final BlockPos RIG = new BlockPos(-22, -56, -24);
    private static final BlockPos DESK = new BlockPos(0, -60, 24);
    private static final String SOURCE = "TESTKIT (Crowd)";

    private static final Path REPORT = Path.of("testkit", "report.json");

    private interface Body {
        void run() throws Exception;
    }

    private final MinecraftServer server;
    private final List<Bot> bots = new ArrayList<>();
    private final NioEventLoopGroup loop = new NioEventLoopGroup(2);
    private final Queue<String> problems = new ConcurrentLinkedQueue<>();
    private final Map<String, String[]> results = new LinkedHashMap<>();
    private final AtomicLong ticks = new AtomicLong();
    private final long[] spent = new long[20 * 120];
    private volatile int measured = -1;
    private long tickStart;

    private Crowd(MinecraftServer server) {
        this.server = server;
    }

    static void start() {
        MinecraftForge.EVENT_BUS.addListener((ServerStartedEvent event) -> {
            Crowd crowd = new Crowd(event.getServer());
            MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, TickEvent.ServerTickEvent.class, crowd::tickStarts);
            MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, TickEvent.ServerTickEvent.class, crowd::tickEnds);
            LogWatch.start(crowd.problems::add);
            Thread thread = new Thread(crowd::main, "ndi-testkit");
            thread.setDaemon(true);
            thread.start();
        });
    }

    private void tickStarts(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            tickStart = System.nanoTime();
        }
    }

    private void tickEnds(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            int n = measured;
            if (n >= 0 && n < spent.length) {
                spent[n] = System.nanoTime() - tickStart;
                measured = n + 1;
            }
            ticks.incrementAndGet();
        }
    }

    // ------------------------------------------------------------------ steps

    private <T> T onServer(Callable<T> job) throws Exception {
        CompletableFuture<T> done = new CompletableFuture<>();
        server.execute(() -> {
            try {
                done.complete(job.call());
            } catch (Throwable t) {
                done.completeExceptionally(t);
            }
        });
        return done.get(60, TimeUnit.SECONDS);
    }

    private void ticks(int n) throws Exception {
        long until = ticks.get() + n;
        until("the server to tick", 60, () -> ticks.get() >= until);
    }

    private void until(String what, int seconds, Callable<Boolean> condition) throws Exception {
        long deadline = System.nanoTime() + seconds * 1_000_000_000L;
        while (!condition.call()) {
            if (System.nanoTime() > deadline) {
                throw new IllegalStateException("gave up waiting for " + what);
            }
            Thread.sleep(5);
        }
    }

    private void check(boolean ok, String message) {
        if (!ok) {
            problems.add(message);
        }
    }

    private static void say(String format, Object... args) {
        Testkit.LOG.info("[testkit] server: {}", String.format(Locale.ROOT, format, args));
    }

    private void measure() {
        bots.forEach(Bot::forget);
        measured = 0;
    }

    /** What the phase since {@link #measure} cost the server and each player. */
    private void tell(String what, String... kinds) {
        int n = measured;
        measured = -1;
        long[] times = Arrays.copyOf(spent, n);
        Arrays.sort(times);
        StringBuilder out = new StringBuilder();
        for (String kind : kinds) {
            out.append(String.format(Locale.ROOT, "; %s %.0f packets, %.1f KB", kind,
                    bots.stream().mapToLong(b -> b.packets(kind)).average().orElse(0),
                    bots.stream().mapToLong(b -> b.bytes(kind)).average().orElse(0) / 1024));
        }
        say("%s: tick %.2f ms, longest %.1f ms; each player: %.1f KB in %d ticks%s", what,
                Arrays.stream(times).average().orElse(0) / 1e6, n == 0 ? 0 : times[n - 1] / 1e6,
                bots.stream().mapToLong(b -> b.wire.get()).average().orElse(0) / 1024, n, out);
        for (Bot bot : bots) {
            check(bot.lost == null, bot.name + " is gone: " + bot.lost);
        }
    }

    private static void memory(String when) throws Exception {
        System.gc();
        Thread.sleep(200);
        Runtime rt = Runtime.getRuntime();
        String process = Files.isReadable(Path.of("/proc/self/status"))
                ? Files.readAllLines(Path.of("/proc/self/status")).stream().filter(l -> l.startsWith("VmRSS"))
                .map(l -> Long.parseLong(l.replaceAll("\\D", "")) / 1024 + " MB in all").findFirst().orElse("") : "";
        say("memory %s: %d MB in use, %s", when, (rt.totalMemory() - rt.freeMemory()) >> 20, process);
    }

    // ------------------------------------------------------------------ main

    private void main() {
        boolean failed = false;
        Map<String, Body> all = new LinkedHashMap<>();
        all.put("server.join", this::join);
        all.put("server.wall", this::wall);
        all.put("server.hoists", this::hoists);
        all.put("server.activecam.take", this::takeTwice);
        all.put("server.activecam.busy", this::secondPilot);
        all.put("server.activecam.dropout", this::pilotComesBack);
        all.put("server.activecam.menu", this::activeCamMenu);
        all.put("server.relay", this::relay);
        all.put("server.computer", this::computer);
        all.put("server.leave", this::leave);
        try {
            Files.createDirectories(REPORT.getParent());
            for (Map.Entry<String, Body> scenario : all.entrySet()) {
                boolean ok = runOne(scenario.getKey(), scenario.getValue());
                failed |= !ok;
                if (!ok && scenario.getKey().equals("server.join")) {
                    break;
                }
            }
            LogWatch.report(REPORT, true, 0, results);
        } catch (Throwable t) {
            Testkit.LOG.error("[testkit] engine died", t);
        }
        Testkit.LOG.info("[testkit] finished, {}", failed ? "something failed" : "all passed");
        loop.shutdownGracefully();
        server.halt(false);
    }

    private boolean runOne(String name, Body body) throws Exception {
        Testkit.LOG.info("[testkit] >>> {}", name);
        problems.clear();
        results.put(name, new String[]{"RUNNING", "0", ""});
        LogWatch.report(REPORT, false, 0, results);
        long from = System.nanoTime();
        try {
            body.run();
        } catch (Throwable t) {
            problems.add(LogWatch.trace(t));
        }
        boolean ok = problems.isEmpty();
        results.put(name, new String[]{ok ? "PASS" : "FAIL", String.valueOf((System.nanoTime() - from) / 1_000_000L),
                String.join("\n", new LinkedHashSet<>(problems))});
        Testkit.LOG.info("[testkit] <<< {} {}", name, ok ? "PASS" : "FAIL");
        LogWatch.report(REPORT, false, 0, results);
        return ok;
    }

    // ------------------------------------------------------------------ scenarios

    private Bot enter(String name, int x) throws Exception {
        return enter(new Bot(name), x);
    }

    private Bot enter(Bot bot, int x) throws Exception {
        String name = bot.name;
        bot.connect(loop, server.getPort());
        until(name + " to join", 40, () -> {
            if (bot.lost != null) {
                throw new IllegalStateException(name + " could not join: " + bot.lost);
            }
            return bot.playing && player(bot) != null;
        });
        place(bot, x);
        return bot;
    }

    private ServerPlayer player(Bot bot) {
        return server.getPlayerList().getPlayerByName(bot.name);
    }

    private void place(Bot bot, int x) throws Exception {
        onServer(() -> {
            player(bot).setGameMode(GameType.CREATIVE);
            player(bot).teleportTo(server.overworld(), x + 0.5, -60, 0.5, 0, 0);
            return null;
        });
        until(bot.name + " to arrive", 20, () -> onServer(() ->
                server.overworld().getChunkSource().chunkMap.getPlayers(new net.minecraft.world.level.ChunkPos(x >> 4, 0), false)
                        .contains(player(bot))));
    }

    private void join() throws Exception {
        memory("before anyone joins");
        for (int i = 0; i < PLAYERS; i++) {
            bots.add(enter("Crowd" + i, i - PLAYERS / 2));
        }
        ticks(100);
        measure();
        ticks(100);
        tell(PLAYERS + " players, nothing going on");
        memory("with " + PLAYERS + " players");
    }

    /** A DMX fade on a patched LED wall, with one player too far away to see it. */
    private void wall() throws Exception {
        ServerLevel level = server.overworld();
        List<BlockPos> panels = BlockPos.betweenClosedStream(WALL, WALL.offset(19, 9, 0)).map(BlockPos::immutable).toList();
        onServer(() -> {
            for (BlockPos pos : panels) {
                level.setBlock(pos, NdiDisplays.LED_PANEL.get().defaultBlockState().setValue(LedPanelBlock.FACING, Direction.NORTH), 3);
            }
            return null;
        });
        Bot far = bots.get(bots.size() - 1);
        place(far, 1000);
        ticks(40);
        far.dimmers.clear();
        measure();
        for (int i = 0; i < 100; i++) {
            int dimmer = 250 - i * 2;
            onServer(() -> {
                panels.forEach(pos -> ((LedPanelBlockEntity) level.getBlockEntity(pos)).applyDmxFrame(dimmer, 0));
                return null;
            });
            ticks(1);
        }
        ticks(10);
        tell("DMX fade on 200 panels", "screens", "blocks");
        check(far.dimmers.isEmpty(), "a player 1000 blocks away is told about the wall");
        place(far, 4);
        until("the wall to reach who comes back", 20, () -> far.dimmers.size() >= panels.size());
        for (Bot bot : bots) {
            long wrong = panels.stream().filter(pos -> bot.dimmers.getOrDefault(pos, -1) != 52).count();
            check(wrong == 0, bot.name + " sees " + wrong + " of 200 panels at the wrong level");
        }
    }

    /** Four trusses on four motors each, run by four players from their pendants. */
    private void hoists() throws Exception {
        ServerLevel level = server.overworld();
        List<List<BlockPos>> rigs = new ArrayList<>();
        onServer(() -> {
            for (int r = 0; r < 4; r++) {
                BlockPos truss = RIG.offset(r * 12, 0, 0);
                for (BlockPos pos : BlockPos.betweenClosed(truss, truss.offset(8, 0, 4))) {
                    level.setBlock(pos, Blocks.OAK_PLANKS.defaultBlockState(), 3);
                }
                List<BlockPos> motors = List.of(truss.offset(0, 9, 0), truss.offset(8, 9, 0), truss.offset(0, 9, 4), truss.offset(8, 9, 4));
                motors.forEach(pos -> level.setBlock(pos, NdiDisplays.CHAIN_HOIST.get().defaultBlockState(), 3));
                rigs.add(motors);
            }
            return null;
        });
        List<BlockPos> all = rigs.stream().flatMap(List::stream).toList();
        ticks(10);
        for (int r = 0; r < 4; r++) {
            Bot rigger = bots.get(r % bots.size());
            for (BlockPos motor : rigs.get(r)) {
                rigger.send(ChainHoistCommandPacket.configure(motor, 0, 16, 0.5F, "truss " + r));
            }
            rigger.send(ChainHoistCommandPacket.of(rigs.get(r).get(0), ChainHoistCommandPacket.Action.ATTACH));
        }
        ticks(20);
        check(onServer(() -> all.stream().allMatch(pos -> hoist(level, pos).isAttached())), "not every motor holds its truss");
        measure();
        ticks(100);
        tell("4 parked trusses", "blocks");
        float before = onServer(() -> hoist(level, all.get(0)).getChainLength());
        measure();
        for (int r = 0; r < 4; r++) {
            bots.get(r % bots.size()).send(ChainHoistCommandPacket.of(rigs.get(r).get(0), ChainHoistCommandPacket.Action.GROUP_UP));
        }
        ticks(80);
        tell("4 trusses going up", "blocks");
        for (int r = 0; r < 4; r++) {
            bots.get(r % bots.size()).send(ChainHoistCommandPacket.of(rigs.get(r).get(0), ChainHoistCommandPacket.Action.GROUP_STOP));
        }
        ticks(20);
        float[] there = onServer(() -> {
            float[] out = new float[all.size()];
            for (int i = 0; i < out.length; i++) {
                out[i] = hoist(level, all.get(i)).getChainLength();
            }
            return out;
        });
        check(before - there[0] > 0.5F, "the trusses did not go up: " + before + " to " + there[0]);
        for (Bot bot : bots) {
            for (int i = 0; i < there.length; i++) {
                float here = bot.chains.getOrDefault(all.get(i), -1F);
                check(Math.abs(here - there[i]) < 0.01F, bot.name + " reads " + here + " on a motor at " + there[i]);
            }
        }
    }

    private static ChainHoistBlockEntity hoist(ServerLevel level, BlockPos pos) {
        return (ChainHoistBlockEntity) level.getBlockEntity(pos);
    }

    /** A cable camera in the air, its four winches and its desk on the floor. */
    private ActiveCamControllerBlockEntity hangCamera() throws Exception {
        ServerLevel level = server.overworld();
        ActiveCamControllerBlockEntity desk = onServer(() -> {
            for (BlockPos winch : winches()) {
                level.setBlock(winch, NdiDisplays.CAMERA_WINCH.get().defaultBlockState(), 3);
            }
            level.setBlock(DESK, NdiDisplays.ACTIVE_CAM_CONTROLLER.get().defaultBlockState(), 3);
            var be = (ActiveCamControllerBlockEntity) level.getBlockEntity(DESK);
            be.bindWinches(winches());
            return be;
        });
        until("the cable camera to hang", 10, () -> onServer(() -> Math.abs(desk.pose().y - desk.getWorkingHeight()) < 0.01));
        return desk;
    }

    private static BlockPos[] winches() {
        return new BlockPos[]{DESK.offset(-8, 15, 2), DESK.offset(8, 15, 2), DESK.offset(-8, 15, 14), DESK.offset(8, 15, 14)};
    }

    private void takeCameraDown() throws Exception {
        onServer(() -> {
            server.overworld().removeBlock(DESK, false);
            for (BlockPos winch : winches()) {
                server.overworld().removeBlock(winch, false);
            }
            return null;
        });
        ticks(5);
    }

    private void press(Bot bot, ActiveCamActionPacket.Action action) throws Exception {
        bot.send(new ActiveCamActionPacket(DESK, action));
        ticks(5);
    }

    private Vec3 where(Bot bot) throws Exception {
        return onServer(() -> player(bot).position());
    }

    private boolean flies(ActiveCamControllerBlockEntity desk, Bot bot) throws Exception {
        return onServer(() -> player(bot).getUUID().equals(desk.getOperatorId()) && player(bot).isPassenger());
    }

    private void checkBack(Bot bot, Vec3 from) throws Exception {
        Vec3 to = where(bot);
        check(to.distanceTo(from) < 1, bot.name + " took the camera at " + from + " and is let go at " + to);
    }

    /** Taking a camera one already flies, as the menu's button did by asking twice. */
    private void takeTwice() throws Exception {
        ActiveCamControllerBlockEntity desk = hangCamera();
        try {
            Bot pilot = bots.get(1);
            Vec3 from = where(pilot);
            pilot.send(new ActiveCamActionPacket(DESK, ActiveCamActionPacket.Action.TAKE_CONTROL));
            press(pilot, ActiveCamActionPacket.Action.TAKE_CONTROL);
            check(flies(desk, pilot), pilot.name + " does not fly the camera");
            press(pilot, ActiveCamActionPacket.Action.RELEASE_CONTROL);
            checkBack(pilot, from);
        } finally {
            takeCameraDown();
        }
    }

    /** A second player wants the camera while someone flies it, and after that pilot dropped out. */
    private void secondPilot() throws Exception {
        ActiveCamControllerBlockEntity desk = hangCamera();
        try {
            Bot pilot = bots.get(1);
            Bot other = bots.get(2);
            Vec3 from = where(pilot);
            Vec3 otherFrom = where(other);
            press(pilot, ActiveCamActionPacket.Action.TAKE_CONTROL);
            check(flies(desk, pilot), pilot.name + " does not fly the camera");
            other.said = null;
            press(other, ActiveCamActionPacket.Action.TAKE_CONTROL);
            check(flies(desk, pilot), other.name + " took the camera " + pilot.name + " was flying");
            check(!onServer(() -> player(other).isPassenger()), other.name + " sits on a camera someone else flies");
            check("gui.ndidisplays.activecam.busy".equals(other.said), other.name + " is not told why: " + other.said);
            press(other, ActiveCamActionPacket.Action.RELEASE_CONTROL);
            check(flies(desk, pilot), other.name + " let go of the camera " + pilot.name + " was flying");
            checkBack(other, otherFrom);
            press(pilot, ActiveCamActionPacket.Action.RELEASE_CONTROL);
            checkBack(pilot, from);
            // Right after taking it, when the seat still holds its rider, and later on.
            for (int flown : new int[]{0, 60}) {
                Bot gone = enter("Pilot" + flown, 0);
                press(gone, ActiveCamActionPacket.Action.TAKE_CONTROL);
                check(flies(desk, gone), gone.name + " does not fly the camera");
                ticks(flown);
                gone.leave();
                until(gone.name + " to be gone", 20, () -> player(gone) == null);
                otherFrom = where(other);
                press(other, ActiveCamActionPacket.Action.TAKE_CONTROL);
                check(flies(desk, other), "nobody can fly the camera since " + gone.name + " dropped out");
                press(other, ActiveCamActionPacket.Action.RELEASE_CONTROL);
                checkBack(other, otherFrom);
            }
        } finally {
            takeCameraDown();
        }
    }

    /** A pilot's connection drops, the desk goes on, and the pilot comes back. */
    private void pilotComesBack() throws Exception {
        ActiveCamControllerBlockEntity desk = hangCamera();
        try {
            for (int flown : new int[]{0, 60}) {
                Bot gone = enter("Dropout" + flown, 0);
                Vec3 from = where(gone);
                press(gone, ActiveCamActionPacket.Action.TAKE_CONTROL);
                check(flies(desk, gone), gone.name + " does not fly the camera");
                ticks(flown);
                gone.leave();
                until(gone.name + " to be gone", 20, () -> player(gone) == null);
                ticks(5);
                Bot back = new Bot(gone.name);
                back.connect(loop, server.getPort());
                until(gone.name + " to come back", 40, () -> back.playing && player(back) != null);
                check(!onServer(() -> player(back).isPassenger()), gone.name + " sits on a camera after coming back");
                checkBack(back, from);
                ticks(5);
                long gondolas = onServer(() -> java.util.stream.StreamSupport.stream(server.overworld().getAllEntities().spliterator(), false)
                        .filter(e -> e.getType() == NdiDisplays.ACTIVE_CAM.get()).count());
                check(gondolas == 1, gondolas + " cameras hang from one desk after " + gone.name + " came back");
                back.leave();
                until(gone.name + " to leave", 20, () -> player(back) == null);
            }
        } finally {
            takeCameraDown();
        }
    }

    /** Brings a player's own copy of a block up to date, as the server's block packet does. */
    private void resend(BlockEntity block, BlockEntity copy) throws Exception {
        onServer(() -> {
            copy.setLevel(block.getLevel());
            copy.load(block.getUpdateTag());
            return null;
        });
    }

    /** A menu left open while the camera is flown and set by others, then applied. */
    private void activeCamMenu() throws Exception {
        ActiveCamControllerBlockEntity desk = hangCamera();
        try {
            Bot pilot = bots.get(1);
            Bot other = bots.get(2);
            Bot followed = bots.get(3);
            var target = onServer(() -> player(followed).getUUID());
            onServer(() -> {
                desk.applyConfig("Before", false, 1, 30, desk.getWorkingHeight(), 10, 3, ActiveCamMode.TWO_D,
                        ActiveCamHeadMode.TRACK_TARGET, target);
                return null;
            });
            var seen = new ActiveCamControllerBlockEntity(DESK, desk.getBlockState());
            resend(desk, seen);
            ActiveCamMenu menu = new ActiveCamMenu(seen);
            float top = desk.getWorkingHeight();
            onServer(() -> {
                desk.applyConfig("Before", false, 1, 30, top, 15, 3, ActiveCamMode.TWO_D, ActiveCamHeadMode.TRACK_TARGET, target);
                return null;
            });
            resend(desk, seen);
            press(pilot, ActiveCamActionPacket.Action.TAKE_CONTROL);
            for (int i = 0; i < 10; i++) {
                pilot.send(new ActiveCamInputPacket(DESK, 0, 0, i < 9 ? -1 : 0, 0, 0, 0));
                ticks(1);
            }
            ticks(20);
            float flown = onServer(desk::getWorkingHeight);
            check(flown < top - 2, "the pilot did not bring the camera down: " + top + " to " + flown);
            menu.source = "After";
            other.send(menu.packet());
            ticks(5);
            check("After".equals(onServer(desk::getSourceName)), "the new name did not get there");
            check(target.equals(onServer(desk::trackTarget)), "a new name in the menu made the camera forget who it follows: " + onServer(desk::trackTarget));
            check(onServer(desk::getWorkingHeight) == flown, "a new name in the menu moved the camera from " + flown + " to " + onServer(desk::getWorkingHeight));
            check(onServer(desk::getMaxSpeed) == 15, "a new name in the menu put the speed back to " + onServer(desk::getMaxSpeed));
            press(pilot, ActiveCamActionPacket.Action.RELEASE_CONTROL);
            // What is changed in the menu still counts.
            resend(desk, seen);
            menu = new ActiveCamMenu(seen);
            check(followed.name.equals(menu.targetName), "the menu does not say who is followed: '" + menu.targetName + "'");
            menu.workingHeight = -50;
            menu.targetName = other.name;
            other.send(menu.packet());
            ticks(5);
            check(onServer(desk::getWorkingHeight) == -50, "the height of the menu is not used: " + onServer(desk::getWorkingHeight));
            check(onServer(() -> player(other).getUUID().equals(desk.trackTarget())), "the target of the menu is not used");
            resend(desk, seen);
            menu = new ActiveCamMenu(seen);
            menu.targetName = "";
            other.send(menu.packet());
            ticks(5);
            check(onServer(() -> desk.trackTarget() == null), "the target cannot be cleared");
        } finally {
            takeCameraDown();
        }
    }

    /** One player's video to all the others, one of whom stops keeping up; then the sender leaves. */
    private void relay() throws Exception {
        byte[][] frames = new byte[30][];
        for (int f = 0; f < frames.length; f++) {
            int[] rgb = new int[960 * 540];
            java.util.Random noise = new java.util.Random(f);
            for (int i = 0; i < rgb.length; i++) {
                rgb[i] = ((i % 960 + f * 16) / 4 & 0xFF) * 0x010001 + (noise.nextInt(48) << 8);
            }
            frames[f] = RelayCodec.encodeJpeg(rgb, 960, 540, 0.72F);
        }
        List<Bot> viewers = List.copyOf(bots.subList(1, bots.size()));
        Bot feeder = bots.get(0);
        Bot spare = bots.get(1);
        Bot slow = bots.get(bots.size() - 1);
        Map<Integer, Long> sentAt = new ConcurrentHashMap<>();
        Map<Bot, AtomicInteger> got = new ConcurrentHashMap<>();
        Map<Bot, Integer> newest = new ConcurrentHashMap<>();
        List<Long> delays = java.util.Collections.synchronizedList(new ArrayList<>());
        viewers.forEach(b -> got.put(b, new AtomicInteger()));
        Bot.FrameSink sink = (bot, name, id, jpeg) -> {
            if (!Arrays.equals(jpeg, frames[id % frames.length])) {
                problems.add(bot.name + " got a damaged frame " + id);
            }
            Integer last = newest.put(bot, id);
            if (last != null && last >= id) {
                problems.add(bot.name + " got frame " + id + " after " + last);
            }
            if (bot != slow) {
                delays.add(System.nanoTime() - sentAt.get(id));
            }
            got.get(bot).incrementAndGet();
        };
        viewers.forEach(b -> b.sink = sink);
        feeder.send(new RelayOfferPacket(List.of(SOURCE)));
        until("the server to list the source", 10, () -> feeder.packets("mod") > 0);
        ticks(25);
        // two of them stand near a projector, the rest only see the picture
        List<Bot> hearing = viewers.stream().filter(b -> b != slow).limit(2).toList();
        Runnable subscribe = () -> viewers.forEach(b -> b.send(new RelaySubscribePacket(List.of(SOURCE),
                hearing.contains(b) ? List.of(SOURCE) : List.of())));
        subscribe.run();
        until("the server to ask for the picture", 10, () -> feeder.uploads.getOrDefault(SOURCE, false));
        ticks(25);

        check(feeder.askedForSound, "the sender was not asked for sound");
        byte[] sound = new dev.nano.ndidisplays.relay.RelayAudio.Encoder().encode(new float[1600], 0, 1600);
        memory("before the relay");
        measure();
        int next = 0;
        int[] mark = new int[2];
        for (int phase = 0; phase < 3; phase++) {
            // keeping up, not reading for a while, keeping up again
            slow.read(phase != 1);
            mark[0] = got.get(slow).get();
            for (int i = 0; i < (phase == 1 ? 300 : 150); i++, next++) {
                if (next % 100 == 0) {
                    subscribe.run();
                }
                sentAt.put(next, System.nanoTime());
                upload(feeder, next, frames[next % frames.length]);
                feeder.send(new dev.nano.ndidisplays.net.RelayAudioPacket(SOURCE, 48000, sound));
                Thread.sleep(33);
            }
            mark[1] = got.get(slow).get() - mark[0];
            if (phase == 1) {
                memory("while one player does not keep up");
            }
        }
        Thread.sleep(500);
        long[] sorted = delays.stream().mapToLong(Long::longValue).sorted().toArray();
        tell("relay of " + next + " frames of " + frames[0].length / 1024 + " KB to " + viewers.size() + " players", "relay");
        say("relay: %d to %d frames arrived; the slow player got %d; delay %.1f ms, worst 1%% %.1f ms",
                viewers.stream().filter(b -> b != slow).mapToInt(b -> got.get(b).get()).min().orElse(0),
                viewers.stream().filter(b -> b != slow).mapToInt(b -> got.get(b).get()).max().orElse(0), got.get(slow).get(),
                sorted.length == 0 ? 0 : sorted[sorted.length / 2] / 1e6, sorted.length == 0 ? 0 : sorted[sorted.length * 99 / 100] / 1e6);
        for (Bot bot : viewers) {
            if (bot != slow) {
                check(got.get(bot).get() > next * 9 / 10, bot.name + " got " + got.get(bot).get() + " of " + next + " frames");
            }
        }
        check(newest.getOrDefault(slow, 0) > next - 30, "the slow player never caught up: frame " + newest.get(slow) + " of " + next);
        check(got.get(slow).get() < next, "the slow player was sent everything, so nothing was skipped");

        for (Bot bot : viewers) {
            int due = hearing.contains(bot) ? next : 0;
            check(bot.soundsHeard == due, bot.name + " got " + bot.soundsHeard + " pieces of sound, not " + due);
        }
        viewers.forEach(b -> b.send(new RelaySubscribePacket(List.of(SOURCE), List.of())));
        until("sound to stop with nobody near", 10, () -> !feeder.askedForSound);

        // The sender leaves: another player who has the source takes over.
        spare.send(new RelayOfferPacket(List.of(SOURCE)));
        ticks(25);
        feeder.leave();
        bots.remove(feeder);
        until("another player to take over", 10, () -> spare.uploads.getOrDefault(SOURCE, false));
        viewers.forEach(b -> b.sink = null);
        viewers.forEach(b -> b.send(new RelaySubscribePacket(List.of(), List.of())));
        until("the picture to stop when nobody watches", 10, () -> !spare.uploads.get(SOURCE));
    }

    private static void upload(Bot from, int id, byte[] jpeg) {
        int size = RelayChunkPacket.UPLOAD_CHUNK;
        int count = (jpeg.length + size - 1) / size;
        for (int i = 0; i < count; i++) {
            from.send(new RelayChunkPacket(SOURCE, id, i, count, Arrays.copyOfRange(jpeg, i * size, Math.min(jpeg.length, (i + 1) * size))));
        }
    }

    /** Everyone leaves at once, and someone comes back. */
    /** One player at a computer, everyone else watching; then a late one, a locked one and a flood. */
    private void computer() throws Exception {
        ServerLevel level = server.overworld();
        BlockPos pos = new BlockPos(0, -60, 6);
        onServer(() -> level.setBlock(pos, NdiDisplays.COMPUTER.get().defaultBlockState(), 3));
        Bot at = bots.get(0);
        Bot far = bots.get(bots.size() - 1);
        Bot older = new Bot("Older");
        older.older = true;
        enter(older, 2);
        place(far, 1000);
        ticks(20);
        measure();
        java.util.Random random = new java.util.Random(7);
        byte[] desk = new byte[400];
        for (int i = 0; i < 100; i++) {
            random.nextBytes(desk);
            type(at, pos, "desk", desk.clone());
            ticks(1);
        }
        byte[] paint = new byte[200_000];
        random.nextBytes(paint);
        type(at, pos, "PAINT", paint);
        ticks(20);
        tell("one player at a computer", "desktops");
        for (Bot bot : bots.subList(1, bots.size() - 1)) {
            check(Arrays.equals(bot.desktop.get("desk"), desk) && Arrays.equals(bot.desktop.get("PAINT"), paint),
                    bot.name + " does not see what is on the computer");
        }
        check(at.desktop.isEmpty(), "whoever typed is told what they typed");
        check(far.desktop.isEmpty(), "a player 1000 blocks away is told about the computer");
        type(far, pos, "desk", new byte[]{1});
        ticks(10);
        check(Arrays.equals(bots.get(1).desktop.get("desk"), desk), "a player 1000 blocks away can use the computer");
        check(older.lost == null && older.desktop.isEmpty() && older.packets("desktops") == 0,
                "a player with an older version is told about the computer: " + older.lost);
        older.leave();
        place(far, 4);
        ask(far, pos);
        until("the desktop to reach who comes later", 10, () -> far.desktopsWhole.get() == 1);
        check(Arrays.equals(far.desktop.get("desk"), desk) && Arrays.equals(far.desktop.get("PAINT"), paint),
                "who comes later does not see what is on the computer");
        type(at, pos, "PAINT", new byte[0]);
        ticks(10);
        check(!bots.get(1).desktop.containsKey("PAINT"), "a closed app stays open for the others");

        onServer(() -> {
            var pc = (dev.nano.ndidisplays.block.ComputerBlockEntity) level.getBlockEntity(pos);
            pc.setOwner(player(at).getUUID());
            pc.applyComputerConfig("", pc.getResolution(), pc.getFps(), false, true);
            return null;
        });
        Bot other = bots.get(1);
        type(other, pos, "desk", new byte[]{2});
        ticks(10);
        check(Arrays.equals(bots.get(2).desktop.get("desk"), desk), "someone else can use a locked computer");
        check(other.desktopsWhole.get() == 1, "who may not use it is not shown again what is on it");
        type(at, pos, "desk", new byte[]{3});
        ticks(10);
        check(Arrays.equals(bots.get(2).desktop.get("desk"), new byte[]{3}), "the owner cannot use the locked computer");

        measure();
        for (int i = 0; i < 40; i++) {
            type(at, pos, "PAINT", new byte[400_000]);
        }
        type(at, pos, "PAINT", new byte[700_000]);
        ticks(60);
        tell("the same player sending 16 MB at once", "desktops");
        check(bots.get(1).bytes("desktops") < 9_000_000, "a flood is passed on: " + bots.get(1).bytes("desktops") + " bytes");
        onServer(() -> level.removeBlock(pos, false));
        check(onServer(() -> dev.nano.ndidisplays.computer.SharedDesktops.get(level).parts(pos).isEmpty()),
                "a broken computer leaves its desktop behind");
    }

    private static void ask(Bot bot, BlockPos pos) {
        bot.send(new dev.nano.ndidisplays.net.ComputerDesktopPacket(pos, "", 0, 1, 0, new byte[0]));
    }

    private static void type(Bot bot, BlockPos pos, String key, byte[] data) {
        int piece = dev.nano.ndidisplays.net.ComputerDesktopPacket.PIECE;
        int count = Math.max(1, (data.length + piece - 1) / piece);
        for (int i = 0; i < count; i++) {
            bot.send(new dev.nano.ndidisplays.net.ComputerDesktopPacket(pos, key, i, count, 0,
                    Arrays.copyOfRange(data, i * piece, Math.min(data.length, (i + 1) * piece))));
        }
    }

    private void leave() throws Exception {
        for (Bot bot : bots) {
            bot.leave();
        }
        until("the server to be empty", 20, () -> server.getPlayerCount() == 0);
        bots.clear();
        Bot back = enter("Crowd0", 0);
        until("the wall to reach who comes back", 20, () -> back.dimmers.size() >= 200 && back.chains.size() >= 16);
        check(back.dimmers.values().stream().allMatch(d -> d == 52), "the wall is at the wrong level for a new player");
        bots.add(back);
        ticks(40);
        memory("after everyone left");
        back.leave();
    }
}
