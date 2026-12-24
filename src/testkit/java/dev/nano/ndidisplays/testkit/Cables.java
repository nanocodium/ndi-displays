package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import dev.nano.ndidisplays.block.NdiRouterBlockEntity;
import dev.nano.ndidisplays.compat.rackworks.Jack;
import dev.nano.ndidisplays.compat.rackworks.VideoBlockEntity;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/** RackWorks' BNC cable between our gear, laid the way a player does: aim at a socket, right-click. */
final class Cables {

    private static final BlockPos FROM = Scenarios.STAGE.offset(-1, 0, 0);
    private static final BlockPos TO = Scenarios.STAGE.offset(2, 0, 0);

    private Cables() {
    }

    static void run(Engine e) {
        if (!ModList.get().isLoaded("rackworks")) {
            throw new Scenarios.Skip("RackWorks is not installed");
        }
        Item cable = ForgeRegistries.ITEMS.getValue(new ResourceLocation("rackworks", "audio_bnccable"));
        e.check(cable != null, "no BNC cable item");
        Scenarios.home(e);
        try {
            for (Block camera : List.of(NdiDisplays.BROADCAST_CAMERA.get(), NdiDisplays.PTZ_CAMERA.get(),
                    NdiDisplays.JIB_CAMERA.get(), NdiDisplays.TRACK_CAMERA.get())) {
                patch(e, cable, camera, NdiDisplays.NDI_ROUTER.get(), 0);
            }
            for (Block gear : List.of(NdiDisplays.VISION_SWITCHER.get(), NdiDisplays.PROJECTOR.get(),
                    NdiDisplays.PRO_MONITOR.get(), NdiDisplays.ULTRAWIDE_MONITOR.get())) {
                patch(e, cable, NdiDisplays.BROADCAST_CAMERA.get(), gear, 0);
            }
            patch(e, cable, NdiDisplays.BROADCAST_CAMERA.get(), NdiDisplays.VISION_SWITCHER.get(), 7);
            patch(e, cable, NdiDisplays.BROADCAST_CAMERA.get(), NdiDisplays.NDI_ROUTER.get(), 1);
            life(e, cable);
        } finally {
            e.client(() -> e.mc.options.keyShift.setDown(false));
            Scenarios.home(e);
        }
    }

    private static String what(Block from, Block to, int input) {
        return ForgeRegistries.BLOCKS.getKey(from).getPath() + " -> " + ForgeRegistries.BLOCKS.getKey(to).getPath()
                + " SDI " + (input + 1);
    }

    /** Both blocks with their backs to the player, and a cable from one to the other. */
    private static void patch(Engine e, Item cable, Block from, Block to, int input) {
        String what = what(from, to, input);
        Scenarios.clear(e);
        e.server(() -> {
            for (BlockPos pos : List.of(FROM, TO)) {
                BlockState state = (pos == FROM ? from : to).defaultBlockState();
                Scenarios.level(e).setBlock(pos, state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), 3);
            }
            Scenarios.player(e).getInventory().clearContent();
            Scenarios.player(e).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(cable, 64));
        });
        e.client(() -> e.mc.setScreen(null));
        e.ticks(6);
        click(e, FROM, 0, false);
        click(e, TO, input, false);
        String name = e.server(() -> gear(e, FROM).videoOut());
        e.check(!name.isEmpty(), what + ": the camera has no name");
        String got = e.server(() -> gear(e, TO).cabled(input));
        e.check(got.equals(name), what + ": the cable brought '" + got + "', not '" + name + "'");
        if (to == NdiDisplays.NDI_ROUTER.get()) {
            e.check(e.server(() -> ((NdiRouterBlockEntity) gear(e, TO)).getSourceName()).equals(name), what + ": not routed");
            e.check(e.client(() -> ((NdiRouterBlockEntity) e.mc.level.getBlockEntity(TO)).sdiOnAir()) == input + 1,
                    what + ": the router's display does not know it");
        }
        look(e, new Vec3(FROM.getX() + 2, FROM.getY() + 2.2, FROM.getZ() - 2.2), new Vec3(FROM.getX() + 2, FROM.getY() + 0.5, FROM.getZ() + 0.5));
        if (to == NdiDisplays.PROJECTOR.get()) {
            // the plug has to stay in the back of the head
            for (int i = 0; i < 2; i++) {
                float yaw = i * 50, pitch = i * 30;
                e.server(() -> {
                    var head = (dev.nano.ndidisplays.block.ProjectorBlockEntity) gear(e, TO);
                    head.applyConfig(head.getSourceName(), 0, yaw, pitch, 24, 16F / 9F, 1, 24, 0, 0, 0, 0, 1, 0, true, false);
                    Scenarios.level(e).sendBlockUpdated(TO, head.getBlockState(), head.getBlockState(), 3);
                });
                look(e, new Vec3(TO.getX() - 0.3, TO.getY() + 1.7, TO.getZ() - 1.3), new Vec3(TO.getX() + 0.5, TO.getY() + 0.5, TO.getZ() + 0.4));
                e.ticks(10);
                e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget())).save("cable-head-" + i);
            }
            e.check(e.server(() -> gear(e, TO).cabled(input)).equals(name), "aiming the projector pulled its cable");
        }
        e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget())).save("cable-" + what.replace(" -> ", "-").replace(" SDI ", "-"));
    }

    /** One cable camera to router: renamed, saved, unloaded, pulled, laid again, its camera broken. */
    private static void life(Engine e, Item cable) {
        patch(e, cable, NdiDisplays.BROADCAST_CAMERA.get(), NdiDisplays.NDI_ROUTER.get(), 0);
        e.server(() -> ((NdiCameraBlockEntity) gear(e, FROM)).applyConfig("Stage left", true, 0, 30, 60, 0, 0, 0, 0, 0));
        e.ticks(2);
        e.check(source(e).equals("Stage left"), "the router did not follow the camera's new name: " + source(e));

        String before = e.server(() -> gear(e, TO).saveWithoutMetadata().toString());
        e.check(before.equals(e.server(() -> {
            VideoBlockEntity be = gear(e, TO);
            be.load(be.saveWithoutMetadata());
            return be.saveWithoutMetadata().toString();
        })), "a saved cable does not load back");

        // the world's spawn keeps its chunks
        BlockPos spawn = e.server(() -> Scenarios.level(e).getSharedSpawnPos());
        e.server(() -> Scenarios.level(e).setDefaultSpawnPos(new BlockPos(4000, -60, 4000), 0));
        e.server(() -> Scenarios.player(e).teleportTo(Scenarios.level(e), 4000, 100, 4000, 0, 0));
        e.ticks(160);
        e.check(!e.server(() -> Scenarios.level(e).isLoaded(TO)), "the chunk never unloaded");
        e.server(() -> Scenarios.player(e).teleportTo(Scenarios.level(e), Scenarios.HOME.getX() + 0.5, Scenarios.HOME.getY(), Scenarios.HOME.getZ() + 0.5, 0, 0));
        e.ticks(60);
        e.check(before.equals(e.server(() -> gear(e, TO).saveWithoutMetadata().toString())), "leaving and coming back changed the cable");
        e.check(source(e).equals("Stage left"), "leaving and coming back lost the source");
        e.server(() -> Scenarios.level(e).setDefaultSpawnPos(spawn, 0));

        click(e, TO, 0, true);
        e.check(e.server(() -> gear(e, TO).cabled(0)).isEmpty(), "sneak and right-click did not pull the cable");
        e.check(source(e).isEmpty(), "the router still shows the pulled camera");

        click(e, FROM, 0, false);
        click(e, TO, 0, false);
        e.check(source(e).equals("Stage left"), "laying the cable again did nothing");
        e.server(() -> Scenarios.level(e).destroyBlock(FROM, false));
        e.ticks(4);
        e.check(source(e).isEmpty(), "the router still shows a camera that was broken");
        int dropped = e.server(() -> Scenarios.level(e).getEntitiesOfClass(ItemEntity.class, new AABB(FROM).inflate(6),
                i -> i.getItem().is(cable)).stream().mapToInt(i -> i.getItem().getCount()).sum());
        e.check(dropped > 0, "breaking the camera did not give the cable back");
    }

    private static String source(Engine e) {
        return e.server(() -> ((NdiRouterBlockEntity) gear(e, TO)).getSourceName());
    }

    private static VideoBlockEntity gear(Engine e, BlockPos pos) {
        return (VideoBlockEntity) Scenarios.level(e).getBlockEntity(pos);
    }

    static void click(Engine e, BlockPos pos, int jack, boolean sneak) {
        press(e, e.server(() -> {
            Jack j = gear(e, pos).jacks().get(jack);
            var at = new org.joml.Vector3f((float) j.x(), (float) j.y(), (float) j.z());
            if (gear(e, pos).jackPose() != null) {
                gear(e, pos).jackPose().transformPosition(at);
            }
            return new Vec3(pos.getX() + 1 - at.x, pos.getY() + at.y, pos.getZ() + 1 - at.z);
        }), -1.6, sneak);
    }

    /** Stands {@code dz} from a spot with feet on the floor, looks at it and right-clicks. */
    static void press(Engine e, Vec3 spot, double dz, boolean sneak) {
        e.server(() -> {
            ServerPlayer player = Scenarios.player(e);
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
            player.teleportTo(Scenarios.level(e), spot.x, Scenarios.STAGE.getY(), spot.z + dz, 0, 0);
        });
        e.ticks(4);
        e.client(() -> e.mc.options.keyShift.setDown(sneak));
        e.ticks(6);
        e.client(() -> {
            Vec3 d = spot.subtract(e.mc.player.getEyePosition());
            e.mc.player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
            e.mc.player.setXRot((float) Math.toDegrees(Math.atan2(-d.y, Math.hypot(d.x, d.z))));
        });
        e.ticks(3);
        e.client(() -> KeyMapping.click(e.mc.options.keyUse.getKey()));
        e.ticks(4);
        e.client(() -> e.mc.options.keyShift.setDown(false));
        e.ticks(6);
    }

    static void look(Engine e, Vec3 eye, Vec3 at) {
        e.server(() -> {
            ServerPlayer player = Scenarios.player(e);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            Vec3 d = at.subtract(eye);
            player.teleportTo(Scenarios.level(e), eye.x, eye.y - player.getEyeHeight(), eye.z,
                    (float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) Math.toDegrees(Math.atan2(-d.y, Math.hypot(d.x, d.z))));
        });
        e.ticks(4);
    }
}
