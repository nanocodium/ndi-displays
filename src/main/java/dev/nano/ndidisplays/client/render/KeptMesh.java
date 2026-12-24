package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import dev.nano.ndidisplays.NdiDisplays;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * The surfaces one projector lights, kept on the graphics card for as long as they are drawn. Lights
 * come and go in many ways (blocks broken, rigs leaving, worlds closing), so nobody has to hand this
 * back: what has not been drawn for a while is freed, and laid out again if it is wanted after all.
 */
@Mod.EventBusSubscriber(modid = NdiDisplays.MODID, value = Dist.CLIENT)
final class KeptMesh {

    private static final long EXPIRE_MS = 5_000L;
    private static final List<KeptMesh> KEPT = new ArrayList<>();

    private VertexBuffer buffer;
    private long drawn;

    void draw(List<float[]> quads, Matrix4f modelView, ShaderInstance shader) {
        if (buffer == null) {
            buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            buffer.bind();
            buffer.upload(ProjectorRenderer.lay(new Matrix4f(), quads));
            KEPT.add(this);
        } else {
            buffer.bind();
        }
        drawn = System.currentTimeMillis();
        buffer.drawWithShader(modelView, RenderSystem.getProjectionMatrix(), shader);
        VertexBuffer.unbind();
    }

    void close() {
        if (buffer != null) {
            buffer.close();
            buffer = null;
            KEPT.remove(this);
        }
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || KEPT.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (KeptMesh mesh : List.copyOf(KEPT)) {
            if (now - mesh.drawn > EXPIRE_MS) {
                mesh.close();
            }
        }
    }
}
