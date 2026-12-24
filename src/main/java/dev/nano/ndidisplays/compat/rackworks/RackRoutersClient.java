package dev.nano.ndidisplays.compat.rackworks;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rackworks.api.client.GearRenderHooks;
import com.rackworks.power.Placement;
import com.rackworks.rack.RackCaseBlockEntity;
import com.rackworks.signal.SignalNode;
import dev.nano.ndidisplays.block.NdiRouterBlockEntity;
import dev.nano.ndidisplays.client.face.ControlFaces;
import dev.nano.ndidisplays.client.face.Face;
import dev.nano.ndidisplays.client.face.RouterFace;
import dev.nano.ndidisplays.client.gui.RouterConfigScreen;
import dev.nano.ndidisplays.client.ndi.RouterManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** The rack routers a player can see: their NDI outputs, live fronts and screens. */
final class RackRoutersClient implements GearRenderHooks.Hook {

    private record Slot(BlockPos rack, int slot) {
    }

    private static final class Unit {
        private final NdiRouterBlockEntity router;
        private CompoundTag settings;
        private boolean on;
        private boolean seen;

        private Unit(NdiRouterBlockEntity router) {
            this.router = router;
        }
    }

    private static final Map<Slot, Unit> UNITS = new HashMap<>();

    private RackRoutersClient() {
    }

    static void register() {
        GearRenderHooks.register(new RackRoutersClient());
        MinecraftForge.EVENT_BUS.addListener(RackRoutersClient::onTick);
    }

    private static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        Level level = Minecraft.getInstance().level;
        UNITS.values().forEach(unit -> unit.seen = false);
        if (level != null) {
            for (RackCaseBlockEntity rack : RackRouters.racks(level)) {
                for (int slot = 0; slot < rack.slots(); slot++) {
                    if (RackRouters.isRouter(rack, slot)) {
                        follow(level, rack, slot);
                    }
                }
            }
        }
        UNITS.values().removeIf(unit -> {
            if (!unit.seen && unit.on) {
                RouterManager.unregister(unit.router);
            }
            if (!unit.seen) {
                unit.router.setRemoved(); // closes its menu
            }
            return !unit.seen;
        });
    }

    private static void follow(Level level, RackCaseBlockEntity rack, int slot) {
        Slot key = new Slot(rack.getBlockPos(), slot);
        Unit unit = UNITS.get(key);
        if (unit == null || unit.router.getLevel() != level) {
            if (unit != null && unit.on) {
                RouterManager.unregister(unit.router);
            }
            if (unit != null) {
                unit.router.setRemoved();
            }
            unit = new Unit(RackRouters.router(rack, slot));
            unit.router.setLevel(level);
            unit.settings = copy(RackRouters.settings(rack.unitAt(slot)));
            UNITS.put(key, unit);
        }
        unit.seen = true;
        CompoundTag now = RackRouters.settings(rack.unitAt(slot));
        if (!Objects.equals(now, unit.settings)) {
            unit.settings = copy(now);
            unit.router.load(now == null ? new CompoundTag() : now);
            RouterManager.markDirty(unit.router);
        }
        boolean on = RackRouters.isOn(rack.unitAt(slot));
        if (on != unit.on) {
            unit.on = on;
            if (on) {
                RouterManager.register(unit.router);
            } else {
                RouterManager.unregister(unit.router);
            }
        }
    }

    private static CompoundTag copy(CompoundTag tag) {
        return tag == null ? null : tag.copy();
    }

    /** An empty hand on a unit's front: the key under it, or its screen. */
    static void use(RackRouters.Aim aim) {
        Unit unit = UNITS.get(new Slot(aim.rack().getBlockPos(), aim.slot()));
        if (unit != null && !(unit.on && ControlFaces.pressRouter(unit.router, RouterFace.RACK,
                RouterFace.RACK.keys().met(aim.eye().toVector3f(), aim.way().toVector3f())))) {
            Minecraft.getInstance().setScreen(new RouterConfigScreen(unit.router));
        }
    }

    // ------------------------------------------------------------------ the fronts

    @Override
    public boolean active(BlockEntity be) {
        if (!(be instanceof RackCaseBlockEntity rack) || !ControlFaces.near(be) || !rack.sideOpen(false)) {
            return false;
        }
        for (int slot = 0; slot < rack.slots(); slot++) {
            if (RackRouters.isRouter(rack, slot)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void render(BlockEntity be, PoseStack pose, MultiBufferSource buffers) {
        RackCaseBlockEntity rack = (RackCaseBlockEntity) be;
        for (int slot = 0; slot < rack.slots(); slot++) {
            Unit unit = RackRouters.isRouter(rack, slot) ? UNITS.get(new Slot(rack.getBlockPos(), slot)) : null;
            SignalNode node = unit == null || !unit.on ? null : rack.signalNode(slot + 1);
            Placement at = node == null ? null : node.placement();
            if (at != null) {
                pose.pushPose();
                Face.turn(pose, at.facing());
                pose.translate(at.ox(), at.oy(), at.oz());
                RouterFace.draw(unit.router, RouterFace.RACK, pose, buffers);
                pose.popPose();
            }
        }
    }
}
