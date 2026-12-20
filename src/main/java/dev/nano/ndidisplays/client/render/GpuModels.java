package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Baked block models drawn by a renderer, many times over, from a {@link GpuMesh}. */
final class GpuModels {

    private record Entry(GpuMesh mesh, int[] all) {
    }

    private static final Map<BakedModel, Entry> MESHES = new IdentityHashMap<>();

    private GpuModels() {
    }

    static void draw(PoseStack pose, MultiBufferSource buffers, BlockState state, BakedModel model, int light) {
        if (!GpuMesh.usable(buffers, RenderType.cutout())) {
            Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(
                    pose.last(), buffers.getBuffer(RenderType.cutout()), state, model, 1.0F, 1.0F, 1.0F,
                    light, OverlayTexture.NO_OVERLAY);
            return;
        }
        Entry entry = MESHES.get(model);
        if (entry == null) {
            if (MESHES.size() >= 16) { // models of before a resource reload
                MESHES.values().forEach(e -> e.mesh.close());
                MESHES.clear();
            }
            entry = bake(state, model);
            MESHES.put(model, entry);
        }
        if (entry.all[1] > 0) {
            entry.mesh.draw(pose.last(), RenderType.cutout(), light, entry.all, 2, 1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private static Entry bake(BlockState state, BakedModel model) {
        List<BakedQuad> quads = new ArrayList<>();
        RandomSource random = RandomSource.create();
        for (int i = 0; i < 7; i++) {
            random.setSeed(42L);
            quads.addAll(model.getQuads(state, i == 6 ? null : Direction.values()[i], random));
        }
        float[] out = new float[quads.size() * 6 * 8];
        int at = 0;
        int step = DefaultVertexFormat.BLOCK.getIntegerSize();
        for (BakedQuad quad : quads) {
            int[] v = quad.getVertices();
            for (int corner : new int[]{0, 1, 2, 2, 3, 0}) {
                int o = corner * step;
                for (int k = 0; k < 3; k++) {
                    out[at++] = Float.intBitsToFloat(v[o + k]);
                }
                out[at++] = Float.intBitsToFloat(v[o + 4]);
                out[at++] = Float.intBitsToFloat(v[o + 5]);
                int n = v[o + 7];
                out[at++] = (byte) n / 127.0F;
                out[at++] = (byte) (n >> 8) / 127.0F;
                out[at++] = (byte) (n >> 16) / 127.0F;
            }
        }
        return new Entry(new GpuMesh(out), new int[]{0, quads.size() * 6});
    }
}
