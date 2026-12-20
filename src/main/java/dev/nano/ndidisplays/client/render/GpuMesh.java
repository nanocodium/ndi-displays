package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/**
 * Triangles that stay on the graphics card.
 *
 * The usual way to draw from a block entity is to hand over every corner again each frame, worked
 * out on the processor. For models of ten thousand triangles, drawn for the player and once more
 * for every camera, that cost more than the rest of the world. Here only where it stands, its
 * light and its colour are sent.
 */
final class GpuMesh {

    /** Off with -Dndidisplays.gpuModels=false, for drivers that cannot be trusted with it. */
    private static final boolean ENABLED =
            !"false".equalsIgnoreCase(System.getProperty("ndidisplays.gpuModels"));

    private static final int FLOATS = 8;
    private static final int STRIDE = FLOATS * Float.BYTES;

    private final int buffer;
    /** One per vertex layout in use: they number the same inputs differently. */
    private int entityArray;
    private int blockArray;

    /** @param vertices x, y, z, u, v and the normal of each corner, three corners to a triangle */
    GpuMesh(float[] vertices) {
        buffer = GlStateManager._glGenBuffers();
        GlStateManager._glBindBuffer(GL15C.GL_ARRAY_BUFFER, buffer);
        FloatBuffer data = MemoryUtil.memAllocFloat(Math.max(1, vertices.length));
        try {
            data.put(vertices).flip();
            GL15C.glBufferData(GL15C.GL_ARRAY_BUFFER, data, GL15C.GL_STATIC_DRAW);
        } finally {
            MemoryUtil.memFree(data);
        }
        GlStateManager._glBindBuffer(GL15C.GL_ARRAY_BUFFER, 0);
    }

    /**
     * Whether something drawn into these buffers may be drawn at once instead: not under a shader
     * pack, whose vertices carry more than ours, nor into a buffer that does something else with
     * them, such as the outline of a glowing entity.
     */
    static boolean usable(MultiBufferSource buffers, RenderType type) {
        return ENABLED && RenderSystem.isOnRenderThread()
                && buffers == Minecraft.getInstance().renderBuffers().bufferSource()
                && (type.format() == DefaultVertexFormat.NEW_ENTITY || type.format() == DefaultVertexFormat.BLOCK)
                && !ShaderPackCompat.shaderPackActive();
    }

    /** @param ranges first vertex and number of vertices, in pairs */
    void draw(PoseStack.Pose pose, RenderType type, int light, int[] ranges, int rangeCount,
              float r, float g, float b, float a) {
        type.setupRenderState();
        ShaderInstance shader = RenderSystem.getShader();
        if (shader == null) {
            type.clearRenderState();
            return;
        }
        BufferUploader.invalidate();
        boolean block = type.format() == DefaultVertexFormat.BLOCK;
        if (block) {
            GlStateManager._glBindVertexArray(blockArray == 0 ? blockArray = array(type) : blockArray);
        } else {
            GlStateManager._glBindVertexArray(entityArray == 0 ? entityArray = array(type) : entityArray);
        }
        int location = 0;
        for (VertexFormatElement element : type.format().getElements()) {
            if (element == DefaultVertexFormat.ELEMENT_COLOR) {
                GL20C.glVertexAttrib4f(location, r, g, b, a);
            } else if (element == DefaultVertexFormat.ELEMENT_UV1) {
                GL30C.glVertexAttribI2i(location, OverlayTexture.NO_OVERLAY & 0xFFFF, OverlayTexture.NO_OVERLAY >> 16);
            } else if (element == DefaultVertexFormat.ELEMENT_UV2) {
                GL30C.glVertexAttribI2i(location, light & 0xFFFF, light >> 16 & 0xFFFF);
            }
            location++;
        }
        uniforms(shader, pose);
        shader.apply();
        for (int i = 0; i < rangeCount; i += 2) {
            GL11C.glDrawArrays(GL11C.GL_TRIANGLES, ranges[i], ranges[i + 1]);
        }
        shader.clear();
        GlStateManager._glBindVertexArray(0);
        type.clearRenderState();
    }

    private int array(RenderType type) {
        int array = GlStateManager._glGenVertexArrays();
        GlStateManager._glBindVertexArray(array);
        GlStateManager._glBindBuffer(GL15C.GL_ARRAY_BUFFER, buffer);
        int location = 0;
        for (VertexFormatElement element : type.format().getElements()) {
            int size = element == DefaultVertexFormat.ELEMENT_UV0 ? 2 : 3;
            int offset = element == DefaultVertexFormat.ELEMENT_POSITION ? 0
                    : element == DefaultVertexFormat.ELEMENT_UV0 ? 3
                    : element == DefaultVertexFormat.ELEMENT_NORMAL ? 5 : -1;
            if (offset >= 0) {
                GL20C.glEnableVertexAttribArray(location);
                GL20C.glVertexAttribPointer(location, size, GL11C.GL_FLOAT, false, STRIDE, (long) offset * Float.BYTES);
            }
            location++;
        }
        GlStateManager._glBindBuffer(GL15C.GL_ARRAY_BUFFER, 0);
        return array;
    }

    /** What VertexBuffer sends along, with the pose in the matrix instead of in the corners. */
    private static void uniforms(ShaderInstance shader, PoseStack.Pose pose) {
        for (int i = 0; i < 12; i++) {
            shader.setSampler("Sampler" + i, RenderSystem.getShaderTexture(i));
        }
        if (shader.MODEL_VIEW_MATRIX != null) {
            shader.MODEL_VIEW_MATRIX.set(new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.pose()));
        }
        if (shader.PROJECTION_MATRIX != null) {
            shader.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
        }
        if (shader.INVERSE_VIEW_ROTATION_MATRIX != null) {
            shader.INVERSE_VIEW_ROTATION_MATRIX.set(new Matrix3f());
        }
        if (shader.COLOR_MODULATOR != null) {
            shader.COLOR_MODULATOR.set(RenderSystem.getShaderColor());
        }
        if (shader.GLINT_ALPHA != null) {
            shader.GLINT_ALPHA.set(RenderSystem.getShaderGlintAlpha());
        }
        if (shader.FOG_START != null) {
            shader.FOG_START.set(RenderSystem.getShaderFogStart());
        }
        if (shader.FOG_END != null) {
            shader.FOG_END.set(RenderSystem.getShaderFogEnd());
        }
        if (shader.FOG_COLOR != null) {
            shader.FOG_COLOR.set(RenderSystem.getShaderFogColor());
        }
        if (shader.FOG_SHAPE != null) {
            shader.FOG_SHAPE.set(com.mojang.blaze3d.shaders.FogShape.SPHERE.getIndex());
        }
        if (shader.TEXTURE_MATRIX != null) {
            shader.TEXTURE_MATRIX.set(RenderSystem.getTextureMatrix());
        }
        if (shader.GAME_TIME != null) {
            shader.GAME_TIME.set(RenderSystem.getShaderGameTime());
        }
        if (shader.SCREEN_SIZE != null) {
            var window = Minecraft.getInstance().getWindow();
            shader.SCREEN_SIZE.set((float) window.getWidth(), (float) window.getHeight());
        }
        RenderSystem.setupShaderLights(shader);
        // The normals stay as the model has them, so the light turns the other way round instead.
        Matrix3f back = new Matrix3f(pose.normal()).transpose();
        turn(shader.LIGHT0_DIRECTION, back);
        turn(shader.LIGHT1_DIRECTION, back);
    }

    private static void turn(com.mojang.blaze3d.shaders.Uniform light, Matrix3f by) {
        if (light != null) {
            FloatBuffer now = light.getFloatBuffer();
            light.set(by.transform(new Vector3f(now.get(0), now.get(1), now.get(2))));
        }
    }

    void close() {
        GlStateManager._glDeleteBuffers(buffer);
        for (int array : new int[]{entityArray, blockArray}) {
            if (array != 0) {
                GlStateManager._glDeleteVertexArrays(array);
            }
        }
    }
}
