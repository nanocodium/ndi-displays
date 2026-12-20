package dev.nano.ndidisplays.compat.rackworks;

import com.rackworks.api.AddonGear;
import com.rackworks.block.OccupiedSpaceBlock;
import com.rackworks.gear.Connector;
import com.rackworks.gear.Footprint;
import com.rackworks.gear.GearConnectors;
import com.rackworks.gear.GearSpec;
import com.rackworks.power.Placement;
import com.rackworks.power.Port;
import com.rackworks.power.PortLinks;
import com.rackworks.power.PortType;
import com.rackworks.power.PowerSpec;
import com.rackworks.power.PowerSpecs;
import com.rackworks.rack.RackCaseBlockEntity;
import com.rackworks.signal.SignalConn;
import com.rackworks.signal.SignalNode;
import com.rackworks.signal.SignalPort;
import com.rackworks.signal.SignalSpec;
import com.rackworks.signal.SignalSpecs;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.NdiRouterBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * The NDI router as a 1U rack unit for RackWorks' rack cases. RackWorks mounts, draws, powers and cables it like
 * its own units; this runs the router in it. What it is set to is in the unit's item, so it goes along when the
 * unit is taken out, and reaches the players with the rack.
 *
 * <p>All sizes are RackWorks' own for a 1U (blocks, front to the north): the panel is 19 inches by 1U less the gap
 * RackWorks leaves between units, and {@code MOUNT_Z} is the back of its ears, which goes against the rails. The
 * model (tools/models/desk.py) is built to the same numbers.
 */
final class RackRouters {

    static final String ID = "ndi_router_1u";
    private static final String TAG = "NdiRouter";
    /** Whether mains reaches it, which RackWorks only knows on the server. */
    private static final String ON = "NdiRouterOn";

    private static final double LEFT = 0.0174;
    private static final double RIGHT = 0.9826;
    static final double HEIGHT = 0.0873;
    private static final double MOUNT_Z = 3.31 / 16;
    private static final double EAR = 0.008;
    private static final double REAR = 13.0 / 16;
    private static final double MIDDLE = HEIGHT / 2;
    private static final int INPUTS = 2;

    private static RegistryObject<Block> block;
    /** Every rack case there is, on both sides; which are still standing is asked when they are used. */
    private static final Set<RackCaseBlockEntity> RACKS = Collections.newSetFromMap(new WeakHashMap<>());

    private RackRouters() {
    }

    // ------------------------------------------------------------------ what RackWorks is told

    static void register(DeferredRegister<Block> blocks, DeferredRegister<Item> items) {
        PowerSpecs.register(new PowerSpec(ID, PowerSpec.Role.LOAD, List.of(
                Port.inlet("gui.rackworks.port.inlet_powercon", PortType.SINGLE, 16).at("powercon0"),
                Port.outlet("gui.rackworks.port.out_thru", -1, PortType.SINGLE, 16, 0).at("powercon1")), 25, false, 0));
        SignalSpecs.register(new SignalSpec(ID, SignalSpec.Kind.OTHER, List.of(
                SignalPort.in("gui.ndidisplays.sdi_in", 1, SignalConn.BNC, 1, "bnc0"),
                SignalPort.in("gui.ndidisplays.sdi_in", 2, SignalConn.BNC, 2, "bnc1"),
                SignalPort.out("gui.ndidisplays.sdi_out", 1, SignalConn.BNC, 1, "bnc2")), List.of(), 0, 0));
        GearConnectors.register(ID, List.of(
                socket("powercon0", "powercon", 0.818, 0.052, 0.062, 0.008, "blue"),
                socket("powercon1", "powercon", 0.872, 0.052, 0.062, 0.008, "grey"),
                socket("bnc0", "bnc", 0.114, 0.028, 0.028, 0.022, ""),
                socket("bnc1", "bnc", 0.162, 0.028, 0.028, 0.022, ""),
                socket("bnc2", "bnc", 0.234, 0.028, 0.028, 0.022, "")));
        block = AddonGear.register(blocks, items, new GearSpec(ID, GearSpec.Kind.RACK_UNIT, GearSpec.Material.METAL,
                new Footprint(0, 0, 0, 0, 0), new AABB(LEFT, 0, MOUNT_Z - EAR, RIGHT, HEIGHT, REAR), 1, MOUNT_Z,
                6, 0, null, null, null));

        MinecraftForge.EVENT_BUS.addGenericListener(BlockEntity.class, RackRouters::onBlockEntity);
        MinecraftForge.EVENT_BUS.addListener(RackRouters::onLevelTick);
        MinecraftForge.EVENT_BUS.addListener(RackRouters::onClick);
    }

    private static Connector socket(String id, String kind, double x, double w, double h, double depth, String colour) {
        return new Connector(id, kind, x, MIDDLE, REAR - depth, 0, 0, 1, 1, 0, 0, 0, 1, 0, w, h, depth, 0, colour, false, false, 0, "", "");
    }

    static Item item() {
        return block.get().asItem();
    }

    // ------------------------------------------------------------------ the units in the racks

    private static void onBlockEntity(AttachCapabilitiesEvent<BlockEntity> event) {
        if (event.getObject() instanceof RackCaseBlockEntity rack) {
            synchronized (RACKS) {
                RACKS.add(rack);
            }
        }
    }

    static List<RackCaseBlockEntity> racks(Level level) {
        synchronized (RACKS) {
            if (RACKS.isEmpty()) {
                return List.of();
            }
            List<RackCaseBlockEntity> here = new ArrayList<>();
            for (RackCaseBlockEntity rack : RACKS) {
                if (rack.getLevel() == level && !rack.isRemoved()) {
                    here.add(rack);
                }
            }
            return here;
        }
    }

    static boolean isRouter(RackCaseBlockEntity rack, int slot) {
        return slot >= 0 && slot < rack.slots() && rack.unitAt(slot).is(item());
    }

    /** The router in a slot, as a block entity that is not in the world: the same settings and the same screen. */
    static NdiRouterBlockEntity router(RackCaseBlockEntity rack, int slot) {
        NdiRouterBlockEntity router = new NdiRouterBlockEntity(rack.getBlockPos(), NdiDisplays.NDI_ROUTER.get().defaultBlockState());
        router.inRack(slot);
        CompoundTag tag = rack.unitAt(slot).getTagElement(TAG);
        if (tag != null) {
            router.load(tag);
        }
        return router;
    }

    @Nullable
    static CompoundTag settings(ItemStack unit) {
        return unit.getTagElement(TAG);
    }

    static boolean isOn(ItemStack unit) {
        return unit.getTag() != null && unit.getTag().getBoolean(ON);
    }

    private static void keep(RackCaseBlockEntity rack, int slot, NdiRouterBlockEntity router) {
        rack.unitAt(slot).getOrCreateTag().put(TAG, router.saveWithoutMetadata());
        changed(rack);
    }

    private static void changed(RackCaseBlockEntity rack) {
        rack.setChanged();
        rack.getLevel().sendBlockUpdated(rack.getBlockPos(), rack.getBlockState(), rack.getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** A player changed the settings on its screen or pressed a key. Server. */
    static void configure(Level level, BlockPos pos, int slot, Consumer<NdiRouterBlockEntity> change) {
        if (!(level.getBlockEntity(pos) instanceof RackCaseBlockEntity rack) || !isRouter(rack, slot) || !rack.sideOpen(false)) {
            return;
        }
        NdiRouterBlockEntity router = router(rack, slot);
        change.accept(router);
        keep(rack, slot, router);
        // whatever its output is plugged into goes by its name
        SignalNode node = rack.signalNode(slot + 1);
        PortLinks.End end = node == null ? null : node.signalLinks().get(INPUTS);
        if (end != null && level.getBlockEntity(BlockPos.of(end.other().pos())) instanceof VideoBlockEntity video
                && video.sockets() instanceof RackworksSockets sockets) {
            sockets.signalLinksChanged();
        }
    }

    private static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.side != LogicalSide.SERVER || event.phase != TickEvent.Phase.END || event.level.getGameTime() % 4 != 0) {
            return;
        }
        for (RackCaseBlockEntity rack : racks(event.level)) {
            for (int slot = 0; slot < rack.slots(); slot++) {
                if (isRouter(rack, slot)) {
                    run(rack, slot);
                }
            }
        }
    }

    private static void run(RackCaseBlockEntity rack, int slot) {
        SignalNode node = rack.signalNode(slot + 1);
        if (node == null) {
            return;
        }
        if (node.powered() != isOn(rack.unitAt(slot))) {
            rack.unitAt(slot).getOrCreateTag().putBoolean(ON, node.powered());
            changed(rack);
        }
        NdiRouterBlockEntity router = null;
        for (int i = 0; i < INPUTS; i++) {
            PortLinks.End end = node.signalLinks().get(i);
            String name = end == null ? "" : from(rack.getLevel(), end);
            CompoundTag tag = settings(rack.unitAt(slot));
            if (name == null || name.equals(router != null ? router.cabled(i) : tag == null ? "" : tag.getString("Cabled" + i))) {
                continue;
            }
            if (router == null) {
                router = router(rack, slot);
            }
            if (!name.equals(router.getEffectiveOutputName())) {
                ((VideoBlockEntity) router).setCabled(i, name);
            }
        }
        if (router != null && !router.saveWithoutMetadata().equals(settings(rack.unitAt(slot)))) {
            keep(rack, slot, router);
        }
    }

    /** The NDI name of what is on the other end of a cable, "" for gear that sends none, null when that is not loaded. */
    @Nullable
    static String from(Level level, PortLinks.End end) {
        BlockPos pos = BlockPos.of(end.other().pos());
        BlockEntity be = level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
        if (be instanceof VideoBlockEntity video) {
            return video.videoOut();
        }
        if (be instanceof RackCaseBlockEntity rack && isRouter(rack, end.other().sub() - 1)) {
            return router(rack, end.other().sub() - 1).getEffectiveOutputName();
        }
        return be == null ? null : "";
    }

    // ------------------------------------------------------------------ the front panel

    /** A look at a rack's front: the rack, the slot and where the line of sight runs in the unit's own frame. */
    record Aim(RackCaseBlockEntity rack, int slot, Vec3 eye, Vec3 way) {
    }

    @Nullable
    private static Aim aim(Player player, BlockPos pos) {
        Level level = player.level();
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof OccupiedSpaceBlock) {
            pos = OccupiedSpaceBlock.mainPos(state, pos);
        }
        if (!(level.getBlockEntity(pos) instanceof RackCaseBlockEntity rack) || !rack.sideOpen(false)) {
            return null;
        }
        Vec3 from = player.getEyePosition();
        Vec3 to = from.add(player.getLookAngle());
        for (int slot = 0; slot < rack.slots(); slot++) {
            SignalNode node = isRouter(rack, slot) ? rack.signalNode(slot + 1) : null;
            Placement at = node == null ? null : node.placement();
            if (at == null) {
                continue;
            }
            double[] a = at.toModel(from.x, from.y, from.z);
            double[] b = at.toModel(to.x, to.y, to.z);
            Vec3 eye = new Vec3(a[0], a[1], a[2]);
            Vec3 way = new Vec3(b[0] - a[0], b[1] - a[1], b[2] - a[2]);
            double front = MOUNT_Z - EAR;
            if (eye.z >= front || way.z < 1.0E-4) {
                continue;
            }
            Vec3 hit = eye.add(way.scale((front - eye.z) / way.z));
            if (hit.x >= LEFT && hit.x <= RIGHT && hit.y >= 0 && hit.y <= HEIGHT) {
                return new Aim(rack, slot, eye, way);
            }
        }
        return null;
    }

    /** An empty hand on its front: its own keys and screen instead of the rack's. */
    private static void onClick(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty() || player.isShiftKeyDown()
                || event.getFace() == null || event.getFace().getAxis() == Direction.Axis.Y) {
            return;
        }
        Aim aim = aim(player, event.getPos());
        if (aim == null || event.getFace() != aim.rack().getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING)) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(player.level().isClientSide));
        if (player.level().isClientSide) {
            RackRoutersClient.use(aim);
        }
    }
}
