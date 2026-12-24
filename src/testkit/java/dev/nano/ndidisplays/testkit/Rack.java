package dev.nano.ndidisplays.testkit;

import com.rackworks.gear.Connector;
import com.rackworks.rack.RackCaseBlockEntity;
import com.rackworks.signal.SignalNode;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.client.gui.RouterConfigScreen;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.compat.rackworks.Jack;
import dev.nano.ndidisplays.compat.rackworks.VideoBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/** The 1U router in a RackWorks rack: mounted, powered, cabled, worked from its front and taken out by hand. */
final class Rack {

    private static final BlockPos RACK = Scenarios.STAGE.offset(2, 0, 0);
    private static final BlockPos CAMERA = Scenarios.STAGE.offset(-1, 0, 0);
    private static final BlockPos MONITOR = Scenarios.STAGE.offset(-3, 0, 0);
    private static final BlockPos MAINS = Scenarios.STAGE.offset(5, 0, 1);
    private static final int SLOT = 2;

    private Rack() {
    }

    static void run(Engine e) {
        if (!ModList.get().isLoaded("rackworks")) {
            throw new Scenarios.Skip("RackWorks is not installed");
        }
        Item unit = ForgeRegistries.ITEMS.getValue(new ResourceLocation("ndidisplays", "ndi_router_1u"));
        Item blank = item("rack_blank1u");
        e.check(unit != null && unit != net.minecraft.world.item.Items.AIR, "there is no 1U router");
        Scenarios.home(e);
        try {
            place(e, RACK, block("roadcase_rack_open"), Direction.NORTH);
            place(e, CAMERA, NdiDisplays.BROADCAST_CAMERA.get(), Direction.NORTH);
            place(e, MONITOR, NdiDisplays.PRO_MONITOR.get(), Direction.NORTH);
            place(e, MAINS, block("power_mainssupply"), Direction.SOUTH);
            e.ticks(10);

            // RackWorks' own panels above and below, to see that the faces line up
            for (int slot = SLOT - 1; slot <= SLOT + 1; slot++) {
                hold(e, slot == SLOT ? unit : blank, 1);
                Cables.press(e, front(slot).add(0, 0, -0.1), -1.6, false);
                int s = slot;
                e.check(e.server(() -> !rack(e).unitAt(s).isEmpty()), "a click with the unit did not mount it in U" + (slot + 1));
            }
            e.check(e.server(() -> rack(e).unitAt(SLOT).is(unit)), "the router is not in its slot");
            if (e.server(() -> rack(e).signalNode(SLOT + 1)) == null) {
                throw new AssertionError("the router has no sockets in the rack");
            }
            e.check(!e.server(() -> rack(e).signalNode(SLOT + 1).powered()), "it runs without mains");

            hold(e, item("power_powerconcoil"), 64);
            Cables.press(e, new Vec3(MAINS.getX() + 1 - 0.228, MAINS.getY() + 0.424, MAINS.getZ() + 1 - 0.6968), 1.6, false);
            Cables.press(e, socket(e, "powercon0"), 1.6, false);
            e.ticks(20);
            e.check(e.server(() -> rack(e).signalNode(SLOT + 1).powered()), "mains does not reach it");

            hold(e, item("audio_bnccable"), 64);
            Cables.press(e, jack(e, CAMERA), 1.6, false);
            Cables.press(e, socket(e, "bnc0"), 1.6, false);
            String camera = e.server(() -> gear(e, CAMERA).videoOut());
            e.check(settings(e).getString("Cabled0").equals(camera) && settings(e).getString("Source").equals(camera),
                    "the camera's cable does nothing: " + settings(e));

            Cables.press(e, socket(e, "bnc2"), 1.6, false);
            Cables.press(e, jack(e, MONITOR), -1.6, false);
            String out = "MC Router " + RACK.getX() + "," + RACK.getY() + "," + RACK.getZ() + " U" + (SLOT + 1);
            e.check(e.server(() -> gear(e, MONITOR).cabled(0)).equals(out), "its output does not reach the monitor: "
                    + e.server(() -> gear(e, MONITOR).cabled(0)));
            if (NdiManager.isAvailable()) {
                e.until("the router on the network", 20, () -> NdiManager.getSourceNames().stream().anyMatch(n -> n.contains(out)));
            }
            e.ticks(40);
            hold(e, null, 0);
            Vec3 middle = front(SLOT);
            Cables.look(e, middle.add(0, 0.25, -0.85), middle.add(0, 0, 0.3));
            photo(e, "rack-front");
            Cables.look(e, middle.add(0.1, 0.02, -0.3), middle.add(0.1, 0, 0.3));
            photo(e, "rack-front-close");
            Cables.look(e, middle.add(0, 0.35, 2.4), middle.add(0, 0.1, 0.8));
            photo(e, "rack-rear");
            Cables.look(e, middle.add(-0.5, 1.2, -3.5), middle.add(-1, 0, 0));
            photo(e, "rack-all");

            // its display opens the screen, its first key takes the first source
            Cables.press(e, e.server(() -> point(e, 0.59, 0.0436, 0.19)), -1.6, false);
            e.check(e.client(() -> e.mc.screen instanceof RouterConfigScreen), "a click on its display opens "
                    + e.client(() -> e.mc.screen == null ? "nothing" : e.mc.screen.getClass().getSimpleName()));
            photo(e, "rack-screen");
            e.client(() -> e.mc.setScreen(null));
            Cables.press(e, e.server(() -> point(e, 7.2 / 16, 0.0436, 2.98 / 16)), -1.6, false);
            e.check(e.client(() -> e.mc.screen == null), "a key opens a screen");
            if (NdiManager.isAvailable()) {
                e.check(!settings(e).getString("Source").equals(camera), "its first key does nothing: " + settings(e));
            }
            // an empty slot still opens the rack
            Cables.press(e, front(6).add(0, 0, -0.1), -1.6, false);
            e.check(e.client(() -> e.mc.screen != null && !(e.mc.screen instanceof RouterConfigScreen)), "the rack's own screen does not open");
            e.client(() -> e.mc.player.closeContainer());
            e.ticks(4);

            String before = settings(e).toString();
            Cables.press(e, e.server(() -> point(e, 0.59, 0.0436, 0.19)), -1.6, false);
            e.check(e.client(() -> e.mc.screen instanceof RouterConfigScreen), "its menu does not open a second time");
            e.server(() -> Scenarios.level(e).destroyBlock(RACK, true));
            e.ticks(6);
            e.check(e.client(() -> e.mc.screen == null), "its menu stays open when the rack is gone");
            boolean kept = e.server(() -> Scenarios.level(e).getEntitiesOfClass(ItemEntity.class, new AABB(RACK).inflate(6),
                    i -> has(i.getItem(), before)).size() == 1);
            e.check(kept, "breaking the rack lost the router or what it was set to");
            e.check(e.server(() -> gear(e, MONITOR).cabled(0)).isEmpty(), "the monitor is still cabled to a rack that is gone");
        } finally {
            e.client(() -> e.mc.options.keyShift.setDown(false));
            Scenarios.home(e);
        }
    }

    /** The NDI Monitor app on RackWorks' laptop shows a camera. */
    static void app(Engine e) {
        if (!ModList.get().isLoaded("rackworks")) {
            throw new Scenarios.Skip("RackWorks is not installed");
        }
        Scenarios.home(e);
        try {
            place(e, CAMERA, NdiDisplays.BROADCAST_CAMERA.get(), Direction.SOUTH);
            e.server(() -> Scenarios.level(e).setBlock(CAMERA.offset(0, 0, 4), net.minecraft.world.level.block.Blocks.RED_WOOL.defaultBlockState(), 3));
            hold(e, item("computer_laptop"), 1);
            Cables.look(e, new Vec3(0.5, -58, 0.5), new Vec3(0.5, 0, 1));
            e.client(() -> net.minecraft.client.KeyMapping.click(e.mc.options.keyUse.getKey()));
            e.until("RackWorks OS", 15, () -> e.mc.screen != null && e.mc.screen.getClass().getSimpleName().equals("OsScreen"));
            e.ticks(20);
            e.client(() -> { // the power key in the middle of the dark screen
                e.mc.screen.mouseClicked(e.mc.screen.width * 0.5, e.mc.screen.height * 0.456, 0);
                e.mc.screen.mouseReleased(e.mc.screen.width * 0.5, e.mc.screen.height * 0.456, 0);
            });
            e.ticks(160);
            e.client(() -> {
                Object shell = hidden(e.mc.screen, e.mc.screen.getClass(), "shell");
                java.lang.reflect.Method launch = shell.getClass().getMethod("launch", String.class);
                launch.setAccessible(true);
                launch.invoke(shell, "ndidisplays.monitor");
                return null;
            });
            e.ticks(100);
            photo(e, "os-app-list");
            if (NdiManager.isAvailable()) {
                e.until("a source", 20, () -> NdiManager.getSourceNames().stream().anyMatch(n -> n.contains("MC Cam")));
                e.ticks(10);
                e.client(() -> {
                    Object shell = hidden(e.mc.screen, e.mc.screen.getClass(), "shell");
                    Object view = ((java.util.Map<?, ?>) hidden(shell, shell.getClass().getSuperclass(), "open")).get("ndidisplays.monitor");
                    com.rackworks.client.computing.ui.ListView list = (com.rackworks.client.computing.ui.ListView) hidden(view, view.getClass(), "list");
                    int at = 0;
                    List<String> names = NdiManager.getSourceNames();
                    while (!names.get(at).contains("MC Cam")) {
                        at++;
                    }
                    list.onPick.accept(at);
                    return null;
                });
                e.ticks(80);
                photo(e, "os-app-live");
            }
        } finally {
            e.client(() -> e.mc.setScreen(null));
            Scenarios.home(e);
        }
    }

    private static Object hidden(Object of, Class<?> type, String name) throws ReflectiveOperationException {
        java.lang.reflect.Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(of);
    }

    /** The settings travel in the unit's item, on its own or in the rack's. */
    private static boolean has(ItemStack stack, String settings) {
        return stack.hasTag() && stack.getTag().toString().contains(settings);
    }

    private static Item item(String id) {
        return ForgeRegistries.ITEMS.getValue(new ResourceLocation("rackworks", id));
    }

    private static Block block(String id) {
        return ForgeRegistries.BLOCKS.getValue(new ResourceLocation("rackworks", id));
    }

    private static void place(Engine e, BlockPos pos, Block block, Direction facing) {
        e.server(() -> {
            BlockState state = block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
            for (Property<?> p : state.getProperties()) {
                if (p instanceof BooleanProperty rear && p.getName().equals("rear")) {
                    state = state.setValue(rear, true);
                }
            }
            Scenarios.level(e).setBlock(pos, state, 3);
        });
    }

    private static void hold(Engine e, Item item, int count) {
        e.server(() -> {
            Scenarios.player(e).getInventory().clearContent();
            Scenarios.player(e).setItemInHand(InteractionHand.MAIN_HAND, item == null ? ItemStack.EMPTY : new ItemStack(item, count));
        });
        e.ticks(4);
    }

    /** The middle of a slot at the rails of a roadcase_rack, as RackWorks has them. */
    private static Vec3 front(int slot) {
        return new Vec3(RACK.getX() + 0.5, RACK.getY() + 0.05699 + (slot + 0.5) * 0.0889, RACK.getZ() + 0.32899);
    }

    private static RackCaseBlockEntity rack(Engine e) {
        return (RackCaseBlockEntity) Scenarios.level(e).getBlockEntity(RACK);
    }

    private static VideoBlockEntity gear(Engine e, BlockPos pos) {
        return (VideoBlockEntity) Scenarios.level(e).getBlockEntity(pos);
    }

    private static CompoundTag settings(Engine e) {
        CompoundTag tag = e.server(() -> rack(e).unitAt(SLOT).getTagElement("NdiRouter"));
        return tag == null ? new CompoundTag() : tag;
    }

    private static Vec3 point(Engine e, double x, double y, double z) {
        double[] p = rack(e).signalNode(SLOT + 1).placement().point(x, y, z);
        return new Vec3(p[0], p[1], p[2]);
    }

    private static Vec3 socket(Engine e, String id) {
        return e.server(() -> {
            SignalNode node = rack(e).signalNode(SLOT + 1);
            Connector c = node.connectors().stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
            return point(e, c.x(), c.y(), c.z());
        });
    }

    private static Vec3 jack(Engine e, BlockPos pos) {
        return e.server(() -> {
            Jack j = gear(e, pos).jacks().get(0);
            return new Vec3(pos.getX() + j.x(), pos.getY() + j.y(), pos.getZ() + j.z());
        });
    }

    private static void photo(Engine e, String name) {
        e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget())).save(name);
    }
}
