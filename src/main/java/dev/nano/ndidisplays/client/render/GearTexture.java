package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import dev.nano.ndidisplays.NdiDisplays;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.MipmapGenerator;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;

/**
 * The large baked textures of the camera rigs and lights. Ordinary entity textures have no smaller
 * versions of themselves, so at any distance a 2048 px one turns into crawling sparkle; these carry
 * mipmaps and are always filtered.
 *
 * All of them together fill some 200 MB of the graphics card, so each is only loaded when something
 * first wears it: read on another thread, and a plain dark grey for the moment that takes.
 */
public final class GearTexture extends AbstractTexture {

    private static final int LEVELS = 4;
    private static final String[] NAMES = {"broadcast_camera", "ptz_camera", "jib_camera", "track_camera",
            "cable_cam", "drone", "worklight", "shoulder_rig", "projection_screen", "venue_projector", "classroom_projector"};

    private static final Logger LOGGER = LogUtils.getLogger();

    private enum State {
        UNUSED, READING, LOADED
    }

    private final ResourceLocation location;
    private volatile State state = State.UNUSED;
    /** Counts resource reloads, so that a picture read before one is not shown after it. */
    private volatile int generation;

    private GearTexture(ResourceLocation location) {
        this.location = location;
    }

    public static ResourceLocation of(String name) {
        return new ResourceLocation(NdiDisplays.MODID, "textures/entity/" + name + "_atlas.png");
    }

    /** Render thread, once; the texture manager reloads them with the resource packs from then on. */
    public static void register() {
        for (String name : NAMES) {
            ResourceLocation at = of(name);
            Minecraft.getInstance().getTextureManager().register(at, new GearTexture(at));
        }
    }

    /** Called with every resource reload; what was in use before it is wanted again at once. */
    @Override
    public void load(ResourceManager resources) {
        generation++;
        if (state != State.UNUSED) {
            read(resources);
        }
    }

    @Override
    public int getId() {
        if (state == State.UNUSED && RenderSystem.isOnRenderThread()) {
            state = State.READING; // before anything below asks for the id again
            int before = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
            try (NativeImage grey = new NativeImage(1, 1, false)) {
                grey.setPixelRGBA(0, 0, 0xFF303030);
                TextureUtil.prepareImage(super.getId(), 0, 1, 1);
                grey.upload(0, 0, 0, 0, 0, 1, 1, true, false, true, false);
            }
            GlStateManager._bindTexture(before);
            read(Minecraft.getInstance().getResourceManager());
        }
        return super.getId();
    }

    private void read(ResourceManager resources) {
        state = State.READING;
        int now = generation;
        Util.backgroundExecutor().execute(() -> {
            NativeImage[] sizes;
            try (InputStream in = resources.open(location)) {
                NativeImage full = NativeImage.read(in);
                int levels = Math.min(LEVELS, Integer.numberOfTrailingZeros(full.getWidth() | full.getHeight()));
                sizes = MipmapGenerator.generateMipLevels(new NativeImage[]{full}, levels);
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("[ndidisplays] texture {} failed to load: {}", location, e.toString());
                return;
            }
            RenderSystem.recordRenderCall(() -> {
                if (now == generation) {
                    upload(sizes);
                } else { // the resource packs were reloaded meanwhile
                    for (NativeImage size : sizes) {
                        size.close();
                    }
                }
            });
        });
    }

    private void upload(NativeImage[] sizes) {
        int before = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
        TextureUtil.prepareImage(super.getId(), sizes.length - 1, sizes[0].getWidth(), sizes[0].getHeight());
        for (int i = 0; i < sizes.length; i++) {
            try (NativeImage size = sizes[i]) {
                size.upload(i, 0, 0, 0, 0, size.getWidth(), size.getHeight(), true, false, true, false);
            }
        }
        state = State.LOADED;
        setFilter(true, true);
        GlStateManager._bindTexture(before);
    }

    /** Render types ask for the plain, unfiltered kind every time they bind a texture. */
    @Override
    public void setFilter(boolean blur, boolean mipmap) {
        bind();
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_LINEAR_MIPMAP_LINEAR);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_S, GL12C.GL_CLAMP_TO_EDGE);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_T, GL12C.GL_CLAMP_TO_EDGE);
    }
}
