package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Arrays;

/** Other mods that keep per-frame state of their own, with a camera filming the same thing. */
final class Neighbours {

    private Neighbours() {
    }

    /** Stage Tents draws a run of cloth once per frame, whoever is looking. */
    static void drapes(Engine e) {
        if (!ModList.get().isLoaded("stagetents")) {
            throw new Scenarios.Skip("Stage Tents is not installed");
        }
        Scenarios.home(e);
        BlockPos home = Scenarios.HOME;
        var front = new NdiCameraBlockEntity.ViewState(
                new Vec3(home.getX() + 0.5, home.getY() + 1.6, home.getZ() + 1.5), 0, 0);
        for (String id : new String[]{"pendrillon", "curtain", "frise"}) {
            Scenarios.clear(e);
            e.ticks(10);
            Pixels bare = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
            Pixels bareFeed = Scenarios.capture(e, front, 70);
            Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("stagetents", id));
            e.check(block != null && block != Blocks.AIR, "no block stagetents:" + id);
            BlockState state = block.defaultBlockState();
            if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
            }
            Scenarios.fill(e, Scenarios.STAGE.offset(-3, 2, 2), Scenarios.STAGE.offset(3, 2, 2), state);
            e.ticks(20);
            Pixels alone = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
            e.check(alone.changed(bare, 12) > 0.005, id + " does not show up at all");
            double worst = 0;
            Pixels worstFrame = alone;
            for (int i = 0; i < 12; i++) {
                // Two cameras on the same cloth, then the player's own frame.
                Scenarios.capture(e, front, 70);
                Pixels[] shots = Scenarios.captures(e, front, 70, 2);
                Pixels now = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
                for (Pixels shot : shots) {
                    if (shot.changed(bareFeed, 12) < 0.005) {
                        shot.save("drapes-" + id + "-feed");
                        e.problem(id + " is missing from a camera's picture");
                        return;
                    }
                }
                double changed = now.changed(alone, 24);
                if (changed > worst) {
                    worst = changed;
                    worstFrame = now;
                }
            }
            if (worst > 0.003) {
                alone.save("drapes-" + id + "-without");
                worstFrame.save("drapes-" + id + "-with");
                e.problem(String.format("%s flickers while a camera films it: %.2f%% of the player's screen",
                        id, worst * 100));
            }
        }
        Scenarios.home(e);
    }

    /** OK Zoomer is the player's eye, not the camera's lens. */
    static void zoom(Engine e) {
        if (!ModList.get().isLoaded("ok_zoomer")) {
            throw new Scenarios.Skip("OK Zoomer is not installed");
        }
        Scenarios.home(e);
        Scenarios.fill(e, Scenarios.STAGE.offset(-1, 0, 6), Scenarios.STAGE.offset(1, 2, 6),
                Blocks.RED_CONCRETE.defaultBlockState());
        e.ticks(20);
        BlockPos home = Scenarios.HOME;
        var front = new NdiCameraBlockEntity.ViewState(
                new Vec3(home.getX() + 0.5, home.getY() + 1.6, home.getZ() + 1.5), 0, 0);
        KeyMapping key = Arrays.stream(e.mc.options.keyMappings)
                .filter(k -> k.getName().equals("key.ok_zoomer.zoom")).findFirst().orElse(null);
        e.check(key != null, "OK Zoomer has no zoom key");
        Pixels feed = Scenarios.capture(e, front, 70);
        Pixels eye = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
        try {
            e.client(() -> key.setDown(true));
            e.ticks(30);
            Pixels zoomedEye = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
            e.check(zoomedEye.dominated(0) > eye.dominated(0) * 2, "the zoom key did not zoom the player");
            Pixels zoomedFeed = Scenarios.capture(e, front, 70);
            if (zoomedFeed.changed(feed, 24) > 0.01) {
                feed.save("zoom-feed-before");
                zoomedFeed.save("zoom-feed-zoomed");
                e.problem("zooming with OK Zoomer zooms the camera's picture too");
            }
            Pixels after = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
            e.check(after.changed(zoomedEye, 24) < 0.02, "a camera capture ended the player's zoom");
        } finally {
            e.client(() -> key.setDown(false));
            e.ticks(20);
            Scenarios.home(e);
        }
    }
}
