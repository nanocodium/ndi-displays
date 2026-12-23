package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import dev.nano.ndidisplays.NdiDisplays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.MipmapGenerator;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;

import java.io.IOException;
import java.io.InputStream;

/**
 * The large baked textures of the camera rigs and lights. Ordinary entity textures have no smaller
 * versions of themselves, so at any distance a 2048 px one turns into crawling sparkle; these carry
 * mipmaps and are always filtered.
 */
public final class GearTexture extends AbstractTexture {

    private static final int LEVELS = 4;
    private static final String[] NAMES = {"broadcast_camera", "ptz_camera", "jib_camera", "track_camera",
            "cable_cam", "drone", "worklight", "shoulder_rig", "projection_screen"};

    private final ResourceLocation location;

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

    @Override
    public void load(ResourceManager resources) throws IOException {
        try (InputStream in = resources.open(location); NativeImage full = NativeImage.read(in)) {
            int levels = Math.min(LEVELS, Integer.numberOfTrailingZeros(full.getWidth() | full.getHeight()));
            NativeImage[] sizes = MipmapGenerator.generateMipLevels(new NativeImage[]{full}, levels);
            TextureUtil.prepareImage(getId(), levels, full.getWidth(), full.getHeight());
            for (int i = 0; i < sizes.length; i++) {
                NativeImage size = sizes[i];
                size.upload(i, 0, 0, 0, 0, size.getWidth(), size.getHeight(), true, false, true, false);
                if (size != full) {
                    size.close();
                }
            }
        }
        setFilter(true, true);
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
