package dev.nano.ndidisplays.compat;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.ModList;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.opengl.GL45C;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What a shader pack remembers of the player's last frame, set aside while a camera films.
 *
 * Packs keep buffers from one frame to the next, for smoother edges, exposure or coloured light. A
 * capture draws into the same ones, so a trace of the camera's picture showed in the player's next
 * frame. The buffers are copied on the graphics card before a capture and copied back after it.
 *
 * Reflective and for Oculus only. Without OpenGL 4.5 (macOS) the trace stays.
 */
public final class ShaderHistory {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** One buffer of the pack's and the copy of it. */
    private record Kept(int texture, int target, int format, int width, int height, int depth, int copy) {
        boolean fits(int texture, int target, int format, int width, int height, int depth) {
            return this.texture == texture && this.target == target && this.format == format
                    && this.width == width && this.height == height && this.depth == depth;
        }
    }

    private static final List<Kept> COPIES = new ArrayList<>();
    private static boolean failed;
    private static Method pipelineManager;
    private static Method pipelineNow;
    private static Field renderTargets;
    private static Field targetSettings;
    private static Field customImages;

    private ShaderHistory() {
    }

    /** Call before a capture under a shader pack. */
    public static void setAside() {
        if (failed || !ModList.get().isLoaded("oculus") || !GL.getCapabilities().OpenGL45) {
            return;
        }
        try {
            int n = 0;
            for (int[] texture : remembered()) {
                n = keep(n, texture[0], texture[1]);
            }
            drop(n);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            LOGGER.warn("[ndidisplays] this Oculus is unknown; camera pictures may leave a trace under shader packs", e);
            failed = true;
            drop(0);
        }
    }

    /** Call after the capture, whether it worked or not. */
    public static void giveBack() {
        for (Kept kept : COPIES) {
            if (GL11C.glIsTexture(kept.texture)) {
                GL43C.glCopyImageSubData(kept.copy, kept.target, 0, 0, 0, 0, kept.texture, kept.target, 0, 0, 0, 0,
                        kept.width, kept.height, kept.depth);
            }
        }
    }

    /** Frees the copies, once no camera films under a pack any more. */
    public static void release() {
        drop(0);
    }

    /** The textures, with their kind, that the pack does not clear at the start of a frame. */
    private static List<int[]> remembered() throws ReflectiveOperationException {
        if (pipelineManager == null) {
            Method manager = Class.forName("net.irisshaders.iris.Iris").getMethod("getPipelineManager");
            pipelineNow = manager.getReturnType().getMethod("getPipelineNullable");
            Class<?> pipeline = Class.forName("net.irisshaders.iris.pipeline.IrisRenderingPipeline");
            renderTargets = open(pipeline, "renderTargets");
            customImages = open(pipeline, "customImages");
            targetSettings = open(renderTargets.getType(), "targetSettingsMap");
            pipelineManager = manager;
        }
        List<int[]> found = new ArrayList<>();
        Object pipeline = pipelineNow.invoke(pipelineManager.invoke(null));
        if (!renderTargets.getDeclaringClass().isInstance(pipeline)) {
            return found;
        }
        Object targets = renderTargets.get(pipeline);
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) targetSettings.get(targets)).entrySet()) {
            if (cleared(entry.getValue())) {
                continue;
            }
            Object target = targets.getClass().getMethod("get", int.class).invoke(targets, entry.getKey());
            if (target != null) {
                found.add(new int[]{(Integer) target.getClass().getMethod("getMainTexture").invoke(target), GL11C.GL_TEXTURE_2D});
                found.add(new int[]{(Integer) target.getClass().getMethod("getAltTexture").invoke(target), GL11C.GL_TEXTURE_2D});
            }
        }
        for (Object image : (Iterable<?>) customImages.get(pipeline)) {
            Object kind = image.getClass().getMethod("getTarget").invoke(image);
            int target = (Integer) kind.getClass().getMethod("getGlType").invoke(kind);
            if (!cleared(image) && (target == GL11C.GL_TEXTURE_2D || target == GL12C.GL_TEXTURE_3D)) {
                found.add(new int[]{(Integer) image.getClass().getMethod("getId").invoke(image), target});
            }
        }
        return found;
    }

    private static boolean cleared(Object settings) throws ReflectiveOperationException {
        return (Boolean) settings.getClass().getMethod("shouldClear").invoke(settings);
    }

    private static int keep(int n, int texture, int target) {
        int width = GL45C.glGetTextureLevelParameteri(texture, 0, GL11C.GL_TEXTURE_WIDTH);
        int height = GL45C.glGetTextureLevelParameteri(texture, 0, GL11C.GL_TEXTURE_HEIGHT);
        int depth = GL45C.glGetTextureLevelParameteri(texture, 0, GL12C.GL_TEXTURE_DEPTH);
        int format = GL45C.glGetTextureLevelParameteri(texture, 0, GL11C.GL_TEXTURE_INTERNAL_FORMAT);
        if (format == GL11C.GL_RGBA) {
            format = GL11C.GL_RGBA8;
        } else if (format == GL11C.GL_RGB) {
            format = GL11C.GL_RGB8;
        }
        if (width <= 0 || height <= 0 || depth <= 0) {
            return n;
        }
        if (n >= COPIES.size() || !COPIES.get(n).fits(texture, target, format, width, height, depth)) {
            drop(n);
            int copy = GL45C.glCreateTextures(target);
            if (target == GL12C.GL_TEXTURE_3D) {
                GL45C.glTextureStorage3D(copy, 1, format, width, height, depth);
            } else {
                GL45C.glTextureStorage2D(copy, 1, format, width, height);
            }
            COPIES.add(new Kept(texture, target, format, width, height, depth, copy));
        }
        GL43C.glCopyImageSubData(texture, target, 0, 0, 0, 0, COPIES.get(n).copy, target, 0, 0, 0, 0, width, height, depth);
        return n + 1;
    }

    private static void drop(int from) {
        while (COPIES.size() > from) {
            GL30C.glDeleteTextures(COPIES.remove(COPIES.size() - 1).copy);
        }
    }

    private static Field open(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
