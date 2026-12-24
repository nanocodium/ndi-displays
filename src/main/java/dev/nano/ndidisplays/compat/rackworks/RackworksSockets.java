package dev.nano.ndidisplays.compat.rackworks;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rackworks.api.AddonHosts;
import com.rackworks.client.CableRenderer;
import com.rackworks.common.LiftMoves;
import com.rackworks.gear.Connector;
import com.rackworks.power.CableBounds;
import com.rackworks.power.GearHost;
import com.rackworks.power.NodeKey;
import com.rackworks.power.Placement;
import com.rackworks.power.PortLinks;
import com.rackworks.power.PowerWorld;
import com.rackworks.signal.SignalConn;
import com.rackworks.signal.SignalNode;
import com.rackworks.signal.SignalPort;
import com.rackworks.signal.SignalSpec;
import com.rackworks.signal.SignalWorld;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** One block's SDI sockets as RackWorks sees them: a node of its signal network with BNC connectors. */
final class RackworksSockets implements VideoSockets, GearHost, SignalNode {

    private static final String TAG = "Sdi";
    private static final double WIDE = 0.05;

    private final VideoBlockEntity gear;
    private final PortLinks links = new PortLinks();
    private SignalSpec spec;
    private List<Connector> connectors;
    private Matrix4f connectorsAt;

    RackworksSockets(VideoBlockEntity gear) {
        this.gear = gear;
    }

    static void register(BlockEntityType<?> type) {
        AddonHosts.register(type, be -> be instanceof VideoBlockEntity video && video.sockets() instanceof RackworksSockets s ? s : null);
    }

    // ------------------------------------------------------------------ what RackWorks asks

    @Override
    public List<SignalNode> signalNodes() {
        return gear.jacks().isEmpty() ? List.of() : List.of(this);
    }

    @Override
    public NodeKey key() {
        return NodeKey.of(gear.getBlockPos().asLong());
    }

    @Override
    public String nodeName() {
        return gear.getBlockState().getBlock().getDescriptionId();
    }

    @Override
    public String gearId() {
        return nodeName();
    }

    @Override
    public Placement placement() {
        BlockPos at = gear.getBlockPos();
        return Placement.block(at.getX(), at.getY(), at.getZ(), gear.jackFacing());
    }

    @Override
    public List<Connector> connectors() {
        Matrix4f pose = gear.jackPose();
        if (connectors == null || !java.util.Objects.equals(pose, connectorsAt)) {
            List<Connector> all = new ArrayList<>();
            for (Jack j : gear.jacks()) {
                int way = j.south() ? 1 : -1;
                Vector3f at = new Vector3f((float) j.x(), (float) j.y(), (float) j.z());
                Vector3f out = new Vector3f(0, 0, way);
                Vector3f side = new Vector3f(way, 0, 0);
                Vector3f up = new Vector3f(0, 1, 0);
                if (pose != null) {
                    pose.transformPosition(at);
                    pose.transformDirection(out);
                    pose.transformDirection(side);
                    pose.transformDirection(up);
                }
                all.add(new Connector(j.id(), "bnc", at.x, at.y, at.z, out.x, out.y, out.z, side.x, side.y, side.z, up.x, up.y, up.z,
                        WIDE, WIDE, j.depth(), 0, "", false, false, 0, "", ""));
            }
            connectors = List.copyOf(all);
            connectorsAt = pose;
        }
        return connectors;
    }

    @Override
    public SignalSpec signalSpec() {
        if (spec == null) {
            List<SignalPort> ports = new ArrayList<>();
            for (Jack j : gear.jacks()) {
                ports.add(j.out()
                        ? SignalPort.out("gui.ndidisplays.sdi_out", j.number(), SignalConn.BNC, j.number(), j.id())
                        : SignalPort.in("gui.ndidisplays.sdi_in", j.number(), SignalConn.BNC, j.number(), j.id()));
            }
            spec = new SignalSpec(gearId(), SignalSpec.Kind.OTHER, List.copyOf(ports), List.of(), 0, 0);
        }
        return spec;
    }

    @Override
    public PortLinks signalLinks() {
        return links;
    }

    @Override
    public void signalLinksChanged() {
        takeInputs();
        gear.setChanged();
        Level level = gear.getLevel();
        if (level != null) {
            level.sendBlockUpdated(gear.getBlockPos(), gear.getBlockState(), gear.getBlockState(), Block.UPDATE_CLIENTS);
            SignalWorld.changed(level);
        }
    }

    // ------------------------------------------------------------------ what the cables carry

    private static RackworksSockets at(Level level, PortLinks.End end) {
        BlockPos pos = BlockPos.of(end.other().pos());
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof VideoBlockEntity video
                && video.sockets() instanceof RackworksSockets s ? s : null;
    }

    /** Gives every input the name of what is on the other end of its cable. */
    private void takeInputs() {
        Level level = gear.getLevel();
        if (level == null || level.isClientSide) {
            return;
        }
        List<Jack> jacks = gear.jacks();
        for (int port = 0; port < jacks.size(); port++) {
            if (jacks.get(port).out()) {
                continue;
            }
            int input = jacks.get(port).number() - 1;
            PortLinks.End end = links.get(port);
            if (end == null) {
                gear.setCabled(input, "");
                continue;
            }
            String name = RackRouters.from(level, end);
            if (name != null) {
                gear.setCabled(input, name);
            }
        }
    }

    @Override
    public void renamed() {
        Level level = gear.getLevel();
        List<Jack> jacks = gear.jacks();
        for (int port = 0; port < jacks.size(); port++) {
            PortLinks.End end = jacks.get(port).out() ? links.get(port) : null;
            RackworksSockets to = end == null ? null : at(level, end);
            if (to != null && to != this) {
                to.signalLinksChanged();
            }
        }
    }

    // ------------------------------------------------------------------ the block's life

    @Override
    public void save(CompoundTag tag) {
        links.save(tag, TAG, gear.getBlockPos().asLong());
    }

    @Override
    public void load(CompoundTag tag) {
        links.load(tag, TAG, gear.jacks().size(), gear.getBlockPos().asLong());
    }

    @Override
    public void loaded() {
        Level level = gear.getLevel();
        PowerWorld.track(this, level);
        SignalWorld.load(level, signalNodes());
        PowerWorld.rebindMovedHost(level, this);
    }

    @Override
    public void gone(boolean broken) {
        Level level = gear.getLevel();
        if (level == null) {
            return;
        }
        PowerWorld.untrack(this);
        if (broken && !level.isClientSide && !links.isEmpty()
                && !LiftMoves.keepCables(level, gear.getBlockPos(), Blocks.AIR.defaultBlockState())) {
            SignalWorld.unplugAndDrop(level, gear.getBlockPos(), this);
        }
        SignalWorld.unload(level, signalNodes());
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public AABB around(AABB box) {
        return links.isEmpty() ? box : box.minmax(CableBounds.around(gear.getBlockPos(), links));
    }

    @Override
    public void draw(PoseStack pose, Object buffers) {
        if (!links.isEmpty()) {
            Drawing.draw(gear, pose, buffers);
        }
    }

    /** Apart, so a server never loads the client classes it names. */
    private static final class Drawing {

        static void draw(VideoBlockEntity gear, PoseStack pose, Object buffers) {
            CableRenderer.draw(gear, pose, (MultiBufferSource) buffers);
        }
    }
}
