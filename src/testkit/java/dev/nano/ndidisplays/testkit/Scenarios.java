package dev.nano.ndidisplays.testkit;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import dev.nano.ndidisplays.client.CameraFeedManager;
import dev.nano.ndidisplays.net.NetworkHandler;
import net.minecraft.client.Camera;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Predicate;

/** Everything the engine checks, in the order it runs. */
final class Scenarios {

    static final class Skip extends RuntimeException {
        Skip(String why) {
            super(why);
        }
    }

    /** Where the player stands; the superflat surface is one below. */
    static final BlockPos HOME = new BlockPos(0, -60, 0);
    /** Centre of the area scenarios build in, in front of the player (south). */
    static final BlockPos STAGE = HOME.offset(0, 0, 8);

    private Scenarios() {
    }

    static void register(List<Engine.Scenario> all) {
        all.add(new Engine.Scenario("world", Scenarios::world));
        all.add(new Engine.Scenario("frame.starts-clean", Scenarios::frameStartsClean));
        all.add(new Engine.Scenario("frame.foreign-camera", Scenarios::foreignCamera));
        all.add(new Engine.Scenario("capture.sees-the-world", Scenarios::captureSeesTheWorld));
        all.add(new Engine.Scenario("capture.leaves-player-view-alone", Scenarios::captureLeavesPlayerAlone));
        all.add(new Engine.Scenario("capture.leaves-chunks-alone", Scenarios::captureLeavesChunksAlone));
        all.add(new Engine.Scenario("capture.restores-view-flags", Scenarios::captureRestoresFlags));
        all.add(new Engine.Scenario("capture.render-distance-change", Scenarios::captureAcrossRenderDistance));
        all.add(new Engine.Scenario("capture.graphics-modes", Scenarios::captureGraphicsModes));
        all.add(new Engine.Scenario("capture.extreme-views", Scenarios::captureExtremeViews));
        all.add(new Engine.Scenario("compat.foreign-blocks", Scenarios::foreignBlocks));
        all.add(new Engine.Scenario("blocks.ultrawide-breaks-whole", Scenarios::ultrawideBreaks));
        all.add(new Engine.Scenario("compat.projector-on-moving-truss", Scenarios::projectorOnLift));
        all.add(new Engine.Scenario("compat.projector-on-little-tiles", Tiles::run));
        all.add(new Engine.Scenario("blocks.gallery", Scenarios::gallery));
        all.add(new Engine.Scenario("blocks.portraits", Scenarios::portraits));
        all.add(new Engine.Scenario("blocks.every-state", Scenarios::everyBlock));
        all.add(new Engine.Scenario("blocks.screens-show-their-picture", Scenarios::screens));
        all.add(new Engine.Scenario("blocks.world-limits", Scenarios::worldLimits));
        all.add(new Engine.Scenario("blocks.pistons-and-explosions", Scenarios::violence));
        all.add(new Engine.Scenario("items.use-everything", Scenarios::everyItem));
        all.add(new Engine.Scenario("entities.lifecycle", Scenarios::entities));
        all.add(new Engine.Scenario("compat.drapes", Neighbours::drapes));
        all.add(new Engine.Scenario("compat.zoom", Neighbours::zoom));
        all.add(new Engine.Scenario("compat.shader-clock", Neighbours::shaderClock));
        all.add(new Engine.Scenario("compat.shader-cameras", ShaderCameras::run));
        all.add(new Engine.Scenario("compat.rackworks-cables", Cables::run));
        all.add(new Engine.Scenario("compat.show-on-a-hoist", Show::run));
        all.add(new Engine.Scenario("compat.bumper-drop", Bumpers::run));
        all.add(new Engine.Scenario("compat.arch-on-a-roof", Arches::run));
        all.add(new Engine.Scenario("compat.rackworks-rack", Rack::run));
        all.add(new Engine.Scenario("compat.rackworks-app", Rack::app));
        all.add(new Engine.Scenario("cameras.drive-by-hand", Rigs::run));
        all.add(new Engine.Scenario("screens.projection", Screens::run));
        all.add(new Engine.Scenario("screens.on-moving-truss", Screens::onLift));
        all.add(new Engine.Scenario("screens.auto-fit", Screens::autoFit));
        all.add(new Engine.Scenario("projector-sound", Speakers::projector));
        all.add(new Engine.Scenario("relay-sound", Speakers::relay));
        all.add(new Engine.Scenario("drone.controls", Scenarios::droneControls));
        Interface.register(all);
        all.add(new Engine.Scenario("gui.monkey", Scenarios::guiMonkey));
        all.add(new Engine.Scenario("net.fuzz-packets", Scenarios::fuzzPackets));
        all.add(new Engine.Scenario("net.unloaded-positions", Scenarios::unloadedPositions));
        all.add(new Engine.Scenario("net.relay", Relay::run));
        Load.register(all);
        all.add(new Engine.Scenario("save.fuzz-nbt", Scenarios::fuzzNbt));
        all.add(new Engine.Scenario("save.reload", Scenarios::reload));
        all.add(new Engine.Scenario("world.dimension-hop", Scenarios::dimensionHop));
        all.add(new Engine.Scenario("world.resource-reload", Scenarios::resourceReload));
        if (System.getProperty("ndidisplays.testkit.only", "").contains("perf")) {
            all.add(new Engine.Scenario("perf", Perf::run));
            all.add(new Engine.Scenario("projector-perf", Perf::projectors));
            all.add(new Engine.Scenario("one-projector-perf", Perf::oneProjector));
            all.add(new Engine.Scenario("memory-perf", Perf::memory));
        }
    }

    // ------------------------------------------------------------------ world

    private static void world(Engine e) {
        e.client(() -> {
            e.mc.options.pauseOnLostFocus = false;
            e.mc.options.renderDistance().set(6);
            e.mc.options.bobView().set(false);
            e.mc.options.hideGui = true;
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            LevelSettings settings = new LevelSettings("testkit", GameType.CREATIVE, false,
                    Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
            e.mc.createWorldOpenFlows().createFreshLevel("testkit-" + System.currentTimeMillis(), settings,
                    new WorldOptions(1L, false, false),
                    registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
        });
        e.until("the world", 120, () -> e.mc.player != null && e.mc.screen == null);
        home(e);
        e.server(() -> level(e).setDayTime(6000));
        e.ticks(60);
    }

    static ServerLevel level(Engine e) {
        return e.mc.getSingleplayerServer().overworld();
    }

    static ServerPlayer player(Engine e) {
        return e.mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
    }

    /** Back to the spot every scenario starts from, looking at an empty stage. */
    static void home(Engine e) {
        e.client(() -> e.mc.setScreen(null));
        e.server(() -> {
            ServerPlayer player = player(e);
            player.stopRiding();
            player.setGameMode(GameType.CREATIVE);
            player.getInventory().clearContent();
            player.teleportTo(level(e), HOME.getX() + 0.5, HOME.getY(), HOME.getZ() + 0.5, 0, 0);
            List<Entity> leftovers = new ArrayList<>();
            level(e).getAllEntities().forEach(leftovers::add);
            for (Entity entity : leftovers) {
                if (entity != null && !(entity instanceof ServerPlayer)) {
                    entity.discard();
                }
            }
        });
        clear(e);
        e.ticks(4);
    }

    static void clear(Engine e) {
        e.server(() -> {
            for (BlockPos pos : BlockPos.betweenClosed(STAGE.offset(-12, 0, -6), STAGE.offset(12, 14, 14))) {
                if (!level(e).getBlockState(pos).isAir()) {
                    level(e).removeBlockEntity(pos);
                    level(e).setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16);
                }
            }
        });
    }

    static void fill(Engine e, BlockPos from, BlockPos to, BlockState state) {
        e.server(() -> BlockPos.betweenClosed(from, to).forEach(pos -> level(e).setBlock(pos, state, 3)));
    }

    static List<Block> blocks(String namespace) {
        return ForgeRegistries.BLOCKS.getEntries().stream()
                .filter(entry -> entry.getKey().location().getNamespace().equals(namespace))
                .sorted(Comparator.comparing(entry -> entry.getKey().location().toString()))
                .map(java.util.Map.Entry::getValue).toList();
    }

    static String name(Block block) {
        return String.valueOf(ForgeRegistries.BLOCKS.getKey(block));
    }

    // ------------------------------------------------------------------ rendering

    private static NdiCameraBlockEntity.ViewState view(double x, double y, double z, float yaw, float pitch) {
        return new NdiCameraBlockEntity.ViewState(new Vec3(x, y, z), yaw, pitch);
    }

    /** A view from behind the player looking the other way: nothing in it belongs on their screen. */
    private static NdiCameraBlockEntity.ViewState reverse() {
        return view(HOME.getX() + 0.5, HOME.getY() + 2, HOME.getZ() + 4, 180, 10);
    }

    /**
     * Another mod leaves its own framebuffer bound at the top of the frame. The player's clear then
     * hits that buffer instead of the screen, and whatever was on the screen stays as an overlay.
     */
    private static void frameStartsClean(Engine e) {
        home(e);
        TextureTarget stranger = e.client(() -> new TextureTarget(64, 64, true, Minecraft.ON_OSX));
        for (String leftover : new String[]{"framebuffer", "scissor"}) {
            e.atFrameStart(() -> {
                RenderTarget main = e.mc.getMainRenderTarget();
                main.bindWrite(true);
                RenderSystem.clearColor(1, 0, 1, 1);
                RenderSystem.clear(GL11C.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
                if (leftover.equals("framebuffer")) {
                    stranger.bindWrite(true);
                } else {
                    RenderSystem.enableScissor(0, 0, 8, 8);
                }
                return null;
            });
            Pixels frame = e.atFrameEnd(() -> {
                Pixels pixels = Pixels.of(e.mc.getMainRenderTarget());
                RenderSystem.disableScissor();
                return pixels;
            });
            double stale = frame.share(255, 0, 255, 12);
            if (stale > 0.001) {
                frame.save("starts-clean-" + leftover);
                e.problem(String.format("%.1f%% of the player's screen kept the previous image after a mod"
                        + " left its %s set", stale * 100, leftover));
            }
        }
        e.client(stranger::destroyBuffers);
    }

    /**
     * A mod with its own in-world cameras (Concert Stage does this) draws into its own target and
     * posts render-stage events as it goes. Nothing listening may move it off that target, or the
     * rest of its picture lands on the player's screen.
     */
    private static void foreignCamera(Engine e) {
        home(e);
        e.atFrameStart(() -> {
            TextureTarget target = new TextureTarget(320, 180, true, Minecraft.ON_OSX);
            Camera camera = new Camera();
            PoseStack pose = new PoseStack();
            Matrix4f projection = new Matrix4f().setPerspective(1.2F, 16F / 9F, 0.05F, 200F);
            Frustum frustum = new Frustum(pose.last().pose(), projection);
            target.bindWrite(true);
            for (RenderLevelStageEvent.Stage stage : List.of(RenderLevelStageEvent.Stage.AFTER_ENTITIES,
                    RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES,
                    RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS,
                    RenderLevelStageEvent.Stage.AFTER_PARTICLES)) {
                MinecraftForge.EVENT_BUS.post(new RenderLevelStageEvent(stage, e.mc.levelRenderer, pose,
                        projection, 0, 1F, camera, frustum));
                int bound = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
                int[] viewport = new int[4];
                GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, viewport);
                if (bound != target.frameBufferId || viewport[2] != 320 || viewport[3] != 180) {
                    e.problem("another mod's camera lost its framebuffer at " + stage + ": the rest of its"
                            + " picture would be drawn on the player's screen");
                    target.bindWrite(true);
                }
            }
            e.mc.getMainRenderTarget().bindWrite(true);
            target.destroyBuffers();
            return null;
        });
    }

    static Pixels capture(Engine e, NdiCameraBlockEntity.ViewState view, float fov) {
        return captures(e, view, fov, 1)[0];
    }

    /** Several captures inside one frame, the way several cameras on air take theirs. */
    static Pixels[] captures(Engine e, NdiCameraBlockEntity.ViewState view, float fov, int count) {
        return e.atFrameStart(() -> {
            RenderTarget target = new com.mojang.blaze3d.pipeline.MainTarget(480, 270);
            try {
                Pixels[] shots = new Pixels[count];
                for (int i = 0; i < count; i++) {
                    CameraFeedManager.captureDepth(view, fov, target);
                    shots[i] = Pixels.of(target);
                }
                e.mc.getMainRenderTarget().bindWrite(true);
                return shots;
            } finally {
                target.destroyBuffers();
            }
        });
    }

    private static void captureSeesTheWorld(Engine e) {
        home(e);
        // Behind the player, so their own view never reaches it.
        fill(e, HOME.offset(-8, 0, -14), HOME.offset(8, 9, -14), Blocks.RED_CONCRETE.defaultBlockState());
        e.ticks(20);
        var view = view(0.5, HOME.getY() + 4, -4, 180, 0);
        for (int i = 0; i < 20; i++) {
            capture(e, view, 70);
            e.frames(2);
        }
        Pixels feed = capture(e, view, 70);
        double red = feed.dominated(0);
        if (red < 0.5) {
            feed.save("capture-red-wall");
            e.problem(String.format("a camera facing a red wall saw only %.0f%% red", red * 100));
        }
        // A floating screen has no chunk geometry of its own, only a block entity to draw.
        fill(e, HOME.offset(-8, 0, -14), HOME.offset(8, 9, -14), Blocks.AIR.defaultBlockState());
        BlockPos high = HOME.offset(0, 40, -20);
        Pixels empty = null;
        e.ticks(20);
        var up = view(0.5, high.getY() + 0.5, high.getZ() + 5, 180, 0);
        for (int i = 0; i < 5; i++) {
            empty = capture(e, up, 70);
        }
        e.server(() -> level(e).setBlock(high, Blocks.CHEST.defaultBlockState()
                .setValue(net.minecraft.world.level.block.ChestBlock.FACING, Direction.SOUTH), 3));
        e.ticks(20);
        for (int i = 0; i < 20; i++) {
            capture(e, up, 70);
            e.frames(2);
        }
        Pixels chest = capture(e, up, 70);
        if (chest.changed(empty, 24) < 0.01) {
            chest.save("capture-floating-block-entity");
            e.problem("a block entity alone in its chunk section is missing from the camera's picture");
        }
        e.server(() -> level(e).setBlock(high, Blocks.AIR.defaultBlockState(), 3));
    }

    /** The player's picture with captures running must match the one without. */
    private static void compareWithCaptures(Engine e, String label, double allowed) {
        e.frames(5);
        // Animated content changes on its own; measure that first and ask for no more.
        Pixels a = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
        e.frames(3);
        Pixels b = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
        double own = a.changed(b, 24);
        double worst = 0;
        Pixels worstFrame = b;
        for (int i = 0; i < 12; i++) {
            capture(e, reverse(), 70);
            Pixels now = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
            double changed = Math.min(now.changed(a, 24), now.changed(b, 24));
            if (changed > worst) {
                worst = changed;
                worstFrame = now;
            }
        }
        if (worst > own + allowed) {
            b.save("player-" + label + "-without");
            worstFrame.save("player-" + label + "-with");
            e.problem(String.format("%s: camera captures changed %.2f%% of the player's screen (%.2f%% moves by itself)",
                    label, worst * 100, own * 100));
        }
    }

    private static void captureLeavesPlayerAlone(Engine e) {
        home(e);
        fill(e, STAGE.offset(-4, 0, 6), STAGE.offset(4, 5, 6), Blocks.GREEN_CONCRETE.defaultBlockState());
        fill(e, HOME.offset(-6, 0, -10), HOME.offset(6, 6, -10), Blocks.RED_CONCRETE.defaultBlockState());
        e.ticks(20);
        compareWithCaptures(e, "plain", 0.002);
        e.client(() -> e.mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK));
        compareWithCaptures(e, "third-person", 0.01);
        e.client(() -> e.mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
        e.server(() -> {
            var pig = EntityType.PIG.create(level(e));
            pig.moveTo(0.5, HOME.getY(), 6.5, 0, 0);
            pig.setNoAi(true);
            pig.setGlowingTag(true);
            level(e).addFreshEntity(pig);
        });
        e.ticks(10);
        compareWithCaptures(e, "glowing-entity", 0.01);
        fill(e, HOME.offset(-6, 0, -10), HOME.offset(6, 6, -10), Blocks.AIR.defaultBlockState());
    }

    /**
     * Terrain built while cameras run must still reach the player. The capture shares the level
     * renderer's bookkeeping, and a section it swallows stays a hole on the player's screen.
     */
    private static void captureLeavesChunksAlone(Engine e) {
        home(e);
        Random random = new Random(e.seed);
        for (int round = 0; round < 6 * e.rounds; round++) {
            boolean build = round % 2 == 0;
            BlockState state = build ? Blocks.BLUE_CONCRETE.defaultBlockState() : Blocks.AIR.defaultBlockState();
            e.server(() -> BlockPos.betweenClosed(STAGE.offset(-12, 0, 9), STAGE.offset(12, 12, 9))
                    .forEach(pos -> level(e).setBlock(pos, state, 3)));
            for (int i = 0; i < 30; i++) {
                capture(e, view(random.nextInt(60) - 30, -50, random.nextInt(60) - 30, random.nextInt(360), 20), 70);
            }
            e.ticks(10);
            Pixels frame = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
            double blue = frame.dominated(2);
            if (build ? blue < 0.15 : blue > 0.6) {
                frame.save("chunks-round-" + round);
                e.problem(String.format("wall %s while cameras ran, but %.0f%% of the player's screen is blue",
                        build ? "built" : "removed", blue * 100));
            }
        }
        // A world the player walks into while filming: the graph re-floods from the new position.
        for (int step = 0; step < 4; step++) {
            int x = 200 * (step + 1);
            e.server(() -> player(e).teleportTo(level(e), x + 0.5, HOME.getY(), 0.5, 0, 30));
            for (int i = 0; i < 60; i++) {
                capture(e, view(x, -50, 20, 180, 20), 70);
            }
            e.ticks(60);
            Pixels frame = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
            double grass = greenish(frame);
            if (grass < 0.35) {
                frame.save("chunks-walk-" + step);
                e.problem(String.format("after moving while filming, ground covers only %.0f%% of the screen",
                        grass * 100));
            }
        }
    }

    private static double greenish(Pixels frame) {
        int count = 0;
        for (int p : frame.abgr) {
            int r = p & 0xFF, g = p >> 8 & 0xFF, b = p >> 16 & 0xFF;
            if (g > r && g > b) {
                count++;
            }
        }
        return count / (double) frame.abgr.length;
    }

    private static Object privateFlag(Object owner, String official, String srg) {
        for (String name : new String[]{official, srg}) {
            try {
                var field = owner.getClass().getDeclaredField(name);
                field.setAccessible(true);
                return field.get(owner);
            } catch (NoSuchFieldException ignored) {
            } catch (IllegalAccessException ex) {
                throw new IllegalStateException(ex);
            }
        }
        throw new Skip("field " + official + " not found");
    }

    /** Freecam-style mods hide the hand; a capture must not switch it back on. */
    private static void captureRestoresFlags(Engine e) {
        home(e);
        for (boolean shown : new boolean[]{false, true}) {
            e.client(() -> {
                e.mc.gameRenderer.setRenderHand(shown);
                e.mc.gameRenderer.setRenderBlockOutline(shown);
            });
            capture(e, reverse(), 70);
            e.client(() -> {
                e.check(privateFlag(e.mc.gameRenderer, "renderHand", "f_109070_").equals(shown),
                        "a capture set renderHand to " + !shown);
                e.check(privateFlag(e.mc.gameRenderer, "renderBlockOutline", "f_109071_").equals(shown),
                        "a capture set renderBlockOutline to " + !shown);
            });
        }
    }

    /** Puts a plain magenta picture on the network until {@code on} goes false. */
    static String magenta(java.util.concurrent.atomic.AtomicBoolean on) {
        String source = "Testkit Magenta " + ProcessHandle.current().pid() + " " + System.nanoTime() % 100000;
        Thread pump = new Thread(() -> {
            java.nio.ByteBuffer data = java.nio.ByteBuffer.allocateDirect(320 * 180 * 4);
            while (data.hasRemaining()) {
                data.put((byte) 255).put((byte) 0).put((byte) 255).put((byte) 255);
            }
            data.flip();
            try (var sender = new me.walkerknapp.devolay.DevolaySender(source, null, false, false)) {
                while (on.get()) {
                    try (var frame = new me.walkerknapp.devolay.DevolayVideoFrame()) {
                        frame.setResolution(320, 180);
                        frame.setFourCCType(me.walkerknapp.devolay.DevolayFrameFourCCType.BGRX);
                        frame.setLineStride(320 * 4);
                        frame.setFrameRate(30, 1);
                        frame.setData(data);
                        sender.sendVideoFrame(frame);
                    }
                    Engine.sleep(33);
                }
            }
        }, "testkit-magenta");
        pump.setDaemon(true);
        pump.start();
        return source;
    }

    /** Whichever third is mined, the whole monitor goes and exactly one comes back; none in creative. */
    private static void ultrawideBreaks(Engine e) {
        home(e);
        BlockPos mid = STAGE.offset(0, 2, 0);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (int part = -1; part <= 1; part++) {
                for (boolean creative : new boolean[]{false, true}) {
                    int at = part;
                    e.server(() -> {
                        ServerPlayer player = player(e);
                        BlockState state = NdiDisplays.ULTRAWIDE_MONITOR.get().defaultBlockState()
                                .setValue(dev.nano.ndidisplays.block.UltrawideMonitorBlock.FACING, facing);
                        level(e).setBlock(mid, state, 2 | 16);
                        state.getBlock().setPlacedBy(level(e), mid, state, player, ItemStack.EMPTY);
                        player.setGameMode(creative ? net.minecraft.world.level.GameType.CREATIVE
                                : net.minecraft.world.level.GameType.SURVIVAL);
                        player.gameMode.destroyBlock(mid.relative(facing.getClockWise(), at));
                        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                        int left = 0;
                        for (int x = -1; x <= 1; x++) {
                            left += level(e).getBlockState(mid.relative(facing.getClockWise(), x)).isAir() ? 0 : 1;
                        }
                        var dropped = level(e).getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                                new net.minecraft.world.phys.AABB(mid).inflate(4));
                        int items = dropped.stream().mapToInt(i -> i.getItem().getCount()).sum();
                        dropped.forEach(Entity::discard);
                        e.check(left == 0 && items == (creative ? 0 : 1), "facing " + facing + ", part " + at
                                + (creative ? ", creative" : "") + ": " + left + " blocks left, " + items + " dropped");
                    });
                }
            }
        }
    }

    /**
     * A projector flown on a Concert Stage truss, behind the player, with live video on the wall in
     * front of them. The truss goes up; in no frame may the picture vanish, double, or jump.
     */
    private static void projectorOnLift(Engine e) {
        Block truss = ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation("concertstage", "truss_h1_l1"));
        if (truss == null || truss == Blocks.AIR) {
            throw new Skip("Concert Stage is not installed");
        }
        if (!dev.nano.ndidisplays.client.ndi.NdiManager.isAvailable()) {
            throw new Skip("no NDI runtime");
        }
        home(e);
        var on = new java.util.concurrent.atomic.AtomicBoolean(true);
        String source = magenta(on);
        BlockPos top = HOME.offset(0, 4, -5);
        BlockPos head = top.below();
        try {
            // the beam has the picture's colour, so it would be measured as part of the picture
            e.atFrameEnd(() -> {
                dev.nano.ndidisplays.ClientConfig.PROJECTOR_BEAM.set(false);
                return null;
            });
            e.server(() -> level(e).setDayTime(18000));
            fill(e, STAGE.offset(-12, 0, 5), STAGE.offset(12, 14, 5), Blocks.WHITE_CONCRETE.defaultBlockState());
            e.server(() -> {
                level(e).setBlock(top, truss.defaultBlockState(), 3);
                level(e).setBlock(head, NdiDisplays.PROJECTOR.get().defaultBlockState()
                        .setValue(dev.nano.ndidisplays.block.ProjectorBlock.FACING, Direction.SOUTH)
                        .setValue(dev.nano.ndidisplays.block.ProjectorBlock.HANGING, true), 3);
                var be = (dev.nano.ndidisplays.block.ProjectorBlockEntity) level(e).getBlockEntity(head);
                be.applyConfig(source, 0, 0, 0, 24, 16F / 9F, 1, 40, 0, 0, 0, 0, 1, 0, true, false);
                level(e).sendBlockUpdated(head, be.getBlockState(), be.getBlockState(), 3);
            });
            e.ticks(160);
            double[] still = spot(e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget())));
            if (still[0] < 0.02) {
                e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget())).save("lift-before");
                e.problem(String.format("the projector lights only %.1f%% of the screen before the lift", still[0] * 100));
                return;
            }
            e.server(() -> {
                lift(e, List.of(top, head), 4);
                return null;
            });
            double low = still[0], high = still[0], jump = 0, last = still[1];
            int dark = 0, seen = 0;
            long start = System.currentTimeMillis();
            // longer on a busy machine, whose server falls behind
            while (System.currentTimeMillis() < start + 7000
                    || still[1] - last <= 0.1 && System.currentTimeMillis() < start + 25000) {
                Pixels frame = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
                double[] now = spot(frame);
                seen++;
                if (now[0] < still[0] * 0.5) {
                    if (dark++ == 0) {
                        frame.save("lift-dark");
                    }
                    continue;
                }
                if (Math.abs(now[1] - last) > jump) {
                    jump = Math.abs(now[1] - last);
                    frame.save("lift-jump");
                }
                last = now[1];
                low = Math.min(low, now[0]);
                high = Math.max(high, now[0]);
            }
            Testkit.LOG.info("[testkit] lift: {} frames, {} dark, spot {}..{} of the screen, started at height {}, ended at {}, largest step {}",
                    seen, dark, low, high, still[1], last, jump);
            e.check(dark == 0, dark + " of " + seen + " frames lost the projected picture while the truss moved");
            e.check(jump < 0.03, String.format("the picture jumped %.1f%% of the screen height in one frame", jump * 100));
            e.check(still[1] - last > 0.1, "the picture did not go up with the truss");
            e.server(() -> e.check(level(e).getBlockState(head.above(4)).is(NdiDisplays.PROJECTOR.get()),
                    "the projector was not put back at the top"));
            e.server(() -> {
                level(e).setDayTime(6000);
                player(e).getAbilities().flying = true;
                player(e).onUpdateAbilities();
                player(e).teleportTo(level(e), 3.0, HOME.getY() + 4, -0.5, 152, -18);
            });
            e.ticks(30);
            e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget())).save("lift-hung-projector");
        } finally {
            on.set(false);
            e.atFrameEnd(() -> {
                dev.nano.ndidisplays.ClientConfig.PROJECTOR_BEAM.set(true);
                return null;
            });
            e.server(() -> {
                level(e).setDayTime(6000);
                player(e).getAbilities().flying = false;
                player(e).onUpdateAbilities();
                for (int y = 0; y < 8; y++) {
                    level(e).setBlock(head.above(y), Blocks.AIR.defaultBlockState(), 3);
                }
            });
        }
    }

    /** One block at a time against a plain wall: the pictures of the wiki. */
    private static void portraits(Engine e) {
        home(e);
        // Distance, eye height above the plinth, and how far to the side the camera stands.
        Map<String, double[]> shots = new java.util.LinkedHashMap<>();
        for (String id : List.of("computer", "ndi_router", "vision_switcher", "web_terminal", "pro_monitor", "wedge_monitor", "projector", "classroom_projector", "projection_screen",
                "ptz_camera", "blow_through_panel", "led_panel")) {
            shots.put(id, new double[]{id.equals("ndi_router") ? 1.15 : 1.7, 1.0, 0.8});
        }
        shots.put("ultrawide_monitor", new double[]{3.0, 1.1, 1.2});
        shots.put("broadcast_camera", new double[]{2.6, 1.6, -1.4});
        shots.put("track_camera", new double[]{2.8, 1.6, -1.6});
        shots.put("jib_camera", new double[]{7.5, 2.6, -5.0});
        try {
            fill(e, STAGE.offset(-14, -1, -10), STAGE.offset(14, -1, 12), Blocks.GRAY_CONCRETE.defaultBlockState());
            for (var shot : shots.entrySet()) {
                clear(e);
                // Operated cameras film away from whoever places them, so theirs is the far side.
                boolean away = shot.getKey().endsWith("_camera") && !shot.getKey().startsWith("ptz");
                fill(e, STAGE.offset(-14, 0, away ? 8 : -6), STAGE.offset(14, 12, away ? 8 : -6),
                        Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
                double[] at = shot.getValue();
                e.server(() -> {
                    ServerPlayer player = player(e);
                    BlockPos pos = STAGE.above();
                    level(e).setBlock(pos.below(), Blocks.SMOOTH_QUARTZ.defaultBlockState(), 3);
                    player.teleportTo(level(e), 0.5, pos.getY(), pos.getZ() + 2.5, 180, 30);
                    ItemStack stack = new ItemStack(ForgeRegistries.BLOCKS.getValue(
                            new net.minecraft.resources.ResourceLocation(NdiDisplays.MODID, shot.getKey())));
                    player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    player.gameMode.useItemOn(player, level(e), stack, InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false));
                    player.getInventory().clearContent();
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    double dz = away ? -at[0] : at[0];
                    double aim = shot.getKey().equals("jib_camera") ? 1.6 : away ? 0.9 : 0.35;
                    float yaw = (float) Math.toDegrees(Math.atan2(at[2], -dz));
                    float pitch = (float) Math.toDegrees(Math.atan2(at[1] - aim, Math.hypot(at[2], dz)));
                    player.teleportTo(level(e), 0.5 + at[2], pos.getY() + at[1] - player.getEyeHeight(),
                            pos.getZ() + 0.5 + dz, yaw, pitch);
                });
                e.ticks(50);
                e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget())).save("portrait-" + shot.getKey());
                fill(e, STAGE.offset(-14, 0, away ? 8 : -6), STAGE.offset(14, 12, away ? 8 : -6), Blocks.AIR.defaultBlockState());
            }
        } finally {
            fill(e, STAGE.offset(-14, -1, -10), STAGE.offset(14, -1, 12), Blocks.GRASS_BLOCK.defaultBlockState());
            e.server(() -> {
                player(e).getAbilities().flying = false;
                player(e).onUpdateAbilities();
            });
            clear(e);
        }
    }

    /** Every piece of gear where it belongs, photographed for a person to look at. */
    private static void gallery(Engine e) {
        home(e);
        Block truss = ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation("concertstage", "truss_h1_l1"));
        BlockState hang = truss == null || truss == Blocks.AIR ? Blocks.IRON_BLOCK.defaultBlockState() : truss.defaultBlockState();
        String[][] shots = {
                {"cameras", "broadcast_camera", "ptz_camera", "track_camera"},
                {"desk", "ndi_router", "vision_switcher", "active_cam_controller", "winch_park_monitor"},
                {"screens", "pro_monitor", "web_terminal", "computer", "multiview"},
                {"flown", "projector", "chain_hoist", "kinetic_winch", "worklight"},
                {"jib", "jib_camera"},
                {"led", "led_panel", "blow_through_panel", "led_panel"}};
        for (String[] shot : shots) {
            clear(e);
            boolean flown = shot[0].equals("flown");
            double middle = (shot.length - 2) * 0.75;
            e.server(() -> {
                for (int i = 1; i < shot.length; i++) {
                    BlockState state = ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation(
                            NdiDisplays.MODID, shot[i])).defaultBlockState();
                    for (var property : state.getProperties()) {
                        if (property instanceof net.minecraft.world.level.block.state.properties.DirectionProperty facing
                                && facing.getPossibleValues().contains(Direction.NORTH)) {
                            state = state.setValue(facing, Direction.NORTH);
                        }
                    }
                    BlockPos pos = STAGE.offset((int) (i * 1.5) - 1, flown ? 4 : 1, 0);
                    if (flown) {
                        level(e).setBlock(pos.above(), hang, 3);
                        if (state.hasProperty(dev.nano.ndidisplays.block.ProjectorBlock.HANGING)) {
                            state = state.setValue(dev.nano.ndidisplays.block.ProjectorBlock.HANGING, true);
                        }
                    } else {
                        level(e).setBlock(pos.below(), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                    }
                    level(e).setBlock(pos, state, 3);
                }
                if (shot[0].equals("cameras")) {
                    var drone = new dev.nano.ndidisplays.entity.DroneEntity(NdiDisplays.DRONE.get(), level(e));
                    drone.setPos(0.5, STAGE.getY() + 2.6, STAGE.getZ() - 1.5);
                    level(e).addFreshEntity(drone);
                }
            });
            double far = shot[0].equals("jib") ? 5 : 2.4 + middle * 0.35;
            for (int side = 0; side < 2; side++) {
                int way = side;
                e.server(() -> {
                    ServerPlayer player = player(e);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    double z = STAGE.getZ() + 0.5 + (way == 0 ? -far : far);
                    player.teleportTo(level(e), middle + 0.5 + (way == 0 ? 1 : -1), STAGE.getY() + (flown ? 2.2 : 1.1), z,
                            way == 0 ? 20 : 200, flown ? -12 : 22);
                });
                e.ticks(40);
                e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget())).save("gallery-" + shot[0] + (way == 0 ? "-front" : "-back"));
            }
        }
        e.server(() -> {
            for (Entity it : level(e).getAllEntities()) {
                if (it instanceof dev.nano.ndidisplays.entity.DroneEntity) {
                    it.discard();
                }
            }
            player(e).getAbilities().flying = false;
            player(e).onUpdateAbilities();
        });
        clear(e);
    }

    /** Share of the frame lit magenta, and the height (0 top, 1 bottom) of its middle. */
    static double[] spot(Pixels frame) {
        long count = 0;
        double sum = 0;
        for (int i = 0; i < frame.abgr.length; i++) {
            int p = frame.abgr[i];
            int r = p & 0xFF, g = p >> 8 & 0xFF, b = p >> 16 & 0xFF;
            if (r > 110 && b > 110 && g * 10 < r * 7) {
                count++;
                sum += i / frame.width;
            }
        }
        return new double[]{count / (double) frame.abgr.length, count == 0 ? 0 : sum / count / frame.height};
    }

    /** Takes the blocks out of the world onto a Concert Stage lift, as its towers and hoists do. */
    static void lift(Engine e, List<BlockPos> blocks, int up) throws ReflectiveOperationException {
        ServerLevel level = level(e);
        Class<?> type = Class.forName("com.concertstage.lift.LiftStructureEntity");
        Class<?> entry = Class.forName("com.concertstage.lift.LiftStructureEntity$Entry");
        BlockPos anchor = blocks.get(0);
        List<Object> entries = new ArrayList<>();
        for (BlockPos pos : blocks) {
            BlockEntity be = level.getBlockEntity(pos);
            Object it = entry.getConstructor(BlockPos.class, BlockState.class, CompoundTag.class)
                    .newInstance(pos.subtract(anchor), level.getBlockState(pos), be == null ? null : be.saveWithFullMetadata());
            entry.getMethod("captureRenderData", BlockEntity.class).invoke(it, be);
            entries.add(it);
        }
        for (BlockPos pos : blocks) {
            level.removeBlockEntity(pos);
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        Entity rig = ((EntityType<?>) Class.forName("com.concertstage.StageContent").getField("LIFT_STRUCTURE")
                .get(null)).create(level);
        type.getMethod("setup", ServerLevel.class, BlockPos.class, List.class, int.class, long.class, int.class, int.class, List.class)
                .invoke(rig, level, anchor, entries, 0, level.getGameTime(), 0, up * 20, List.of());
        level.addFreshEntity(rig);
    }

    /**
     * Places each block with a screen the way a player does, gives it a picture, and looks at it.
     * The picture has to be on the side the player placed it from, on the glass, and inside the block.
     */
    private static void screens(Engine e) {
        if (!dev.nano.ndidisplays.client.ndi.NdiManager.isAvailable()) {
            throw new Skip("no NDI runtime");
        }
        home(e);
        java.util.concurrent.atomic.AtomicBoolean on = new java.util.concurrent.atomic.AtomicBoolean(true);
        String source = magenta(on);
        try {
            for (String id : List.of("pro_monitor", "wedge_monitor", "computer", "web_terminal", "ultrawide_monitor")) {
                Block block = ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation(
                        NdiDisplays.MODID, id));
                home(e);
                e.server(() -> {
                    // Standing south of the spot and looking north at it, then at eye level with the screen.
                    ServerPlayer player = player(e);
                    boolean wide = id.equals("ultrawide_monitor");
                    for (int x = -1; x <= 1; x++) {
                        level(e).setBlock(STAGE.offset(x, 2, 0), Blocks.AIR.defaultBlockState(), 3);
                    }
                    for (int x = wide ? 0 : -1; x <= (wide ? 0 : 1); x++) {
                        BlockPos pos = STAGE.offset(x, 2, 0);
                        level(e).setBlock(pos.below(), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                        player.teleportTo(level(e), pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.5, 180, 30);
                        ItemStack stack = new ItemStack(block);
                        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        player.gameMode.useItemOn(player, level(e), stack, InteractionHand.MAIN_HAND,
                                new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false));
                        e.check(level(e).getBlockState(pos).is(block), id + " could not be placed");
                        if (level(e).getBlockEntity(pos) instanceof dev.nano.ndidisplays.block.ProMonitorBlockEntity mon) {
                            mon.applyNdiCard(source);
                            level(e).sendBlockUpdated(pos, mon.getBlockState(), mon.getBlockState(), 3);
                        }
                    }
                    player.getInventory().clearContent();
                });
                for (double[] shot : new double[][]{{0.5, 1.9, 180}, {2.6, 1.6, 125}}) {
                    e.server(() -> {
                        ServerPlayer player = player(e);
                        player.getAbilities().flying = true;
                        player.onUpdateAbilities();
                        player.teleportTo(level(e), shot[0], STAGE.getY() + 2 - 1.0, STAGE.getZ() + 0.5 + shot[1],
                                (float) shot[2], 12);
                    });
                    e.ticks(shot[2] == 180 ? 120 : 20);
                    Pixels frame = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
                    frame.save("screen-" + id + (shot[2] == 180 ? "-front" : "-side"));
                    double lit = frame.share(255, 0, 255, 24);
                    if (id.endsWith("_monitor") && shot[2] == 180 && lit < 0.05) {
                        e.problem(String.format("%s facing the player shows only %.1f%% picture",
                                id, lit * 100));
                    }
                }
            }
        } finally {
            on.set(false);
            e.server(() -> {
                player(e).getAbilities().flying = false;
                player(e).onUpdateAbilities();
            });
        }
    }

    /** Regression for the ArrayIndexOutOfBoundsException in RenderInfoMap.put. */
    private static void captureAcrossRenderDistance(Engine e) {
        home(e);
        int[] distances = {4, 12, 3, 16, 5, 10, 2, 8, 6};
        for (int distance : distances) {
            e.atFrameStart(() -> {
                e.mc.options.renderDistance().set(distance);
                RenderTarget target = new com.mojang.blaze3d.pipeline.MainTarget(320, 180);
                CameraFeedManager.captureDepth(reverse(), 70, target);
                target.destroyBuffers();
                return null;
            });
            for (int i = 0; i < 15; i++) {
                capture(e, view(i * 3, -50, 0, i * 40, 20), 70);
            }
            e.ticks(5);
        }
    }

    private static void captureGraphicsModes(Engine e) {
        home(e);
        GraphicsStatus before = e.client(() -> e.mc.options.graphicsMode().get());
        fill(e, HOME.offset(-8, 0, -14), HOME.offset(8, 9, -14), Blocks.RED_CONCRETE.defaultBlockState());
        try {
            for (GraphicsStatus mode : GraphicsStatus.values()) {
                for (boolean rain : new boolean[]{false, true}) {
                    e.server(() -> level(e).setWeatherParameters(0, 100000, rain, false));
                    e.client(() -> {
                        e.mc.options.graphicsMode().set(mode);
                        e.mc.levelRenderer.allChanged();
                    });
                    e.ticks(60);
                    Pixels feed = null;
                    for (int i = 0; i < 12; i++) {
                        feed = capture(e, view(0.5, HOME.getY() + 4, -4, 180, 0), 70);
                        e.frames(2);
                    }
                    double red = feed.dominated(0);
                    if (red < (rain ? 0.35 : 0.5)) {
                        feed.save("graphics-" + mode.name() + (rain ? "-rain" : ""));
                        e.problem(String.format("%s%s: camera saw %.0f%% of the red wall", mode,
                                rain ? " in rain" : "", red * 100));
                    }
                    if (!rain) {
                        compareWithCaptures(e, "graphics-" + mode.name(), 0.01);
                    }
                }
            }
        } finally {
            e.client(() -> {
                e.mc.options.graphicsMode().set(before);
                e.mc.levelRenderer.allChanged();
            });
            e.server(() -> level(e).setWeatherParameters(100000, 0, false, false));
            fill(e, HOME.offset(-8, 0, -14), HOME.offset(8, 9, -14), Blocks.AIR.defaultBlockState());
        }
    }

    private static void captureExtremeViews(Engine e) {
        home(e);
        double[][] eyes = {{0, 5000, 0}, {0, -500, 0}, {0, -60.5, 0}, {29_999_000, 100, 0}, {0.5, -58.4, 0.5}};
        for (double[] eye : eyes) {
            for (float fov : new float[]{1, 10, 110, 170}) {
                for (float pitch : new float[]{-90, 0, 90}) {
                    capture(e, view(eye[0], eye[1], eye[2], 720, pitch), fov);
                }
            }
        }
        e.ticks(60);
        compareWithCaptures(e, "after-extreme-views", 0.002);
    }

    /** One of every block entity other mods add, next to a camera: whatever they draw must not leak. */
    private static void foreignBlocks(Engine e) {
        home(e);
        List<Block> foreign = ForgeRegistries.BLOCKS.getValues().stream()
                .filter(b -> b instanceof net.minecraft.world.level.block.EntityBlock)
                .filter(b -> {
                    String ns = ForgeRegistries.BLOCKS.getKey(b).getNamespace();
                    return !ns.equals("minecraft") && !ns.equals(NdiDisplays.MODID);
                })
                .filter(b -> List.of("concertstage", "theatrical", "theatricalextralights", "stagetents", "rackworks",
                        "cuestack", "stageandstudio", "stagepower").contains(ForgeRegistries.BLOCKS.getKey(b).getNamespace()))
                .sorted(Comparator.comparing(Scenarios::name)).toList();
        if (foreign.isEmpty()) {
            throw new Skip("no stage mods installed");
        }
        int perBatch = 24;
        for (int from = 0; from < foreign.size(); from += perBatch) {
            List<Block> batch = foreign.subList(from, Math.min(foreign.size(), from + perBatch));
            clear(e);
            e.server(() -> {
                for (int i = 0; i < batch.size(); i++) {
                    level(e).setBlock(STAGE.offset((i % 6) * 4 - 10, 1 + (i / 6 % 2) * 4, (i / 12) * 5),
                            batch.get(i).defaultBlockState(), 3);
                }
            });
            e.ticks(20);
            String label = "foreign-" + from + "-" + name(batch.get(0)).replace(':', '.');
            // Film the same rigs from behind: every one of them is drawn in both passes.
            // Lamps warm up, blink and go out by themselves, so watch for a while without filming first.
            e.ticks(60);
            List<Pixels> alone = new ArrayList<>();
            double own = 0;
            for (int i = 0; i < 8; i++) {
                e.ticks(4);
                alone.add(e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget())));
                own = Math.max(own, alone.get(0).changed(alone.get(i), 24));
            }
            Pixels b = alone.get(alone.size() - 1);
            double worst = 0;
            Pixels worstFrame = b;
            for (int i = 0; i < 10; i++) {
                capture(e, view(0.5, HOME.getY() + 4, STAGE.getZ() + 18, 180, 5), 70);
                Pixels now = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
                double changed = alone.stream().mapToDouble(p -> now.changed(p, 24)).min().orElse(0);
                if (changed > worst) {
                    worst = changed;
                    worstFrame = now;
                }
            }
            if (worst > own * 1.5 + 0.02) {
                b.save(label + "-without");
                worstFrame.save(label + "-with");
                e.problem(String.format("%s: captures changed %.1f%% of the player's screen (%.1f%% moves by itself)",
                        label, worst * 100, own * 100));
            }
        }
    }

    // ------------------------------------------------------------------ blocks, items, entities

    private static void everyBlock(Engine e) {
        for (Block block : blocks(NdiDisplays.MODID)) {
            home(e);
            List<BlockState> states = block.getStateDefinition().getPossibleStates();
            // Every state when there are few, an even sample when there are many.
            int step = Math.max(1, states.size() / (48 * e.rounds));
            List<BlockState> chosen = new ArrayList<>();
            for (int i = 0; i < states.size(); i += step) {
                chosen.add(states.get(i));
            }
            try {
                e.server(() -> {
                    for (int i = 0; i < chosen.size(); i++) {
                        level(e).setBlock(STAGE.offset((i % 8) * 3 - 11, 1 + (i / 8 % 3) * 3, (i / 24) * 4),
                                chosen.get(i), 3);
                    }
                });
                e.ticks(6);
                capture(e, view(0.5, HOME.getY() + 4, STAGE.getZ() + 18, 180, 5), 70);
                drainGlErrors(e, name(block));
                e.server(() -> {
                    for (int i = 0; i < chosen.size(); i++) {
                        level(e).destroyBlock(STAGE.offset((i % 8) * 3 - 11, 1 + (i / 8 % 3) * 3, (i / 24) * 4), true);
                    }
                });
                e.ticks(3);
            } catch (RuntimeException ex) {
                e.problem(name(block) + ": " + Engine.trace(ex));
            }
        }
    }

    private static void drainGlErrors(Engine e, String what) {
        e.atFrameStart(() -> {
            while (GL11C.glGetError() != GL11C.GL_NO_ERROR) {
                // Whatever came before this scenario is not its fault.
            }
            return null;
        });
        e.frames(2);
        int error = e.atFrameStart(GL11C::glGetError);
        e.check(error == GL11C.GL_NO_ERROR, what + ": OpenGL error 0x" + Integer.toHexString(error));
    }

    /** Top and bottom of the world, and a wall bigger than anyone should build. */
    private static void worldLimits(Engine e) {
        home(e);
        Block panel = NdiDisplays.LED_PANEL.get();
        e.server(() -> {
            ServerLevel level = level(e);
            for (Block block : blocks(NdiDisplays.MODID)) {
                for (int y : new int[]{level.getMinBuildHeight(), level.getMaxBuildHeight() - 1}) {
                    BlockPos pos = new BlockPos(20, y, 20);
                    level.setBlock(pos, block.defaultBlockState(), 3);
                    BlockEntity be = level.getBlockEntity(pos);
                    if (be != null) {
                        be.getUpdateTag();
                    }
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                }
            }
        });
        e.ticks(5);
        fill(e, STAGE.offset(-40, 0, 12), STAGE.offset(40, 40, 12), panel.defaultBlockState());
        e.ticks(60);
        fill(e, STAGE.offset(-40, 0, 12), STAGE.offset(40, 40, 12), Blocks.AIR.defaultBlockState());
        e.ticks(20);
    }

    private static void violence(Engine e) {
        for (Block block : blocks(NdiDisplays.MODID)) {
            home(e);
            BlockPos pos = STAGE.above();
            e.server(() -> {
                level(e).setBlock(pos, block.defaultBlockState(), 3);
                level(e).setBlock(pos.west(), Blocks.PISTON.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.piston.PistonBaseBlock.FACING, Direction.EAST), 3);
                level(e).setBlock(pos.west(2), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            });
            e.ticks(5);
            e.server(() -> level(e).explode(null, pos.getX(), pos.getY(), pos.getZ(), 3F,
                    Level.ExplosionInteraction.TNT));
            e.ticks(3);
            e.server(() -> level(e).getFluidTicks().getClass());
        }
        home(e);
        e.server(() -> BlockPos.betweenClosed(STAGE.offset(-12, -1, -6), STAGE.offset(12, -1, 14))
                .forEach(p -> level(e).setBlock(p, Blocks.GRASS_BLOCK.defaultBlockState(), 2)));
    }

    static List<Item> items() {
        return ForgeRegistries.ITEMS.getEntries().stream()
                .filter(entry -> entry.getKey().location().getNamespace().equals(NdiDisplays.MODID))
                .map(java.util.Map.Entry::getValue).toList();
    }

    /** Every item, used on the ground, in the air, sneaking, against every block of the mod. */
    private static void everyItem(Engine e) {
        home(e);
        for (Item item : items()) {
            ItemStack shown = new ItemStack(item);
            try {
                e.client(() -> shown.getTooltipLines(e.mc.player, net.minecraft.world.item.TooltipFlag.ADVANCED));
                for (boolean sneak : new boolean[]{false, true}) {
                    e.server(() -> {
                        player(e).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
                        player(e).setItemInHand(InteractionHand.OFF_HAND, new ItemStack(item));
                        level(e).setBlock(STAGE.above(2), NdiDisplays.LED_PANEL.get().defaultBlockState(), 3);
                    });
                    e.ticks(3);
                    for (Direction side : Direction.values()) {
                        e.client(() -> {
                            e.mc.player.setShiftKeyDown(sneak);
                            BlockPos pos = STAGE.above(2).relative(side.getOpposite(), 2).below();
                            e.mc.gameMode.useItemOn(e.mc.player, InteractionHand.MAIN_HAND,
                                    new BlockHitResult(Vec3.atCenterOf(pos), side, pos, false));
                        });
                    }
                    e.client(() -> {
                        e.mc.gameMode.useItem(e.mc.player, InteractionHand.MAIN_HAND);
                        e.mc.gameMode.useItem(e.mc.player, InteractionHand.OFF_HAND);
                    });
                    e.ticks(4);
                    e.client(() -> e.mc.setScreen(null));
                }
                for (Block block : blocks(NdiDisplays.MODID)) {
                    BlockPos pos = STAGE.offset(3, 1, -2);
                    e.server(() -> {
                        level(e).setBlock(pos, block.defaultBlockState(), 3);
                        ServerPlayer player = player(e);
                        ItemStack stack = new ItemStack(item);
                        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        player.gameMode.useItemOn(player, level(e), stack, InteractionHand.MAIN_HAND,
                                new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false));
                        level(e).setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                    });
                }
                // Worn, dropped, and framed.
                e.server(() -> {
                    player(e).setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(item));
                    player(e).drop(new ItemStack(item), true);
                });
                e.ticks(2);
            } catch (RuntimeException ex) {
                e.problem(ForgeRegistries.ITEMS.getKey(item) + ": " + Engine.trace(ex));
            }
            home(e);
        }
        e.client(() -> e.mc.player.setShiftKeyDown(false));
    }

    private static List<EntityType<?>> entityTypes() {
        return ForgeRegistries.ENTITY_TYPES.getEntries().stream()
                .filter(entry -> entry.getKey().location().getNamespace().equals(NdiDisplays.MODID))
                .<EntityType<?>>map(java.util.Map.Entry::getValue).toList();
    }

    private static void entities(Engine e) {
        for (EntityType<?> type : entityTypes()) {
            home(e);
            String what = String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(type));
            try {
                Entity entity = e.server(() -> {
                    Entity created = type.create(level(e));
                    if (created != null) {
                        created.moveTo(STAGE.getX() + 0.5, STAGE.getY() + 2, STAGE.getZ() + 0.5, 0, 0);
                        level(e).addFreshEntity(created);
                    }
                    return created;
                });
                if (entity == null) {
                    continue;
                }
                e.ticks(10);
                e.server(() -> {
                    if (!entity.isRemoved()) {
                        player(e).startRiding(entity, true);
                    }
                });
                e.ticks(10);
                capture(e, view(0.5, HOME.getY() + 4, STAGE.getZ() + 8, 180, 5), 70);
                // Killed under the rider, the way /kill or a chunk purge would.
                e.server(() -> entity.discard());
                e.ticks(5);
                e.server(() -> {
                    CompoundTag saved = new CompoundTag();
                    Entity again = type.create(level(e));
                    again.saveWithoutId(saved);
                    again.load(saved);
                });
            } catch (RuntimeException ex) {
                e.problem(what + ": " + Engine.trace(ex));
            }
        }
        home(e);
    }

    // ------------------------------------------------------------------ gui

    /** Opens each block's and item's screen and mashes every control at several window scales. */
    private static void guiMonkey(Engine e) {
        Fuzz fuzz = new Fuzz(e.seed);
        int opened = 0;
        int scaleBefore = e.client(() -> e.mc.options.guiScale().get());
        try {
            for (Block block : blocks(NdiDisplays.MODID)) {
                home(e);
                BlockPos pos = STAGE.above(1).north(5);
                e.server(() -> level(e).setBlock(pos, block.defaultBlockState(), 3));
                e.ticks(4);
                for (int scale : new int[]{1, 4, 2}) {
                    e.client(() -> {
                        e.mc.options.guiScale().set(scale);
                        e.mc.resizeDisplay();
                        e.mc.gameMode.useItemOn(e.mc.player, InteractionHand.MAIN_HAND,
                                new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false));
                    });
                    e.ticks(4);
                    opened += mash(e, fuzz, name(block) + " @scale " + scale, 60 * e.rounds) ? 1 : 0;
                    e.client(() -> e.mc.setScreen(null));
                }
            }
            for (Item item : items()) {
                home(e);
                e.server(() -> player(e).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item)));
                for (boolean sneak : new boolean[]{false, true}) {
                    e.ticks(3);
                    e.client(() -> {
                        e.mc.player.setShiftKeyDown(sneak);
                        e.mc.gameMode.useItem(e.mc.player, InteractionHand.MAIN_HAND);
                    });
                    e.ticks(4);
                    opened += mash(e, fuzz, ForgeRegistries.ITEMS.getKey(item) + (sneak ? " sneaking" : ""),
                            60 * e.rounds) ? 1 : 0;
                    e.client(() -> {
                        e.mc.setScreen(null);
                        e.mc.player.setShiftKeyDown(false);
                    });
                }
            }
        } finally {
            e.client(() -> {
                e.mc.options.guiScale().set(scaleBefore);
                e.mc.resizeDisplay();
            });
            home(e);
        }
        Testkit.LOG.info("[testkit] gui.monkey mashed {} screens", opened);
        e.check(opened >= 10, "only " + opened + " screens opened; the interaction path is broken");
    }

    static boolean ours(Screen screen) {
        return screen != null && screen.getClass().getName().startsWith("dev.nano.ndidisplays");
    }

    private static boolean mash(Engine e, Fuzz fuzz, String what, int presses) {
        if (!e.client(() -> ours(e.mc.screen))) {
            return false;
        }
        Random random = fuzz.random;
        for (int i = 0; i < presses; i++) {
            boolean open = e.client(() -> {
                Screen screen = e.mc.screen;
                if (!ours(screen)) {
                    return false;
                }
                try {
                    List<AbstractWidget> widgets = new ArrayList<>();
                    for (var child : screen.children()) {
                        if (child instanceof AbstractWidget w && w.visible) {
                            widgets.add(w);
                        }
                    }
                    double x = random.nextDouble() * screen.width;
                    double y = random.nextDouble() * screen.height;
                    if (!widgets.isEmpty() && random.nextInt(4) != 0) {
                        AbstractWidget w = widgets.get(random.nextInt(widgets.size()));
                        // Done buttons would end the run early; leave most of those presses out.
                        String text = w.getMessage().getString().toLowerCase(java.util.Locale.ROOT);
                        if (text.matches(".*(done|close|cancel|take control).*") && random.nextInt(8) != 0) {
                            return true;
                        }
                        x = w.getX() + random.nextDouble() * w.getWidth();
                        y = w.getY() + random.nextDouble() * w.getHeight();
                    }
                    switch (random.nextInt(8)) {
                        case 0 -> {
                            for (char c : fuzz.aString().toCharArray()) {
                                screen.charTyped(c, 0);
                            }
                        }
                        case 1 -> screen.keyPressed(new int[]{257, 259, 261, 258, 262, 263, 264, 265, 86}
                                [random.nextInt(9)], 0, random.nextInt(3));
                        case 2 -> screen.mouseScrolled(x, y, random.nextInt(9) - 4);
                        case 3 -> {
                            screen.mouseClicked(x, y, 0);
                            screen.mouseDragged(x + 60, y, 0, 60, 0);
                            screen.mouseReleased(x + 60, y, 0);
                        }
                        default -> {
                            screen.mouseMoved(x, y);
                            screen.mouseClicked(x, y, random.nextInt(8) == 0 ? 1 : 0);
                            screen.mouseReleased(x, y, 0);
                        }
                    }
                } catch (Throwable t) {
                    e.problem(what + " (" + screen.getClass().getSimpleName() + "): " + Engine.trace(t));
                    return false;
                }
                return true;
            });
            if (!open) {
                break;
            }
            if (i % 10 == 0) {
                e.frames(1);
            }
        }
        e.ticks(1);
        return true;
    }

    // ------------------------------------------------------------------ network and saves

    /** Every packet class the mod registers, found by looking, so new ones are covered for free. */
    private static List<Class<?>> packets() {
        List<Class<?>> found = new ArrayList<>();
        var file = net.minecraftforge.fml.ModList.get().getModFileById(NdiDisplays.MODID).getFile();
        file.getScanResult().getClasses().forEach(data -> {
            String name = data.clazz().getClassName();
            if (name.startsWith("dev.nano.ndidisplays.net.") && name.endsWith("Packet")) {
                try {
                    Class<?> type = Class.forName(name);
                    if (type.isRecord()) {
                        found.add(type);
                    }
                } catch (ClassNotFoundException ignored) {
                }
            }
        });
        found.sort(Comparator.comparing(Class::getName));
        return found;
    }

    /** Server-to-client packets: sending these upstream proves nothing the client would do. */
    private static final List<String> CLIENTBOUND =
            List.of("ActiveCamSnapshotPacket", "HoistGroupListPacket", "WinchMotionPacket");

    private static void fuzzPackets(Engine e) throws Exception {
        home(e);
        Fuzz fuzz = new Fuzz(e.seed);
        List<Block> targets = blocks(NdiDisplays.MODID).stream()
                .filter(b -> b instanceof net.minecraft.world.level.block.EntityBlock).toList();
        List<BlockPos> positions = new ArrayList<>();
        e.server(() -> {
            for (int i = 0; i < targets.size(); i++) {
                BlockPos pos = STAGE.offset((i % 6) * 4 - 10, 4, (i / 6) * 3 - 4);
                level(e).setBlock(pos, targets.get(i).defaultBlockState(), 3);
                positions.add(pos);
            }
        });
        UUID drone = e.server(() -> {
            Entity entity = NdiDisplays.DRONE.get().create(level(e));
            entity.moveTo(2, HOME.getY() + 2, 4, 0, 0);
            level(e).addFreshEntity(entity);
            return entity.getUUID();
        });
        e.ticks(10);
        for (Class<?> type : packets()) {
            if (CLIENTBOUND.contains(type.getSimpleName())) {
                continue;
            }
            for (int i = 0; i < 4 * e.rounds; i++) {
                for (int p = 0; p < positions.size(); p++) {
                    Object packet = fuzz.record(type, positions.get(p), drone);
                    e.client(() -> {
                        e.mc.player.getInventory().selected = fuzz.random.nextInt(9);
                        try {
                            (packet instanceof dev.nano.ndidisplays.net.ComputerDesktopPacket ? NetworkHandler.DESKTOPS : NetworkHandler.CHANNEL).sendToServer(packet);
                        } catch (io.netty.handler.codec.EncoderException tooLong) {
                            // The client refuses to send it; the server never sees it.
                        }
                    });
                }
            }
            e.ticks(2);
            if (e.client(() -> e.mc.player == null || e.mc.getConnection() == null)) {
                throw new Engine.Failure("disconnected after fuzzing " + type.getSimpleName());
            }
            // Positions that went non-finite are what later breaks rendering and saving.
            String bad = e.server(() -> nonFinite(e, positions));
            if (bad != null) {
                e.problem(type.getSimpleName() + " put a non-finite number into " + bad);
                e.server(() -> positions.forEach(pos -> {
                    BlockState state = level(e).getBlockState(pos);
                    level(e).removeBlockEntity(pos);
                    level(e).setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                    level(e).setBlock(pos, state, 3);
                }));
                e.server(() -> {
                    Entity flown = level(e).getEntity(drone);
                    if (flown != null && nonFinite(flown.saveWithoutId(new CompoundTag())) != null) {
                        flown.discard();
                    }
                });
            }
        }
        e.ticks(20);
        capture(e, view(0.5, HOME.getY() + 5, STAGE.getZ() + 18, 180, 5), 70);
        home(e);
    }

    private static String nonFinite(Engine e, List<BlockPos> positions) {
        for (BlockPos pos : positions) {
            BlockEntity be = level(e).getBlockEntity(pos);
            if (be != null) {
                String key = nonFinite(be.saveWithoutMetadata());
                if (key != null) {
                    return be.getClass().getSimpleName() + "." + key;
                }
            }
        }
        for (Entity entity : level(e).getAllEntities()) {
            String key = entity instanceof ServerPlayer ? null : nonFinite(entity.saveWithoutId(new CompoundTag()));
            if (key != null) {
                return entity.getClass().getSimpleName() + "." + key;
            }
        }
        return null;
    }

    private static String nonFinite(net.minecraft.nbt.Tag tag) {
        if (tag instanceof CompoundTag compound) {
            for (String key : compound.getAllKeys()) {
                String inner = nonFinite(compound.get(key));
                if (inner != null) {
                    return inner.isEmpty() ? key : key + "." + inner;
                }
            }
        } else if (tag instanceof net.minecraft.nbt.ListTag list) {
            for (net.minecraft.nbt.Tag element : list) {
                String inner = nonFinite(element);
                if (inner != null) {
                    return inner.isEmpty() ? "[]" : "[]." + inner;
                }
            }
        } else if (tag instanceof net.minecraft.nbt.FloatTag f && !Float.isFinite(f.getAsFloat())
                || tag instanceof net.minecraft.nbt.DoubleTag d && !Double.isFinite(d.getAsDouble())) {
            return "";
        }
        return null;
    }

    /** A position is the client's claim: aiming a packet far away must not make the server load chunks. */
    private static void unloadedPositions(Engine e) throws Exception {
        home(e);
        Fuzz fuzz = new Fuzz(e.seed);
        int x = 1_000_000;
        for (Class<?> type : packets()) {
            if (CLIENTBOUND.contains(type.getSimpleName())) {
                continue;
            }
            x += 4096;
            BlockPos far = new BlockPos(x, 0, 0);
            Object packet = fuzz.record(type, far, UUID.randomUUID());
            e.client(() -> {
                try {
                    (packet instanceof dev.nano.ndidisplays.net.ComputerDesktopPacket
                            ? NetworkHandler.DESKTOPS : NetworkHandler.CHANNEL).sendToServer(packet);
                } catch (io.netty.handler.codec.EncoderException ignored) {
                }
            });
            e.ticks(2);
            if (e.server(() -> level(e).getChunkSource().getChunkNow(far.getX() >> 4, 0) != null)) {
                e.problem(type.getSimpleName() + " made the server generate a chunk a million blocks away");
            }
        }
    }

    private static void fuzzNbt(Engine e) {
        Fuzz fuzz = new Fuzz(e.seed);
        for (Block block : blocks(NdiDisplays.MODID)) {
            if (!(block instanceof net.minecraft.world.level.block.EntityBlock)) {
                continue;
            }
            home(e);
            BlockPos pos = STAGE.above();
            for (int i = 0; i < 12 * e.rounds; i++) {
                CompoundTag[] used = new CompoundTag[1];
                try {
                    e.server(() -> {
                        level(e).setBlock(pos, block.defaultBlockState(), 3);
                        BlockEntity be = level(e).getBlockEntity(pos);
                        if (be == null) {
                            return;
                        }
                        used[0] = fuzz.corrupt(be.saveWithFullMetadata());
                        be.load(used[0]);
                        be.setChanged();
                        level(e).sendBlockUpdated(pos, be.getBlockState(), be.getBlockState(), 3);
                        be.saveWithFullMetadata();
                    });
                    e.ticks(1);
                } catch (RuntimeException ex) {
                    e.problem(name(block) + " loading " + used[0] + ": " + Engine.trace(ex));
                }
            }
            e.ticks(3);
            e.frames(3);
            e.server(() -> level(e).setBlock(pos, Blocks.AIR.defaultBlockState(), 3));
        }
        Fuzz entities = new Fuzz(e.seed + 1);
        for (EntityType<?> type : entityTypes()) {
            for (int i = 0; i < 12 * e.rounds; i++) {
                CompoundTag[] used = new CompoundTag[1];
                try {
                    e.server(() -> {
                        Entity entity = type.create(level(e));
                        entity.moveTo(STAGE.getX(), STAGE.getY() + 3, STAGE.getZ());
                        CompoundTag saved = entity.saveWithoutId(new CompoundTag());
                        used[0] = entities.corrupt(saved);
                        // Vanilla owns these; a broken value there is not this mod's to survive.
                        for (String vanilla : List.of("Pos", "Motion", "Rotation", "UUID", "Air", "Fire")) {
                            if (saved.contains(vanilla)) {
                                used[0].put(vanilla, saved.get(vanilla));
                            }
                        }
                        entity.load(used[0]);
                        level(e).addFreshEntity(entity);
                    });
                    e.ticks(1);
                } catch (RuntimeException ex) {
                    e.problem(ForgeRegistries.ENTITY_TYPES.getKey(type) + " loading " + used[0] + ": " + Engine.trace(ex));
                }
            }
            e.ticks(5);
            home(e);
        }
    }

    /** Leaves the world with one of everything in it and comes back. */
    private static void reload(Engine e) {
        home(e);
        List<Block> all = blocks(NdiDisplays.MODID);
        List<BlockPos> placed = new ArrayList<>();
        e.server(() -> {
            for (int i = 0; i < all.size(); i++) {
                BlockPos pos = STAGE.offset((i % 6) * 4 - 10, 4, (i / 6) * 3 - 4);
                level(e).setBlock(pos, all.get(i).defaultBlockState(), 3);
                placed.add(pos);
            }
        });
        e.ticks(20);
        List<String> before = e.server(() -> snapshot(e, placed));
        String folder = e.server(() -> e.mc.getSingleplayerServer().getWorldPath(
                net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString());
        e.client(() -> {
            e.mc.level.disconnect();
            e.mc.clearLevel(new net.minecraft.client.gui.screens.TitleScreen());
            e.mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
        });
        e.until("the title screen", 60, () -> e.mc.level == null && e.mc.getSingleplayerServer() == null);
        e.frames(10);
        e.client(() -> e.mc.createWorldOpenFlows().loadLevel(e.mc.screen, folder));
        e.until("the world", 120, () -> e.mc.player != null && e.mc.screen == null);
        e.ticks(40);
        List<String> after = e.server(() -> snapshot(e, placed));
        for (int i = 0; i < placed.size(); i++) {
            e.check(before.get(i).equals(after.get(i)),
                    "changed by saving and loading: " + before.get(i) + " became " + after.get(i));
        }
        home(e);
    }

    private static List<String> snapshot(Engine e, List<BlockPos> placed) {
        List<String> out = new ArrayList<>();
        for (BlockPos pos : placed) {
            BlockEntity be = level(e).getBlockEntity(pos);
            out.add(level(e).getBlockState(pos) + (be == null ? "" : " " + be.saveWithoutMetadata()));
        }
        return out;
    }

    private static void dimensionHop(Engine e) {
        home(e);
        List<Block> all = blocks(NdiDisplays.MODID);
        e.server(() -> {
            for (int i = 0; i < all.size(); i++) {
                level(e).setBlock(STAGE.offset((i % 6) * 4 - 10, 4, (i / 6) * 3 - 4), all.get(i).defaultBlockState(), 3);
            }
        });
        e.ticks(10);
        for (var key : List.of(Level.NETHER, Level.END, Level.OVERWORLD)) {
            e.server(() -> {
                ServerLevel to = e.mc.getSingleplayerServer().getLevel(key);
                player(e).teleportTo(to, 0.5, key == Level.OVERWORLD ? HOME.getY() : 80, 0.5, 0, 0);
                player(e).getAbilities().flying = true;
                player(e).onUpdateAbilities();
            });
            e.until("arrival in " + key.location(), 60,
                    () -> e.mc.level != null && e.mc.level.dimension() == key && e.mc.screen == null);
            for (int i = 0; i < 10; i++) {
                capture(e, view(0.5, 90, 5, i * 36, 10), 70);
                e.frames(2);
            }
        }
        // Dying with cameras around, then respawning.
        e.server(() -> player(e).kill());
        e.ticks(10);
        e.client(() -> e.mc.player.respawn());
        e.until("respawn", 30, () -> e.mc.player != null && e.mc.player.isAlive());
        home(e);
    }

    private static void resourceReload(Engine e) {
        home(e);
        e.server(() -> level(e).setBlock(STAGE.above(), NdiDisplays.LED_PANEL.get().defaultBlockState(), 3));
        var done = e.client(() -> e.mc.reloadResourcePacks());
        e.until("the resource reload", 240, () -> done.isDone() && e.mc.getOverlay() == null);
        e.ticks(10);
        compareWithCaptures(e, "after-resource-reload", 0.01);
        home(e);
    }

    /** Return-to-home from a hover: up to the safe altitude first, or as high as a ceiling lets it, then home. */
    private static void rthFliesHome(Engine e, boolean ceiling) {
        net.minecraft.world.phys.Vec3 homeSpot = new net.minecraft.world.phys.Vec3(2.5, HOME.getY(), 4.5);
        BlockPos from = HOME.offset(0, 5, 2);
        BlockPos to = HOME.offset(13, 5, 7);
        if (ceiling) {
            e.server(() -> BlockPos.betweenClosed(from, to).forEach(pos ->
                    level(e).setBlock(pos, Blocks.STONE.defaultBlockState(), 3)));
        }
        dev.nano.ndidisplays.entity.DroneEntity drone = e.server(() -> {
            var made = dev.nano.ndidisplays.entity.DroneEntity.create(level(e), homeSpot, 0.0F);
            level(e).addFreshEntity(made);
            made.toggleRth(null); // remembers this spot as home
            made.toggleRth(null);
            made.setPos(homeSpot.add(8.0, 2.5, 0.0));
            return made;
        });
        try {
            e.ticks(10);
            e.server(() -> drone.toggleRth(null));
            double peak = 0.0;
            boolean active = true;
            for (int i = 0; i < 400 && active; i++) {
                e.ticks(1);
                peak = Math.max(peak, e.server(() -> drone.getY()) - homeSpot.y);
                active = e.server(() -> drone.isRthActive());
            }
            double off = e.server(() -> Math.hypot(drone.getX() - homeSpot.x, drone.getZ() - homeSpot.z));
            String seen = " (peak=" + peak + ", off=" + off + ", active=" + active + ")";
            if (ceiling) {
                e.check(!active && off < 1.0 && peak > 3.0 && peak < 5.0,
                        "RTH under a ceiling carries on home at the height it reached" + seen);
            } else {
                e.check(!active && off < 1.0 && peak >= 5.6,
                        "RTH from a hover climbs to safe altitude before flying home" + seen);
            }
        } finally {
            e.server(() -> {
                drone.discard();
                if (ceiling) {
                    BlockPos.betweenClosed(from, to).forEach(pos ->
                            level(e).setBlock(pos, Blocks.AIR.defaultBlockState(), 3));
                }
            });
        }
    }

    private static void droneControls(Engine e) {
        home(e);

        // 1. Deadzone & exponential curve math
        float[] center = dev.nano.ndidisplays.client.DroneFlightControl.applyRadialDeadzone(0.06F, -0.06F, 0.14F);
        e.check(center[0] == 0.0F && center[1] == 0.0F, "radial deadzone zeroes center jitter");
        float[] diag = dev.nano.ndidisplays.client.DroneFlightControl.applyRadialDeadzone(0.7F, -0.7F, 0.14F);
        e.check(diag[0] > 0.5F && diag[1] < -0.5F && Math.abs(diag[0] + diag[1]) < 1e-4F,
                "radial deadzone preserves symmetric diagonal vector");
        e.check(Math.abs(dev.nano.ndidisplays.client.DroneFlightControl.applyExpo(0.5F, 0.5F) - 0.3125F) < 1e-4F,
                "expo softens center response while keeping endpoints at 1.0");
        e.check(Math.abs(dev.nano.ndidisplays.client.DroneFlightControl.applyExpo(1.0F, 0.5F) - 1.0F) < 1e-4F,
                "expo hits full deflection at 1.0");

        var mode2 = dev.nano.ndidisplays.client.DroneFlightControl.StickMode.MODE_2;
        var mode1 = dev.nano.ndidisplays.client.DroneFlightControl.StickMode.MODE_1;
        var mode3 = dev.nano.ndidisplays.client.DroneFlightControl.StickMode.MODE_3;
        var mode4 = dev.nano.ndidisplays.client.DroneFlightControl.StickMode.MODE_4;
        var fpsMode = dev.nano.ndidisplays.client.DroneFlightControl.StickMode.FPS;
        var norm = dev.nano.ndidisplays.client.DroneFlightControl.FlightMode.NORMAL;
        var leftStick = dev.nano.ndidisplays.client.StickBinding.left();
        var rightStick = dev.nano.ndidisplays.client.StickBinding.right();

        // 2a. Xbox Wireless Controller (GLFW Gamepad) in Mode 2
        boolean[] xboxButtons = new boolean[15];
        xboxButtons[5] = true; // RB -> modeNext
        xboxButtons[9] = true; // L3 -> brake
        xboxButtons[10] = true; // R3 -> gimbalReset
        var xboxSnap = new dev.nano.ndidisplays.client.DroneGamepad.Snapshot(
                0, "Xbox Wireless Controller", true, xboxButtons,
                new float[]{1.0F, -1.0F, 1.0F, -1.0F, -1.0F, 1.0F},
                new float[]{1.0F, -1.0F, 1.0F, -1.0F, -1.0F, 1.0F});
        var xboxState = dev.nano.ndidisplays.client.DroneGamepad.evaluate(
                xboxSnap, mode2, norm, leftStick, rightStick, false);
        e.check(xboxState.family() == dev.nano.ndidisplays.client.DroneGamepad.ControllerFamily.XBOX,
                "detects Xbox controller family");
        e.check(xboxState.vertical() > 0.5F && xboxState.yawRate() > 0.5F,
                "Xbox Mode 2 LS up/right maps to climb + yaw right");
        e.check(xboxState.forward() > 0.5F && xboxState.strafe() < -0.5F,
                "Xbox Mode 2 RS up/right maps to pitch forward + roll right");
        e.check(xboxState.gimbalPitchRate() < -0.9F,
                "Xbox Mode 2 RT pitches gimbal up");
        e.check(xboxState.modeNext() && xboxState.brake() && xboxState.gimbalReset(),
                "Xbox RB/L3/R3 map to modeNext/brake/gimbalReset");

        // 2b. PS4 DualShock 4 (GLFW Gamepad + raw Linux evdev + raw Windows D-Input)
        var ps4PadSnap = new dev.nano.ndidisplays.client.DroneGamepad.Snapshot(
                1, "PS4 Controller", true, new boolean[15],
                new float[]{0.0F, 0.0F, -1.0F, 1.0F, 1.0F, -1.0F},
                new float[]{0.0F, 0.0F, -1.0F, 1.0F, 1.0F, -1.0F});
        var ps4Pad = dev.nano.ndidisplays.client.DroneGamepad.evaluate(
                ps4PadSnap, mode2, norm, leftStick, rightStick, false);
        e.check(ps4Pad.family() == dev.nano.ndidisplays.client.DroneGamepad.ControllerFamily.PS4,
                "detects PS4 controller family");
        e.check(ps4Pad.strafe() > 0.5F && ps4Pad.forward() < -0.5F && ps4Pad.gimbalPitchRate() > 0.9F,
                "PS4 Mode 2 RS left/down + L2 maps to roll left, reverse, gimbal down");

        var ps4EvdevSnap = new dev.nano.ndidisplays.client.DroneGamepad.Snapshot(
                1, "Sony Interactive Entertainment Wireless Controller", false, new boolean[15],
                new float[]{0.0F, -1.0F, -1.0F, 1.0F, -1.0F, -1.0F},
                new float[]{0.0F, -1.0F, -1.0F, 1.0F, -1.0F, -1.0F});
        var ps4Evdev = dev.nano.ndidisplays.client.DroneGamepad.evaluate(
                ps4EvdevSnap, mode2, norm, leftStick, rightStick, false);
        e.check(ps4Evdev.family() == dev.nano.ndidisplays.client.DroneGamepad.ControllerFamily.PS4
                        && ps4Evdev.vertical() > 0.9F && ps4Evdev.forward() > 0.5F && ps4Evdev.strafe() < -0.5F,
                "PS4 raw Linux evdev 6-axis maps LS=(0,1) L2=2 RS=(3,4) R2=5");

        var ps4WinSnap = new dev.nano.ndidisplays.client.DroneGamepad.Snapshot(
                1, "Wireless Controller", false, new boolean[15],
                new float[]{0.0F, 0.0F, 1.0F, -1.0F, 1.0F, -1.0F},
                new float[]{0.0F, 0.0F, 1.0F, -1.0F, 1.0F, -1.0F});
        var ps4Win = dev.nano.ndidisplays.client.DroneGamepad.evaluate(
                ps4WinSnap, mode2, norm, leftStick, rightStick, false);
        e.check(ps4Win.strafe() < -0.5F && ps4Win.forward() > 0.5F && ps4Win.gimbalPitchRate() < -0.9F,
                "PS4 raw Windows DirectInput maps RS=(2,5) L2=3 R2=4");

        // 2c. PS5 DualSense (GLFW Gamepad + raw Linux evdev)
        var ps5Snap = new dev.nano.ndidisplays.client.DroneGamepad.Snapshot(
                2, "DualSense Wireless Controller", true, new boolean[15],
                new float[]{-1.0F, 0.0F, 0.0F, -1.0F, -1.0F, -1.0F},
                new float[]{-1.0F, 0.0F, 0.0F, -1.0F, -1.0F, -1.0F});
        var ps5State = dev.nano.ndidisplays.client.DroneGamepad.evaluate(
                ps5Snap, mode2, norm, leftStick, rightStick, false);
        e.check(ps5State.family() == dev.nano.ndidisplays.client.DroneGamepad.ControllerFamily.PS5
                        && ps5State.yawRate() < -0.9F && ps5State.forward() > 0.9F,
                "PS5 DualSense Mode 2 maps yaw left + pitch forward");

        // 2d. Generic D-Input & Mode 1 / 3 / 4 / FPS stick layouts
        var genericSnap = new dev.nano.ndidisplays.client.DroneGamepad.Snapshot(
                3, "Generic USB Gamepad", false, new boolean[15],
                new float[]{0.0F, -1.0F, -1.0F, 1.0F, 0.0F, -1.0F},
                new float[]{0.0F, -1.0F, -1.0F, 1.0F, 0.0F, -1.0F});
        var m1 = dev.nano.ndidisplays.client.DroneGamepad.evaluate(
                genericSnap, mode1, norm, leftStick, rightStick, false);
        e.check(m1.family() == dev.nano.ndidisplays.client.DroneGamepad.ControllerFamily.GENERIC
                        && m1.forward() > 0.9F && m1.strafe() < -0.9F,
                "Generic Mode 1 swaps pitch to LS Y and keeps roll on RS X");

        var m3 = dev.nano.ndidisplays.client.DroneGamepad.evaluate(
                xboxSnap, mode3, norm, leftStick, rightStick, false);
        e.check(m3.forward() > 0.5F && m3.strafe() < -0.5F && m3.vertical() > 0.5F && m3.yawRate() > 0.5F,
                "Mode 3 maps LS=(pitch,roll) and RS=(throttle,yaw)");

        var m4 = dev.nano.ndidisplays.client.DroneGamepad.evaluate(
                xboxSnap, mode4, norm, leftStick, rightStick, false);
        e.check(m4.vertical() > 0.5F && m4.strafe() < -0.5F && m4.forward() > 0.5F && m4.yawRate() > 0.5F,
                "Mode 4 maps LS=(throttle,roll) and RS=(pitch,yaw)");

        var fps = dev.nano.ndidisplays.client.DroneGamepad.evaluate(
                xboxSnap, fpsMode, norm, leftStick, rightStick, false);
        e.check(fps.forward() > 0.5F && fps.strafe() < -0.5F && fps.yawRate() > 0.5F && fps.gimbalPitchRate() < -0.5F,
                "FPS mode maps full deflection on both sticks");
        // One stick at a time, so the two layouts cannot be confused: left stick up and right.
        var fpsLeft = dev.nano.ndidisplays.client.DroneFlightControl.mapSticks(fpsMode, 1.0F, -1.0F, 0, 0, 0, 0, false, 0);
        e.check(fpsLeft.forward() == 0 && fpsLeft.strafe() == 0 && fpsLeft.yawRate() > 0.5F
                && fpsLeft.gimbalPitchRate() < -0.5F, "FPS left stick only looks");
        var swappedLeft = dev.nano.ndidisplays.client.DroneFlightControl.mapSticks(
                dev.nano.ndidisplays.client.DroneFlightControl.StickMode.FPS_SWAPPED, 1.0F, -1.0F, 0, 0, 0, 0, false, 0);
        e.check(swappedLeft.forward() > 0.5F && swappedLeft.strafe() < -0.5F && swappedLeft.yawRate() == 0
                && swappedLeft.gimbalPitchRate() == 0, "FPS swapped left stick only moves");

        // Calibrated PlayStation pad, raw: LS=(0,1), RS=(2,5), L2=3, R2=4. At rest first, as after calibrating.
        var calibratedLook = new dev.nano.ndidisplays.client.StickBinding(2, 5, false, false);
        dev.nano.ndidisplays.client.DroneGamepad.noteCenters(new dev.nano.ndidisplays.client.DroneGamepad.Snapshot(4, "Wireless Controller", false, new boolean[15],
                new float[]{0, 0, 0, -1.0F, -1.0F, 0}, new float[]{0, 0, 0, -1.0F, -1.0F, 0}));
        float[] fullPush = {0, 0, -1.0F, -1.0F, -1.0F, -1.0F};
        var pushed = dev.nano.ndidisplays.client.DroneGamepad.evaluate(new dev.nano.ndidisplays.client.DroneGamepad.Snapshot(4, "Wireless Controller", false,
                new boolean[15], fullPush, fullPush), fpsMode, norm, leftStick, calibratedLook, false);
        e.check(pushed.forward() > 0.5F && pushed.strafe() > 0.5F, "calibrated stick still works at full push");
        float[] triggersHeld = {0, 0, 0, 1.0F, 1.0F, 0};
        var held = dev.nano.ndidisplays.client.DroneGamepad.evaluate(new dev.nano.ndidisplays.client.DroneGamepad.Snapshot(4, "Wireless Controller", false,
                new boolean[15], triggersHeld, triggersHeld), fpsMode, norm, leftStick, calibratedLook, false);
        e.check(held.forward() == 0 && held.strafe() == 0, "triggers do not leak into a calibrated stick");

        // 2e. DronePhysics: asymmetric climb/descent, rotor RPM spooling, RTH 3-phase state machine & stick override
        var climbRes = dev.nano.ndidisplays.entity.DronePhysics.step(new dev.nano.ndidisplays.entity.DronePhysics.StepInput(
                new net.minecraft.world.phys.Vec3(0, 10, 0), net.minecraft.world.phys.Vec3.ZERO,
                0, 0, 0, 0, true, false, true, false, 0, 0, 1.0F, 8.0F, norm,
                new net.minecraft.world.phys.Vec3(0, 0, 0), dev.nano.ndidisplays.entity.DronePhysics.RthPhase.NONE));
        var descRes = dev.nano.ndidisplays.entity.DronePhysics.step(new dev.nano.ndidisplays.entity.DronePhysics.StepInput(
                new net.minecraft.world.phys.Vec3(0, 10, 0), net.minecraft.world.phys.Vec3.ZERO,
                0, 0, 0, 0, true, false, true, false, 0, 0, -1.0F, 8.0F, norm,
                new net.minecraft.world.phys.Vec3(0, 0, 0), dev.nano.ndidisplays.entity.DronePhysics.RthPhase.NONE));
        e.check(Math.abs(descRes.velocity().y) < climbRes.velocity().y && climbRes.rotorRpm() > 0.05F,
                "descent rate is capped slower than climb rate and rotors spool up smoothly");

        var rthClimb = dev.nano.ndidisplays.entity.DronePhysics.step(new dev.nano.ndidisplays.entity.DronePhysics.StepInput(
                new net.minecraft.world.phys.Vec3(10, 2, 0), net.minecraft.world.phys.Vec3.ZERO,
                0, 0, 0, 0.5F, true, false, true, false, 0, 0, 0, 8.0F, norm,
                new net.minecraft.world.phys.Vec3(0, 0, 0), dev.nano.ndidisplays.entity.DronePhysics.RthPhase.CLIMB));
        var rthTransit = dev.nano.ndidisplays.entity.DronePhysics.step(new dev.nano.ndidisplays.entity.DronePhysics.StepInput(
                new net.minecraft.world.phys.Vec3(10, 8, 0), net.minecraft.world.phys.Vec3.ZERO,
                0, 0, 0, 0.8F, true, false, true, false, 0, 0, 0, 8.0F, norm,
                new net.minecraft.world.phys.Vec3(0, 0, 0), dev.nano.ndidisplays.entity.DronePhysics.RthPhase.CLIMB));
        var rthOverride = dev.nano.ndidisplays.entity.DronePhysics.step(new dev.nano.ndidisplays.entity.DronePhysics.StepInput(
                new net.minecraft.world.phys.Vec3(10, 8, 0), net.minecraft.world.phys.Vec3.ZERO,
                0, 0, 0, 0.8F, true, false, true, false, 0.8F, 0, 0, 8.0F, norm,
                new net.minecraft.world.phys.Vec3(0, 0, 0), dev.nano.ndidisplays.entity.DronePhysics.RthPhase.TRANSIT));
        e.check(rthClimb.rthPhase() == dev.nano.ndidisplays.entity.DronePhysics.RthPhase.CLIMB
                        && rthClimb.velocity().y > 0.5
                        && rthTransit.rthPhase() == dev.nano.ndidisplays.entity.DronePhysics.RthPhase.TRANSIT
                        && rthOverride.rthPhase() == dev.nano.ndidisplays.entity.DronePhysics.RthPhase.NONE,
                "RTH climbs to safe altitude, transitions to transit, and cancels immediately on pilot stick input");
        rthFliesHome(e, false);
        rthFliesHome(e, true);

        e.check(dev.nano.ndidisplays.client.DroneGamepad.trigger(-1.0F) == 0.0F
                        && dev.nano.ndidisplays.client.DroneGamepad.trigger(0.0F) > 0.4F
                        && dev.nano.ndidisplays.client.DroneGamepad.trigger(1.0F) == 1.0F,
                "L2/R2 trigger curve maps -1..+1 smoothly with no mid-pull dead spot");

        // 3. In-world DroneEntity + DronePilotMode end-to-end flight: remote FPV (pilot stays grounded)
        net.minecraft.world.phys.Vec3 pilotStartPos = e.server(() -> player(e).position());
        UUID droneId = e.server(() -> {
            var drone = dev.nano.ndidisplays.entity.DroneEntity.create(level(e),
                    new net.minecraft.world.phys.Vec3(2.5, HOME.getY() + 1.0, 4.5), 0.0F);
            level(e).addFreshEntity(drone);
            drone.enterPilot(player(e));
            return drone.getUUID();
        });
        e.ticks(4);
        e.check(e.server(() -> {
            var entity = level(e).getEntity(droneId);
            return entity instanceof dev.nano.ndidisplays.entity.DroneEntity d
                    && d.isPilotedBy(player(e))
                    && player(e).getVehicle() == null;
        }), "pilot controls drone remotely without sitting on it");

        e.client(() -> {
            e.mc.player.setYRot(0.0F);
            e.mc.player.setXRot(0.0F);
            e.mc.player.yRotO = 0.0F;
            e.mc.player.xRotO = 0.0F;
        });

        try {
            // Cine mode forward + climb via real client KeyMappings
            e.client(() -> {
                dev.nano.ndidisplays.client.DronePilotMode.setFlightMode(
                        dev.nano.ndidisplays.client.DroneFlightControl.FlightMode.CINE);
                e.mc.options.keyUp.setDown(true);
                e.mc.options.keyJump.setDown(true);
            });
            double zStart = e.server(() -> level(e).getEntity(droneId).getZ());
            e.ticks(15);
            e.client(() -> {
                e.mc.options.keyUp.setDown(false);
                e.mc.options.keyJump.setDown(false);
            });
            double dCine = e.server(() -> level(e).getEntity(droneId).getZ()) - zStart;
            float cinePitch = e.server(() -> ((dev.nano.ndidisplays.entity.DroneEntity) level(e).getEntity(droneId)).bodyPitch());
            e.check(dCine > 0.4 && cinePitch > 0.4F
                            && cinePitch <= dev.nano.ndidisplays.client.DroneFlightControl.FlightMode.CINE.maxTiltDeg() + 0.5F,
                    "Cine mode flies forward smoothly with bounded airframe pitch (d=" + dCine + ", pitch=" + cinePitch + ")");

            // Sport mode forward + yaw right + gimbal up
            e.client(() -> {
                dev.nano.ndidisplays.client.DronePilotMode.setFlightMode(
                        dev.nano.ndidisplays.client.DroneFlightControl.FlightMode.SPORT);
                e.mc.options.keyUp.setDown(true);
            });
            double zSportStart = e.server(() -> level(e).getEntity(droneId).getZ());
            e.ticks(15);
            e.client(() -> e.mc.options.keyUp.setDown(false));
            double dSport = e.server(() -> level(e).getEntity(droneId).getZ()) - zSportStart;
            float sportPitch = e.server(() -> ((dev.nano.ndidisplays.entity.DroneEntity) level(e).getEntity(droneId)).bodyPitch());
            e.check(dSport > dCine * 1.5 && sportPitch > cinePitch,
                    "Sport mode flies noticeably faster and banks steeper than Cine (dSport=" + dSport
                            + ", dCine=" + dCine + ", sportPitch=" + sportPitch + ")");

            // Hover brake locks position rapidly even if forward key is still held
            e.client(() -> {
                e.mc.options.keyUp.setDown(true);
                dev.nano.ndidisplays.client.DronePilotMode.Keys.HOVER_BRAKE.setDown(true);
            });
            e.ticks(15);
            e.client(() -> {
                e.mc.options.keyUp.setDown(false);
                dev.nano.ndidisplays.client.DronePilotMode.Keys.HOVER_BRAKE.setDown(false);
            });
            double brakedSpeed = e.server(() -> ((dev.nano.ndidisplays.entity.DroneEntity) level(e).getEntity(droneId)).speedMetersPerSec());
            e.check(brakedSpeed < 0.25, "hover brake damps velocity to near-zero hover (speed=" + brakedSpeed + ")");

            // Strafe right (keyRight) at yaw=0 moves -X and banks right (bodyRoll > 0)
            e.client(() -> {
                dev.nano.ndidisplays.client.DronePilotMode.setFlightMode(
                        dev.nano.ndidisplays.client.DroneFlightControl.FlightMode.NORMAL);
                e.mc.player.setYRot(0.0F);
                e.mc.player.yRotO = 0.0F;
                e.mc.options.keyRight.setDown(true);
            });
            double xStart = e.server(() -> level(e).getEntity(droneId).getX());
            e.ticks(12);
            e.client(() -> e.mc.options.keyRight.setDown(false));
            double xEnd = e.server(() -> level(e).getEntity(droneId).getX());
            float rollRight = e.server(() -> ((dev.nano.ndidisplays.entity.DroneEntity) level(e).getEntity(droneId)).bodyRoll());
            e.check(xEnd < xStart - 0.4 && rollRight > 0.8F,
                    "strafing right moves -X when facing South and banks right wing down (dx=" + (xEnd - xStart)
                            + ", roll=" + rollRight + ")");

            // Keyboard yaw right & gimbal up via pro arrow keys
            float yawBefore = e.client(() -> e.mc.player.getYRot());
            float pitchBefore = e.client(() -> e.mc.player.getXRot());
            e.client(() -> {
                dev.nano.ndidisplays.client.DronePilotMode.Keys.YAW_RIGHT.setDown(true);
                dev.nano.ndidisplays.client.DronePilotMode.Keys.GIMBAL_UP.setDown(true);
            });
            e.frames(6);
            e.client(() -> {
                dev.nano.ndidisplays.client.DronePilotMode.Keys.YAW_RIGHT.setDown(false);
                dev.nano.ndidisplays.client.DronePilotMode.Keys.GIMBAL_UP.setDown(false);
            });
            float yawAfter = e.client(() -> e.mc.player.getYRot());
            float pitchAfter = e.client(() -> e.mc.player.getXRot());
            e.check(yawAfter > yawBefore + 2.0F && pitchAfter < pitchBefore - 1.0F,
                    "keyboard yaw-right and gimbal-up rotate heading and pitch smoothly");

            // Rotor RPM, AGL telemetry, and RTH toggle + pilot cancel
            float rpm = e.server(() -> ((dev.nano.ndidisplays.entity.DroneEntity) level(e).getEntity(droneId)).rotorRpm());
            double agl = e.server(() -> ((dev.nano.ndidisplays.entity.DroneEntity) level(e).getEntity(droneId)).altitudeAgl());
            e.check(rpm > 0.5F && agl >= 0.0, "flying drone reports spooled rotor RPM and non-negative AGL");

            e.client(() -> dev.nano.ndidisplays.net.NetworkHandler.CHANNEL.sendToServer(
                    new dev.nano.ndidisplays.net.DroneActionPacket(
                            droneId, dev.nano.ndidisplays.net.DroneActionPacket.Action.TOGGLE_RTH, 0)));
            e.ticks(5);
            boolean rthOn = e.server(() -> ((dev.nano.ndidisplays.entity.DroneEntity) level(e).getEntity(droneId)).isRthActive());
            e.client(() -> e.mc.options.keyUp.setDown(true));
            e.ticks(4);
            e.client(() -> e.mc.options.keyUp.setDown(false));
            boolean rthOff = e.server(() -> !((dev.nano.ndidisplays.entity.DroneEntity) level(e).getEntity(droneId)).isRthActive());
            e.check(rthOn && rthOff, "in-world RTH engages via packet and cancels immediately on pilot stick override");

            double pilotDrift = e.server(() -> player(e).position().distanceTo(pilotStartPos));
            e.check(pilotDrift < 0.1,
                    "pilot remains standing on the ground while flying drone remotely (drift=" + pilotDrift + ")");
        } finally {
            e.client(() -> {
                e.mc.options.keyUp.setDown(false);
                e.mc.options.keyRight.setDown(false);
                e.mc.options.keyJump.setDown(false);
                dev.nano.ndidisplays.client.DronePilotMode.Keys.HOVER_BRAKE.setDown(false);
                dev.nano.ndidisplays.client.DronePilotMode.Keys.YAW_RIGHT.setDown(false);
                dev.nano.ndidisplays.client.DronePilotMode.Keys.GIMBAL_UP.setDown(false);
                dev.nano.ndidisplays.client.DronePilotMode.setFlightMode(
                        dev.nano.ndidisplays.client.DroneFlightControl.FlightMode.NORMAL);
            });
            e.server(() -> {
                var entity = level(e).getEntity(droneId);
                if (entity instanceof dev.nano.ndidisplays.entity.DroneEntity drone) {
                    drone.exitPilot(player(e));
                    drone.discard();
                }
            });
            e.ticks(4);
            home(e);
        }
    }
}
