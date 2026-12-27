package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.ClientConfig;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.ProjectorBlockEntity;
import dev.nano.ndidisplays.client.ShoulderOperatorMode;
import dev.nano.ndidisplays.client.computer.ComputerOS;
import dev.nano.ndidisplays.client.computer.Computers;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/** Does everything open, look right, and do something when it is pressed? */
final class Interface {

    /** Blocks that rightly open nothing when used bare-handed. */
    private static final List<String> NO_MENU = List.of("worklight", "camera_track", "led_bumper", "led_bumper_strap", "winch_park_monitor",
            "ndi_router_1u"); // has one in a rack, see Rack

    private static final BlockPos SPOT = Scenarios.STAGE.above().north(5);

    private Interface() {
    }

    static void register(List<Engine.Scenario> all) {
        all.add(new Engine.Scenario("ui.menus", Interface::menus));
        all.add(new Engine.Scenario("ui.buttons", Interface::buttons));
        all.add(new Engine.Scenario("ui.keys-on-the-gear", Interface::keys));
        all.add(new Engine.Scenario("ui.computer", Interface::computer));
        all.add(new Engine.Scenario("ui.handheld", Interface::handheld));
        all.add(new Engine.Scenario("ui.beam", Interface::beam));
        all.add(new Engine.Scenario("ui.projector-aim", Interface::aim));
        all.add(new Engine.Scenario("ui.modes", Interface::modes));
        all.add(new Engine.Scenario("ui.led-pixels", Interface::ledPixels));
        all.add(new Engine.Scenario("ui.glow", Interface::glow));
        all.add(new Engine.Scenario("ui.cabinets", Interface::cabinets));
    }

    private static Block block(String id) {
        return ForgeRegistries.BLOCKS.getValue(new ResourceLocation(NdiDisplays.MODID, id));
    }

    private static void photo(Engine e, String name) {
        e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget())).save(name);
    }

    private static void scale(Engine e, int scale) {
        e.client(() -> {
            e.mc.options.guiScale().set(scale);
            e.mc.resizeDisplay();
        });
    }

    /** Places it the way a player standing south of it would, facing them. */
    private static void place(Engine e, Block block, BlockPos pos) {
        e.server(() -> {
            ServerPlayer player = Scenarios.player(e);
            Scenarios.level(e).setBlock(pos.below(), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
            player.teleportTo(Scenarios.level(e), pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.5, 180, 30);
            ItemStack stack = new ItemStack(block);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            player.gameMode.useItemOn(player, Scenarios.level(e), stack, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false));
            player.getInventory().clearContent();
        });
        e.ticks(6);
    }

    private static void use(Engine e, BlockPos pos) {
        e.client(() -> {
            // not looking at it, so a key on it cannot take the press
            e.mc.player.setXRot(-90);
            e.mc.gameMode.useItemOn(e.mc.player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false));
        });
        e.ticks(4);
    }

    private static void menus(Engine e) {
        int before = e.client(() -> e.mc.options.guiScale().get());
        try {
            scale(e, 2);
            for (Block block : Scenarios.blocks(NdiDisplays.MODID)) {
                Scenarios.home(e);
                place(e, block, SPOT);
                use(e, SPOT);
                String id = ForgeRegistries.BLOCKS.getKey(block).getPath();
                if (e.client(() -> Scenarios.ours(e.mc.screen))) {
                    e.ticks(10);
                    photo(e, "menu-" + id);
                    overlaps(e, id);
                } else {
                    Testkit.LOG.info("[testkit] no menu: {}", id);
                    e.check(NO_MENU.contains(id) || block.asItem() == net.minecraft.world.item.Items.AIR, id + " opens no menu");
                }
            }
            for (Item item : Scenarios.items()) {
                if (item instanceof net.minecraft.world.item.BlockItem) {
                    continue;
                }
                Scenarios.home(e);
                e.server(() -> Scenarios.player(e).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item)));
                e.ticks(3);
                e.client(() -> e.mc.gameMode.useItem(e.mc.player, InteractionHand.MAIN_HAND));
                e.ticks(8);
                String id = ForgeRegistries.ITEMS.getKey(item).getPath();
                if (e.client(() -> Scenarios.ours(e.mc.screen))) {
                    photo(e, "menu-item-" + id);
                    overlaps(e, id);
                } else {
                    Testkit.LOG.info("[testkit] no menu: item {}", id);
                }
            }
            Scenarios.home(e);
            sub(e, "options", () -> new dev.nano.ndidisplays.client.gui.NdiOptionsScreen(null));
            sub(e, "performance", () -> new dev.nano.ndidisplays.client.gui.PerformanceScreen(null));
            sub(e, "drone-pad", () -> new dev.nano.ndidisplays.client.gui.DronePadOptionsScreen(null));
            sub(e, "drone-sticks", () -> new dev.nano.ndidisplays.client.gui.DroneStickCalibrateScreen(null));
            sub(e, "card", () -> new dev.nano.ndidisplays.client.gui.NdiCardScreen(InteractionHand.MAIN_HAND, ""));
            sub(e, "shoulder", () -> new dev.nano.ndidisplays.client.gui.ShoulderRigScreen(
                    new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation(NdiDisplays.MODID, "shoulder_camera")))));
            place(e, block("led_panel"), SPOT);
            sub(e, "dmx-slots", () -> new dev.nano.ndidisplays.client.gui.ScreenDmxSlotsScreen(e.mc.level.getBlockEntity(SPOT), null));
            sub(e, "video-processor", () -> new dev.nano.ndidisplays.client.gui.VideoProcessorScreen(null, SPOT, "",
                    new dev.nano.ndidisplays.block.CropWindow()));
            // what "Auto" makes of an ordinary window: the menus have to find the room themselves
            scale(e, 3);
            for (String id : List.of("kinetic_winch", "projector", "curved_screen", "arch_screen", "chain_hoist", "vision_switcher", "led_panel", "computer")) {
                Scenarios.home(e);
                place(e, block(id), SPOT);
                use(e, SPOT);
                e.ticks(4);
                photo(e, "small-" + id);
                overlaps(e, id + " in a small window");
            }
        } finally {
            scale(e, before);
            Scenarios.home(e);
        }
    }

    private static void sub(Engine e, String name, java.util.function.Supplier<Screen> menu) {
        e.client(() -> e.mc.setScreen(menu.get()));
        e.ticks(4);
        photo(e, "menu-" + name);
        overlaps(e, name);
        e.client(() -> e.mc.setScreen(null));
    }

    private static List<AbstractWidget> widgets(Screen screen) {
        List<AbstractWidget> all = new ArrayList<>();
        for (var child : screen.children()) {
            if (child instanceof AbstractWidget w && w.visible) {
                all.add(w);
            }
        }
        return all;
    }

    /** Two controls on the same spot, or one off the edge, cannot both be pressed. */
    private static void overlaps(Engine e, String id) {
        for (String hit : e.atFrameEnd(() -> TextProbe.collisions(e.mc.screen))) {
            e.problem(id + ": " + hit);
        }
        e.client(() -> {
            List<AbstractWidget> all = widgets(e.mc.screen);
            for (int i = 0; i < all.size(); i++) {
                AbstractWidget a = all.get(i);
                if (a.getX() < 0 || a.getY() < 0 || a.getX() + a.getWidth() > e.mc.screen.width
                        || a.getY() + a.getHeight() > e.mc.screen.height) {
                    e.problem(id + ": '" + a.getMessage().getString() + "' sticks out of the window");
                }
                for (int j = i + 1; j < all.size(); j++) {
                    AbstractWidget b = all.get(j);
                    if (a.getX() < b.getX() + b.getWidth() && b.getX() < a.getX() + a.getWidth()
                            && a.getY() < b.getY() + b.getHeight() && b.getY() < a.getY() + a.getHeight()) {
                        e.problem(id + ": '" + a.getMessage().getString() + "' overlaps '" + b.getMessage().getString() + "'");
                    }
                }
            }
        });
    }

    private static String labels(Engine e) {
        return e.client(() -> {
            StringBuilder all = new StringBuilder(String.valueOf(e.mc.screen == null ? null : e.mc.screen.getClass()));
            if (e.mc.screen != null) {
                for (AbstractWidget w : widgets(e.mc.screen)) {
                    all.append('|').append(w.getMessage().getString()).append(w.active).append(w.getX()).append(',').append(w.getY());
                }
            }
            return all.toString();
        });
    }

    private static String saved(Engine e, BlockPos pos) {
        return e.server(() -> {
            BlockEntity be = Scenarios.level(e).getBlockEntity(pos);
            return be == null ? "" : String.valueOf(be.saveWithoutMetadata());
        });
    }

    /** Low and the single switch take the real LED pixels off every kind of screen, High puts them back. */
    private static void ledPixels(Engine e) {
        try {
            for (String id : new String[]{"led_panel", "led_floor", "led_ceiling", "round_screen", "sphere_screen", "curved_screen", "kinetic_winch"}) {
                Scenarios.home(e);
                BlockPos at = Scenarios.STAGE.above(4);
                if (id.equals("led_ceiling")) { // hung by the floor's item, it has none
                    e.server(() -> Scenarios.level(e).setBlock(at, block(id).defaultBlockState(), 3));
                } else {
                    place(e, block(id), at);
                }
                boolean there = e.server(() -> {
                    var be = Scenarios.level(e).getBlockEntity(at);
                    if (be == null) {
                        return false;
                    }
                    if (!id.equals("led_floor")) {
                        Scenarios.level(e).removeBlock(at.below(), false);
                    }
                    var tag = be.saveWithoutMetadata();
                    tag.putInt("Pattern", 1);
                    tag.putInt("PxPerBlock", 32);
                    if (id.equals("kinetic_winch")) { // a tile lying flat, well below its winch
                        for (String drop : new String[]{"TargetDrop", "CurrentDrop", "TargetDropB", "CurrentDropB"}) {
                            tag.putFloat(drop, 1.5F);
                        }
                    }
                    be.load(tag);
                    be.setChanged();
                    Scenarios.level(e).sendBlockUpdated(at, be.getBlockState(), be.getBlockState(), 3);
                    return true;
                });
                if (!there) {
                    e.problem(id + " has nothing to show a picture with");
                    continue;
                }
                e.ticks(20);
                var mid = net.minecraft.world.phys.Vec3.atCenterOf(at);
                var eye = switch (id) {
                    case "led_floor" -> mid.add(0, 2.3, 0.05);
                    case "led_ceiling" -> mid.add(0, -1.2, 0.05);
                    case "sphere_screen" -> mid.add(0, 0, 3.5);
                    case "kinetic_winch" -> mid.add(0.3, -3.2, 0.35);
                    case "curved_screen" -> mid.add(0, 1, 0);
                    default -> mid.add(0, 0, 1.0);
                };
                var target = id.equals("kinetic_winch") ? mid.add(0.3, 0, 0.3) : id.equals("curved_screen") ? mid.add(0, 1, 5) : mid;
                Cables.look(e, eye, target);
                double[] rough = new double[3];
                for (int i = 0; i < 3; i++) {
                    int step = i;
                    e.client(() -> {
                        ClientConfig.usePerformance(step == 1 ? ClientConfig.Performance.LOW : ClientConfig.Performance.HIGH);
                        if (step == 2) {
                            ClientConfig.customise(() -> ClientConfig.put(ClientConfig.LED_PIXELS, false));
                        }
                    });
                    e.ticks(10);
                    Pixels shot = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
                    shot.save("pixels-" + id + new String[]{"-high", "-low", "-switched-off"}[i]);
                    rough[i] = shot.roughness();
                }
                Testkit.LOG.info("[testkit] led pixels {}: high {}, low {}, switched off {}", id, rough[0], rough[1], rough[2]);
                e.check(rough[0] > 2 && rough[0] > rough[1] * 3 && rough[0] > rough[2] * 3,
                        id + " does not follow the LED pixels setting: " + java.util.Arrays.toString(rough));
            }
        } finally {
            e.client(() -> {
                ClientConfig.usePerformance(ClientConfig.Performance.HIGH);
                ClientConfig.customise(() -> { });
            });
            Scenarios.home(e);
        }
    }

    /** The performance modes: what each button press sets, and what a projector looks like in them. */
    private static void modes(Engine e) {
        Scenarios.home(e);
        try {
            e.server(() -> {
                var level = Scenarios.level(e);
                for (int x = -8; x <= 8; x++) {
                    for (int y = 0; y <= 8; y++) {
                        level.setBlock(Scenarios.STAGE.offset(x, y, 3), Blocks.WHITE_CONCRETE.defaultBlockState(), 2);
                    }
                }
                level.setBlock(Scenarios.STAGE.offset(0, 2, 0), Blocks.OAK_FENCE.defaultBlockState(), 3);
                BlockPos at = Scenarios.STAGE.offset(0, 2, -5);
                level.setBlock(at, NdiDisplays.PROJECTOR.get().defaultBlockState()
                        .setValue(dev.nano.ndidisplays.block.ProjectorBlock.FACING, net.minecraft.core.Direction.SOUTH), 3);
                var be = (dev.nano.ndidisplays.block.ProjectorBlockEntity) level.getBlockEntity(at);
                be.applyConfig("", 1, 0, 0, 30, 16F / 9F, 1, 24, 0, 0, 0, 0, 1, 0, true, false);
                level.sendBlockUpdated(at, be.getBlockState(), be.getBlockState(), 3);
                level.setDayTime(18000);
            });
            e.check(ClientConfig.performance() == ClientConfig.Performance.HIGH, "a new config is " + ClientConfig.performance());
            for (var mode : new ClientConfig.Performance[]{ClientConfig.Performance.ULTRA, ClientConfig.Performance.LOW,
                    ClientConfig.Performance.MEDIUM, ClientConfig.Performance.HIGH}) {
                e.client(() -> e.mc.setScreen(new dev.nano.ndidisplays.client.gui.PerformanceScreen(null)));
                e.ticks(2);
                e.client(() -> ((net.minecraft.client.gui.components.Button) widgets(e.mc.screen).get(0)).onPress());
                e.ticks(2);
                e.check(ClientConfig.performance() == mode && ClientConfig.PERFORMANCE.get() == mode, "the button gives " + ClientConfig.performance() + ", not " + mode);
                photo(e, "mode-menu-" + mode);
                e.client(() -> e.mc.setScreen(null));
                Cables.look(e, net.minecraft.world.phys.Vec3.atCenterOf(Scenarios.STAGE).add(5, 3, -6),
                        net.minecraft.world.phys.Vec3.atCenterOf(Scenarios.STAGE).add(0, 2, 1));
                e.ticks(30);
                photo(e, "mode-" + mode);
            }
            // one single setting changed, the rest as the mode had them
            e.client(() -> {
                ClientConfig.usePerformance(ClientConfig.Performance.LOW);
                ClientConfig.customise(() -> ClientConfig.put(ClientConfig.PROJECTOR_BEAM, true));
                e.check(ClientConfig.performance() == ClientConfig.Performance.CUSTOM && ClientConfig.projectorBeam()
                        && !ClientConfig.ledPixels() && ClientConfig.modelQuality() == ClientConfig.ModelQuality.LOW
                        && ClientConfig.shadowDetail() == ClientConfig.Detail.LOW, "changing one setting changed others");
                ClientConfig.customise(() -> ClientConfig.put(ClientConfig.PROJECTOR_BEAM, false));
                e.check(ClientConfig.performance() == ClientConfig.Performance.LOW, "back to the mode's settings is not the mode");
                ClientConfig.customise(() -> ClientConfig.put(ClientConfig.LED_PIXELS, true));
            });
            e.ticks(80); // the file has been read back by then
            e.check(e.client(() -> ClientConfig.LED_PIXELS.get() && !ClientConfig.PROJECTOR_BEAM.get()
                    && ClientConfig.MODEL_QUALITY.get() == ClientConfig.ModelQuality.LOW
                    && ClientConfig.SHADOW_DETAIL.get() == ClientConfig.Detail.LOW
                    && ClientConfig.PERFORMANCE.get() == ClientConfig.Performance.CUSTOM), "settings made in quick succession are not all kept");
        } finally {
            e.client(() -> {
                ClientConfig.usePerformance(ClientConfig.Performance.HIGH);
                ClientConfig.customise(() -> { });
                e.mc.setScreen(null);
            });
            e.server(() -> Scenarios.level(e).setDayTime(6000));
            Scenarios.home(e);
        }
    }

    /** Presses each control of each menu once on a fresh block; something has to come of it. */
    private static void buttons(Engine e) {
        // -Dndidisplays.testkit.half=0 or 1 for two clients that share the work
        int half = Integer.getInteger("ndidisplays.testkit.half", -1);
        int at = 0;
        for (Block block : Scenarios.blocks(NdiDisplays.MODID)) {
            if (half >= 0 && at++ % 2 != half) {
                continue;
            }
            if (block.asItem() == net.minecraft.world.item.Items.AIR) {
                continue;
            }
            String id = ForgeRegistries.BLOCKS.getKey(block).getPath();
            int count = 1;
            for (int i = 0; i < count; i++) {
                Scenarios.home(e);
                place(e, block, SPOT);
                use(e, SPOT);
                if (!e.client(() -> Scenarios.ours(e.mc.screen))) {
                    break;
                }
                count = e.client(() -> widgets(e.mc.screen).size());
                int n = i;
                String before = labels(e) + saved(e, SPOT);
                String label = e.client(() -> {
                    List<AbstractWidget> all = widgets(e.mc.screen);
                    if (n >= all.size() || !all.get(n).active || all.get(n) instanceof net.minecraft.client.gui.components.EditBox) {
                        return null;
                    }
                    AbstractWidget w = all.get(n);
                    String text = w.getMessage().getString();
                    double x = w.getX() + w.getWidth() * 0.62;
                    double y = w.getY() + w.getHeight() / 2.0;
                    e.mc.screen.mouseClicked(x, y, 0);
                    if (e.mc.screen != null) { // some buttons close the menu
                        e.mc.screen.mouseReleased(x, y, 0);
                    }
                    return text;
                });
                if (label == null) {
                    continue;
                }
                e.ticks(4);
                if (before.equals(labels(e) + saved(e, SPOT))) {
                    Testkit.LOG.info("[testkit] nothing happens: {} '{}'", id, label);
                }
                e.client(() -> e.mc.setScreen(null));
                e.ticks(1);
                e.check(e.client(() -> e.mc.getCameraEntity() == e.mc.player), id + " '" + label + "' keeps the player's view after its menu is closed");
                e.client(() -> e.mc.setCameraEntity(e.mc.player));
            }
        }
        Scenarios.home(e);
    }

    /** The player's eye at that point, looking at that one. */
    private static void look(Engine e, double x, double y, double z, double tx, double ty, double tz) {
        e.server(() -> {
            ServerPlayer player = Scenarios.player(e);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            float yaw = (float) Math.toDegrees(Math.atan2(x - tx, tz - z));
            float pitch = (float) Math.toDegrees(Math.atan2(y - ty, Math.hypot(tx - x, tz - z)));
            player.teleportTo(Scenarios.level(e), x, y - player.getEyeHeight(), z, yaw, pitch);
        });
        e.ticks(4);
    }

    /** Presses the gear's own keys with the crosshair, as a player does. */
    private static void keys(Engine e) {
        for (String id : List.of("ndi_router", "vision_switcher", "active_cam_controller", "chain_hoist", "kinetic_winch", "camera_winch")) {
            Scenarios.home(e);
            place(e, block(id), SPOT);
            double cx = SPOT.getX() + 0.5;
            double cy = SPOT.getY();
            double cz = SPOT.getZ() + 0.5;
            look(e, cx, cy + 1.0, cz + 1.1, cx, cy + 0.15, cz);
            e.ticks(20);
            photo(e, "face-" + id);
            int menus = 0;
            int pressed = 0;
            for (int i = 0; i < 12; i++) {
                for (int j = 0; j < 14; j++) {
                    double tx = cx - 0.44 + i * 0.08;
                    // down the front of it
                    double tz = cz + 0.3;
                    double ty = cy + 0.95 - j * 0.07;
                    e.client(() -> {
                        e.mc.player.setYRot((float) Math.toDegrees(Math.atan2(cx - tx, tz - cz - 1.1)));
                        e.mc.player.setXRot((float) Math.toDegrees(Math.atan2(cy + 1.0 - ty, Math.hypot(tx - cx, tz - cz - 1.1))));
                    });
                    e.frames(2);
                    String before = saved(e, SPOT);
                    e.client(() -> {
                        if (e.mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(SPOT)) {
                            e.mc.gameMode.useItemOn(e.mc.player, InteractionHand.MAIN_HAND, hit);
                        }
                    });
                    e.ticks(2);
                    if (e.client(() -> e.mc.screen != null)) {
                        menus++;
                        e.client(() -> e.mc.setScreen(null));
                    } else if (!before.equals(saved(e, SPOT))) {
                        pressed++;
                    }
                }
            }
            Testkit.LOG.info("[testkit] {}: {} presses changed it, {} opened the menu", id, pressed, menus);
            e.ticks(10);
            look(e, cx, cy + 1.0, cz + 1.1, cx, cy + 0.15, cz);
            photo(e, "face-" + id + "-pressed");
        }
        Scenarios.home(e);
    }

    private static void computer(Engine e) {
        Scenarios.home(e);
        int before = e.client(() -> e.mc.options.guiScale().get());
        try {
            scale(e, 2);
            place(e, block("computer"), SPOT);
            e.server(() -> {
                Scenarios.level(e).setBlock(TWIN, Scenarios.level(e).getBlockState(SPOT), 3);
                for (BlockPos pos : List.of(SPOT, TWIN)) {
                    var pc = (dev.nano.ndidisplays.block.ComputerBlockEntity) Scenarios.level(e).getBlockEntity(pos);
                    pc.applyComputerConfig("Twin", pc.getResolution(), 30, false, false);
                    Scenarios.level(e).sendBlockUpdated(pos, pc.getBlockState(), pc.getBlockState(), 3);
                }
            });
            use(e, SPOT);
            e.ticks(20);
            photo(e, "os-desktop");
            os(e, os -> os.keyDown(32, 2));
            e.ticks(4);
            photo(e, "os-start");
            os(e, os -> os.keyDown(32, 2));
            for (String app : List.of("Browser", "Notes", "Files", "Paint", "Images", "Music", "Monitor", "Timer",
                    "Prompter", "Calc", "Terminal", "Settings")) {
                os(e, os -> {
                    os.keyDown(32, 2);
                    for (char c : app.toCharArray()) {
                        os.charTyped(c);
                    }
                    os.keyDown(257, 0);
                });
                e.ticks(3);
                os(e, os -> {
                    switch (app) {
                        case "Notes" -> "Good evening and welcome.\nTonight we have".chars().forEach(c -> {
                            if (c == '\n') {
                                os.keyDown(257, 0);
                            } else {
                                os.charTyped((char) c);
                            }
                        });
                        case "Calc" -> "12.5*4".chars().forEach(c -> os.charTyped((char) c));
                        case "Terminal" -> {
                            "help".chars().forEach(c -> os.charTyped((char) c));
                            os.keyDown(257, 0);
                        }
                        case "Timer" -> os.keyDown(32, 0);
                        default -> {
                        }
                    }
                    os.mouseMove(320, 175);
                });
                e.ticks(25);
                same(e, app, true);
                photo(e, "os-" + app.toLowerCase(java.util.Locale.ROOT));
                os(e, os -> {
                    if (app.equals("Timer")) {
                        os.keyDown(300, 0);
                    }
                });
                if (app.equals("Timer")) {
                    e.ticks(50);
                    photo(e, "os-timer-full");
                    os(e, os -> os.keyDown(300, 0));
                }
                os(e, os -> os.keyDown(87, 2));
            }
            restored(e);
            Fuzz fuzz = new Fuzz(e.seed);
            for (int i = 0; i < 3000 * e.rounds; i++) {
                int x = fuzz.random.nextInt(640);
                int y = fuzz.random.nextInt(360);
                int what = fuzz.random.nextInt(12);
                String typed = fuzz.aString();
                os(e, os -> {
                    switch (what) {
                        case 0 -> typed.chars().forEach(c -> os.charTyped((char) c));
                        case 1 -> os.keyDown(257 + fuzz.random.nextInt(12), fuzz.random.nextInt(3));
                        case 2 -> os.scroll(fuzz.random.nextInt(5) - 2);
                        case 3 -> os.keyDown(65 + fuzz.random.nextInt(26), 2);
                        case 4 -> {
                            os.mouseDown(x, y, 0);
                            os.mouseMove(x + 60, y - 40);
                            os.mouseUp(x + 60, y - 40, 0);
                        }
                        default -> {
                            os.mouseDown(x, y, what == 5 ? 1 : 0);
                            os.mouseUp(x, y, 0);
                        }
                    }
                });
                if (i % 20 == 0) {
                    e.frames(1);
                }
                if (i % 100 == 0) {
                    same(e, "press " + i, false);
                }
            }
            photo(e, "os-after-mashing");
        } finally {
            scale(e, before);
            Scenarios.home(e);
        }
    }

    private static final BlockPos TWIN = SPOT.east(2);

    /** The desktop as other players' games are told, without the moments in it, which differ by a few ms. */
    private static java.util.Map<String, String> told(ComputerOS os) {
        var parts = new java.util.TreeMap<>(os.parts(true));
        parts.replaceAll((key, text) -> text.replaceAll("\\b1\\d{12}\\b", "T"));
        return parts;
    }

    /** Another computer that is only given what this one sends has to be, and look, the same. */
    private static void same(Engine e, String when, boolean look) {
        e.client(() -> {
            for (BlockPos pos : List.of(SPOT, TWIN)) {
                Computers.note((dev.nano.ndidisplays.block.ComputerBlockEntity) e.mc.level.getBlockEntity(pos));
            }
        });
        e.frames(3);
        e.client(() -> {
            ComputerOS from = Computers.os(SPOT);
            ComputerOS to = Computers.os(TWIN);
            if (to == null) {
                throw new Engine.Failure("the second computer is not running");
            }
            from.parts(true).forEach((key, text) -> {
                try {
                    dev.nano.ndidisplays.client.computer.DesktopLink.apply(to, key,
                            dev.nano.ndidisplays.client.computer.DesktopLink.pack(text), 0);
                } catch (Exception x) {
                    throw new Engine.Failure(when + ": " + key + " cannot be read back: " + x);
                }
            });
            compare(e, when, told(from), told(to));
        });
        if (!look) {
            return;
        }
        double off = 1;
        for (int i = 0; i < 20 && off > 0.002; i++) { // a cursor may blink between the two
            e.ticks(2);
            off = e.client(() -> {
                int[] a = screen(SPOT);
                int[] b = screen(TWIN);
                int wrong = 0;
                for (int p = 0; p < a.length; p++) {
                    wrong += a[p] == b[p] ? 0 : 1;
                }
                return wrong / (double) a.length;
            });
        }
        Testkit.LOG.info("[testkit] {} on the second computer: {}% of the pixels differ", when, String.format("%.3f", off * 100));
        e.check(off <= 0.002, when + " looks different on the second computer: " + off * 100 + "% of the pixels");
    }

    private static void compare(Engine e, String when, java.util.Map<String, String> want, java.util.Map<String, String> got) {
        e.check(want.keySet().equals(got.keySet()), when + ": has " + got.keySet() + " instead of " + want.keySet());
        want.forEach((key, text) -> {
            String other = got.getOrDefault(key, "");
            if (!text.equals(other)) {
                int at = 0;
                while (at < Math.min(text.length(), other.length()) && text.charAt(at) == other.charAt(at)) {
                    at++;
                }
                int from = Math.max(0, at - 40);
                e.check(false, when + ": " + key + " differs: ..." + text.substring(from, Math.min(text.length(), at + 60))
                        + "... became ..." + other.substring(from, Math.min(other.length(), at + 60)));
            }
        });
    }

    private static int[] screen(BlockPos pos) {
        com.mojang.blaze3d.systems.RenderSystem.bindTexture(Computers.textureId(pos));
        int w = org.lwjgl.opengl.GL11.glGetTexLevelParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, 0, org.lwjgl.opengl.GL11.GL_TEXTURE_WIDTH);
        int h = org.lwjgl.opengl.GL11.glGetTexLevelParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, 0, org.lwjgl.opengl.GL11.GL_TEXTURE_HEIGHT);
        try (var image = new com.mojang.blaze3d.platform.NativeImage(w, h, false)) {
            image.downloadTexture(0, true);
            return image.getPixelsRGBA();
        }
    }

    /** What a player who comes later, or a restart, gets: only what the server kept. */
    private static void restored(Engine e) {
        os(e, os -> {
            os.keyDown(32, 2);
            "Notes".chars().forEach(c -> os.charTyped((char) c));
            os.keyDown(257, 0);
        });
        e.ticks(5);
        os(e, os -> "kept by the server".chars().forEach(c -> os.charTyped((char) c)));
        e.ticks(80);
        var before = e.client(() -> told(Computers.os(SPOT)));
        e.check(before.getOrDefault("NOTEPAD", "").contains("kept by the server"), "the note was not typed: " + before.keySet());
        int parts = e.server(() -> dev.nano.ndidisplays.computer.SharedDesktops.get(Scenarios.level(e)).parts(SPOT).size());
        e.check(parts == before.size(), "the server has " + parts + " parts of " + before.keySet());
        ComputerOS old = e.client(() -> Computers.os(SPOT));
        e.client(() -> Computers.close(SPOT));
        e.ticks(40);
        e.client(() -> {
            ComputerOS now = Computers.os(SPOT);
            e.check(now != null && now != old, "the computer did not start again");
            if (now != null) {
                compare(e, "started again", before, told(now));
            }
        });
    }

    private static void os(Engine e, java.util.function.Consumer<ComputerOS> job) {
        e.client(() -> {
            ComputerOS os = Computers.os(SPOT);
            if (os == null) {
                throw new Engine.Failure("the computer is not running");
            }
            Computers.touched(SPOT);
            job.accept(os);
        });
    }

    private static void handheld(Engine e) {
        Scenarios.home(e);
        e.server(() -> {
            for (int i = 0; i < 5; i++) {
                Scenarios.level(e).setBlock(Scenarios.STAGE.offset(i * 2 - 4, i % 2, 0), Blocks.RED_WOOL.defaultBlockState(), 3);
            }
            Scenarios.player(e).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(NdiDisplays.HANDHELD_CAMERA_ITEM.get()));
        });
        try {
            e.ticks(50);
            photo(e, "handheld-held");
            for (CameraType type : List.of(CameraType.THIRD_PERSON_FRONT, CameraType.THIRD_PERSON_BACK)) {
                e.client(() -> e.mc.options.setCameraType(type));
                e.ticks(5);
                photo(e, "handheld-" + type.name().toLowerCase(java.util.Locale.ROOT));
            }
            e.client(() -> e.mc.options.setCameraType(CameraType.FIRST_PERSON));
            e.client(() -> ShoulderOperatorMode.setActive(true));
            e.ticks(10);
            e.check(!e.client(dev.nano.ndidisplays.client.ActiveCamPilotMode::active), "still piloting the active cam whose desk is gone");
            e.check(e.client(ShoulderOperatorMode::throughHandheld), "V does not look through the handheld");
            Vec3 from = e.client(() -> e.mc.player.position());
            float yaw = e.client(() -> e.mc.player.getYRot());
            for (int i = 0; i < 20; i++) {
                e.client(() -> {
                    e.mc.options.keyUp.setDown(true);
                    e.mc.player.turn(20, -2);
                });
                e.ticks(1);
            }
            e.client(() -> e.mc.options.keyUp.setDown(false));
            e.check(e.client(() -> e.mc.player.position()).distanceTo(from) > 1.0, "cannot walk while looking through the handheld, from " + from + " to " + e.client(() -> e.mc.player.position() + " " + e.mc.player.input.up + " " + e.mc.options.keyUp.isDown() + " " + e.mc.screen));
            e.check(Math.abs(e.client(() -> e.mc.player.getYRot()) - yaw) > 10, "cannot aim while looking through the handheld");
            e.client(() -> e.mc.player.setYRot(0));
            e.ticks(5);
            photo(e, "handheld-through");
        } finally {
            e.client(() -> {
                ShoulderOperatorMode.setActive(false);
                e.mc.options.setCameraType(CameraType.FIRST_PERSON);
                e.mc.options.keyUp.setDown(false);
            });
            Scenarios.home(e);
        }
    }

    /** Heads aimed every which way, standing and hung; the aiming lines have to leave the glass. */
    private static void aim(Engine e) {
        Scenarios.home(e);
        BlockPos[] at = new BlockPos[5];
        float[][] aims = {{0, 0}, {40, 25}, {300, -40}, {30, -35}, {335, 85}};
        try {
            e.server(() -> {
                for (int i = 0; i < at.length; i++) {
                    boolean hung = i >= 2 && i < 4;
                    at[i] = Scenarios.STAGE.offset(4 - i * 2, hung ? 3 : 1, 0);
                    Scenarios.level(e).setBlock(hung ? at[i].above() : at[i].below(), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                    Scenarios.level(e).setBlock(at[i], NdiDisplays.PROJECTOR.get().defaultBlockState()
                            .setValue(dev.nano.ndidisplays.block.ProjectorBlock.FACING, net.minecraft.core.Direction.SOUTH)
                            .setValue(dev.nano.ndidisplays.block.ProjectorBlock.HANGING, hung), 3);
                    var be = (ProjectorBlockEntity) Scenarios.level(e).getBlockEntity(at[i]);
                    be.applyConfig("", 1, aims[i][0], aims[i][1], 20, 16F / 9F, 0.5F, 12, 0, 0, 0, 0, 1, 0, true, true);
                    Scenarios.level(e).sendBlockUpdated(at[i], be.getBlockState(), be.getBlockState(), 3);
                }
            });
            aimed(e, "aim", at);
            // the same with the classroom model, on poles of different lengths
            float[] poles = {0, 0, 0.35F, 1.6F, 0};
            e.server(() -> {
                for (int i = 0; i < at.length; i++) {
                    var level = Scenarios.level(e);
                    boolean hung = i >= 2 && i < 4;
                    level.setBlock(at[i], NdiDisplays.CLASSROOM_PROJECTOR.get().defaultBlockState()
                            .setValue(dev.nano.ndidisplays.block.ProjectorBlock.FACING, net.minecraft.core.Direction.SOUTH)
                            .setValue(dev.nano.ndidisplays.block.ProjectorBlock.HANGING, hung), 3);
                    var be = (ProjectorBlockEntity) level.getBlockEntity(at[i]);
                    be.applyConfig("", 1, aims[i][0], aims[i][1], 20, 16F / 9F, 0.5F, 12, 0, 0, 0, 0, 1, 0, true, true);
                    if (hung) {
                        be.setPole(poles[i]);
                    }
                    level.sendBlockUpdated(at[i], be.getBlockState(), be.getBlockState(), 3);
                }
            });
            aimed(e, "classroom", at);
            e.client(() -> dev.nano.ndidisplays.client.ClientHooks.openProjectorConfig(at[3]));
            e.ticks(10);
            photo(e, "classroom-menu");
            e.client(() -> e.mc.setScreen(null));
            e.check(e.client(() -> ((ProjectorBlockEntity) e.mc.level.getBlockEntity(at[3])).getPole()) == 1.6F,
                    "the pole's length does not reach the client");
        } finally {
            e.server(() -> {
                for (BlockPos pos : at) {
                    for (int y = -1; y <= 1; y++) {
                        Scenarios.level(e).setBlock(pos.above(y), Blocks.AIR.defaultBlockState(), 3);
                    }
                }
                Scenarios.player(e).getAbilities().flying = false;
                Scenarios.player(e).onUpdateAbilities();
            });
            Scenarios.home(e);
        }
    }

    private static void aimed(Engine e, String name, BlockPos[] at) {
        double[][] shots = {{0.5, 3.2, 5.5, 0.5, 2.2, 0}, {6.5, 3.6, 2.6, 2.5, 1.9, 0}, {-3.5, 3.6, 3, 0, 3, 0}, {0.5, 3.4, -4.5, 0.5, 2.4, 0}};
        for (int i = 0; i < shots.length; i++) {
            double[] s = shots[i];
            look(e, s[0], Scenarios.STAGE.getY() + s[1], Scenarios.STAGE.getZ() + s[2], s[3],
                    Scenarios.STAGE.getY() + s[4], Scenarios.STAGE.getZ() + s[5]);
            e.ticks(25);
            photo(e, name + "-" + i);
        }
    }

    /** The graphics card's own time for a frame, the middle one of many. */
    private static double frameMs(Engine e) {
        e.frames(10);
        List<Double> times = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            int query = e.atFrameStart(() -> {
                int q = org.lwjgl.opengl.GL15C.glGenQueries();
                org.lwjgl.opengl.GL15C.glBeginQuery(org.lwjgl.opengl.GL33C.GL_TIME_ELAPSED, q);
                return q;
            });
            times.add(e.atFrameEnd(() -> {
                org.lwjgl.opengl.GL15C.glEndQuery(org.lwjgl.opengl.GL33C.GL_TIME_ELAPSED);
                long ns = org.lwjgl.opengl.GL33C.glGetQueryObjectui64(query, org.lwjgl.opengl.GL15C.GL_QUERY_RESULT);
                org.lwjgl.opengl.GL15C.glDeleteQueries(query);
                return ns / 1.0E6;
            }));
        }
        times.sort(null);
        return times.get(times.size() / 2);
    }

    private static void beam(Engine e) {
        Scenarios.home(e);
        try {
            e.server(() -> Scenarios.level(e).setDayTime(18000));
            Scenarios.fill(e, Scenarios.STAGE.offset(-9, 0, 12), Scenarios.STAGE.offset(9, 8, 12), Blocks.WHITE_CONCRETE.defaultBlockState());
            Scenarios.fill(e, Scenarios.STAGE.offset(1, 0, 6), Scenarios.STAGE.offset(1, 3, 6), Blocks.STONE.defaultBlockState());
            BlockPos pos = Scenarios.STAGE.offset(0, 2, 0);
            e.server(() -> {
                Scenarios.level(e).setBlock(pos, NdiDisplays.PROJECTOR.get().defaultBlockState()
                        .setValue(dev.nano.ndidisplays.block.ProjectorBlock.FACING, net.minecraft.core.Direction.SOUTH), 3);
                if (Scenarios.level(e).getBlockEntity(pos) instanceof ProjectorBlockEntity projector) {
                    CompoundTag tag = projector.saveWithoutMetadata();
                    Testkit.LOG.info("[testkit] projector {}", tag);
                    for (String key : List.of("TestPattern", "Pattern")) {
                        if (tag.contains(key)) {
                            tag.putInt(key, 1);
                        }
                    }
                    for (String key : List.of("Yaw", "Pitch")) {
                        if (tag.contains(key)) {
                            tag.putFloat(key, 0);
                        }
                    }
                    for (String key : List.of("ShowFrustum", "Frustum")) {
                        if (tag.contains(key)) {
                            tag.putBoolean(key, false);
                        }
                    }
                    projector.load(tag);
                    projector.setChanged();
                    Scenarios.level(e).sendBlockUpdated(pos, projector.getBlockState(), projector.getBlockState(), 3);
                }
            });
            double[][] shots = {{-7, 4.5, 4, 2, 2, 8}, {0.5, 3.2, -3, 0.5, 2.4, 10}, {3, 2.5, 10.5, 0.5, 2.4, 0}, {0.5, 2.6, 11, 0.5, 2.5, 0},
                    // white light, as in photographs of projectors: close to the lens, and from the side
                    {-2.2, 3.4, 4.2, 0.6, 2.5, 1.2}, {-7, 3.5, 5, 0.5, 2.8, 5}};
            for (int i = 0; i < shots.length; i++) {
                double[] s = shots[i];
                if (i == 4) {
                    e.server(() -> {
                        if (Scenarios.level(e).getBlockEntity(pos) instanceof ProjectorBlockEntity projector) {
                            CompoundTag tag = projector.saveWithoutMetadata();
                            for (String key : List.of("TestPattern", "Pattern")) {
                                if (tag.contains(key)) {
                                    tag.putInt(key, 3);
                                }
                            }
                            projector.load(tag);
                            projector.setChanged();
                            Scenarios.level(e).sendBlockUpdated(pos, projector.getBlockState(), projector.getBlockState(), 3);
                        }
                    });
                }
                look(e, s[0], Scenarios.STAGE.getY() + s[1], Scenarios.STAGE.getZ() + s[2], s[3], Scenarios.STAGE.getY() + s[4], Scenarios.STAGE.getZ() + s[5]);
                e.ticks(30);
                photo(e, "beam-" + i);
                double on = frameMs(e);
                e.atFrameEnd(() -> {
                    dev.nano.ndidisplays.ClientConfig.put(ClientConfig.PROJECTOR_BEAM, false);
                    return null;
                });
                double off = frameMs(e);
                e.atFrameEnd(() -> {
                    dev.nano.ndidisplays.ClientConfig.put(ClientConfig.PROJECTOR_BEAM, true);
                    return null;
                });
                Testkit.LOG.info("[testkit] beam {}: {} ms a frame with it, {} without", i,
                        String.format("%.2f", on), String.format("%.2f", off));
            }
        } finally {
            e.server(() -> {
                Scenarios.level(e).setDayTime(6000);
                Scenarios.player(e).getAbilities().flying = false;
                Scenarios.player(e).onUpdateAbilities();
            });
            Scenarios.home(e);
        }
    }

    private static void shots(Engine e, String name, double[][] shots) {
        for (int i = 0; i < shots.length; i++) {
            double[] s = shots[i];
            look(e, s[0], Scenarios.STAGE.getY() + s[1], Scenarios.STAGE.getZ() + s[2],
                    s[3], Scenarios.STAGE.getY() + s[4], Scenarios.STAGE.getZ() + s[5]);
            e.ticks(30);
            photo(e, name + "-" + i);
        }
    }

    private static void daylight(Engine e, int time) {
        e.server(() -> {
            Scenarios.level(e).setDayTime(time);
            if (time == 6000) {
                Scenarios.player(e).getAbilities().flying = false;
                Scenarios.player(e).onUpdateAbilities();
            }
        });
    }

    /** Work lights in the dark: level, tilted, close to a wall, and from right inside the glow. */
    private static void glow(Engine e) {
        Scenarios.home(e);
        try {
            daylight(e, 18000);
            Scenarios.fill(e, Scenarios.STAGE.offset(-9, 5, 0), Scenarios.STAGE.offset(9, 5, 0), Blocks.STONE.defaultBlockState());
            Scenarios.fill(e, Scenarios.STAGE.offset(5, 0, 3), Scenarios.STAGE.offset(9, 4, 3), Blocks.STONE.defaultBlockState());
            e.server(() -> {
                for (int[] lamp : new int[][]{{-6, 0}, {0, 45}, {7, 0}}) {
                    BlockPos pos = Scenarios.STAGE.offset(lamp[0], 4, 0);
                    Scenarios.level(e).setBlock(pos, NdiDisplays.WORKLIGHT.get().defaultBlockState()
                            .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), 3);
                    var be = (dev.nano.ndidisplays.block.WorklightBlockEntity) Scenarios.level(e).getBlockEntity(pos);
                    be.setTilt(lamp[1]);
                    be.setLit(true);
                }
            });
            e.ticks(10);
            e.check(e.client(() -> dev.nano.ndidisplays.client.ClientSetup.glowShader != null), "the glow shader did not load");
            shots(e, "glow", new double[][]{{0, 2, 14, 0, 3.5, 0}, {-12, 3.5, 5, 0, 3.5, 1}, {-6, 4, 2.5, -6, 4.2, 0}, {7, 2, 9, 7, 3, 0}, {2, 1.5, 4, 0.5, 4, 0}});
        } finally {
            daylight(e, 6000);
            Scenarios.home(e);
        }
    }

    /** Every LED block from behind, then a wall big enough to notice what they cost. */
    private static void cabinets(Engine e) {
        Scenarios.home(e);
        try {
            e.server(() -> {
                var level = Scenarios.level(e);
                for (int y = 0; y < 3; y++) {
                    for (int x = -3; x <= 3; x++) {
                        level.setBlock(Scenarios.STAGE.offset(x, y, 0), NdiDisplays.LED_PANEL.get().defaultBlockState()
                                .setValue(dev.nano.ndidisplays.block.LedPanelBlock.FACING, Direction.NORTH), 3);
                    }
                    int i = 0;
                    for (BlockState state : block("led_corner").getStateDefinition().getPossibleStates()) {
                        String id = state.toString();
                        if (y == 0 && id.contains("diagonal=false")) {
                            level.setBlock(Scenarios.STAGE.offset(-9 + 3 * (i % 4), 0, 6 + 3 * (i / 4)), state, 2);
                            i++;
                        }
                    }
                    int d = 0;
                    for (Direction facing : Direction.Plane.HORIZONTAL) {
                        level.setBlock(Scenarios.STAGE.offset(5 + 2 * d++, y, 6), NdiDisplays.LED_PANEL.get().defaultBlockState()
                                .setValue(dev.nano.ndidisplays.block.LedPanelBlock.FACING, facing)
                                .setValue(dev.nano.ndidisplays.block.LedPanelBlock.DIAGONAL, true), 2);
                    }
                }
                level.setBlock(Scenarios.STAGE.offset(-8, 5, 0), block("kinetic_winch").defaultBlockState()
                        .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH), 2);
                level.setBlock(Scenarios.STAGE.offset(5, 2, 1), block("led_ceiling").defaultBlockState(), 2);
                level.setBlock(Scenarios.STAGE.offset(7, 2, 1), block("led_floor").defaultBlockState(), 2);
            });
            shots(e, "cabinets", new double[][]{{1.8, 1.8, 2.6, 0, 1.3, 1}, {0.5, 1.5, 5, 0.5, 1.5, 0}, {-5, 4, 14, -4, 0, 7},
                    {9, 2, 11, 8.5, 1, 6}, {6.5, 4.5, 3, 6, 2, 1}, {6.5, 0.2, 3.5, 7, 2, 1}, {-3, 2, -4, 0, 1, 0}, {-6, 5.5, 2.5, -7.5, 3.5, 0}});
            Scenarios.home(e);
            Scenarios.fill(e, Scenarios.STAGE.offset(-20, 0, 0), Scenarios.STAGE.offset(19, 19, 0), NdiDisplays.LED_PANEL.get().defaultBlockState()
                    .setValue(dev.nano.ndidisplays.block.LedPanelBlock.FACING, Direction.NORTH));
            shots(e, "cabinets-wall", new double[][]{{0, 9, 24, 0, 9, 0}});
            e.client(() -> e.mc.getWindow().setFramerateLimit(260));
            e.client(() -> e.mc.options.framerateLimit().set(260));
            e.ticks(80);
            Testkit.LOG.info("[testkit] 800 panels from behind: {} fps", e.client(() -> e.mc.getFps()));
            e.client(() -> e.mc.options.framerateLimit().set(120));
        } finally {
            daylight(e, 6000);
            Scenarios.home(e);
        }
    }
}
