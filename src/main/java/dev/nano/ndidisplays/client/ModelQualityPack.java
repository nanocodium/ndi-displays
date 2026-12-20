package dev.nano.ndidisplays.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.nano.ndidisplays.ClientConfig;
import dev.nano.ndidisplays.NdiDisplays;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.AbstractPackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Hands out smaller copies of this mod's big model textures when the player asked for less detail.
 *
 * They are shrunk from the full ones as the game loads them, so the jar carries each texture once.
 * The pack is always there and empty at full quality; it sits just above the mod's own files, so
 * a resource pack that replaces a texture still wins.
 */
@Mod.EventBusSubscriber(modid = NdiDisplays.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ModelQualityPack extends AbstractPackResources {

    private static final String ID = "ndidisplays_model_quality";
    private static final List<String> FOLDERS = List.of("textures/block", "textures/entity");
    /** Nothing is shrunk below this. */
    private static final int SMALLEST = 128;

    private ModelQualityPack(String id) {
        super(id, true);
    }

    @SubscribeEvent
    public static void onAddPacks(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) {
            return;
        }
        event.addRepositorySource(packs -> packs.accept(Pack.create(ID,
                Component.translatable("gui.ndidisplays.options.quality"), true, ModelQualityPack::new,
                new Pack.Info(Component.translatable("gui.ndidisplays.options.quality.pack"),
                        SharedConstants.getCurrentVersion().getPackVersion(PackType.SERVER_DATA),
                        SharedConstants.getCurrentVersion().getPackVersion(PackType.CLIENT_RESOURCES),
                        FeatureFlagSet.of(), true),
                PackType.CLIENT_RESOURCES, Pack.Position.BOTTOM, true, PackSource.BUILT_IN)));
    }

    private static boolean shrinks(String path) {
        return ClientConfig.modelQuality().divisor > 1 && path.endsWith(".png")
                && FOLDERS.stream().anyMatch(folder -> path.startsWith(folder + "/"));
    }

    @Nullable
    private static Path file(String path) {
        Path found = ModList.get().getModFileById(NdiDisplays.MODID).getFile()
                .findResource("assets", NdiDisplays.MODID, path);
        return Files.exists(found) ? found : null;
    }

    private static InputStream shrunk(Path file) throws IOException {
        byte[] original = Files.readAllBytes(file);
        try (NativeImage full = NativeImage.read(new ByteArrayInputStream(original))) {
            int by = ClientConfig.modelQuality().divisor;
            while (by > 1 && Math.min(full.getWidth(), full.getHeight()) / by < SMALLEST) {
                by /= 2;
            }
            if (by <= 1) {
                return new ByteArrayInputStream(original);
            }
            try (NativeImage small = shrink(full, by)) {
                return new ByteArrayInputStream(small.asByteArray());
            }
        }
    }

    /** Averages squares of pixels; see-through ones do not tint their neighbours. */
    private static NativeImage shrink(NativeImage full, int by) {
        NativeImage small = new NativeImage(full.getWidth() / by, full.getHeight() / by, false);
        for (int y = 0; y < small.getHeight(); y++) {
            for (int x = 0; x < small.getWidth(); x++) {
                int alpha = 0;
                int red = 0;
                int green = 0;
                int blue = 0;
                for (int dy = 0; dy < by; dy++) {
                    for (int dx = 0; dx < by; dx++) {
                        int pixel = full.getPixelRGBA(x * by + dx, y * by + dy);
                        int a = pixel >>> 24;
                        alpha += a;
                        blue += (pixel >> 16 & 255) * a;
                        green += (pixel >> 8 & 255) * a;
                        red += (pixel & 255) * a;
                    }
                }
                int weight = Math.max(1, alpha);
                small.setPixelRGBA(x, y, alpha / (by * by) << 24 | blue / weight << 16
                        | green / weight << 8 | red / weight);
            }
        }
        return small;
    }

    @Nullable
    @Override
    public IoSupplier<InputStream> getRootResource(String... path) {
        return null;
    }

    @Nullable
    @Override
    public IoSupplier<InputStream> getResource(PackType type, ResourceLocation at) {
        if (type != PackType.CLIENT_RESOURCES || !NdiDisplays.MODID.equals(at.getNamespace()) || !shrinks(at.getPath())) {
            return null;
        }
        Path file = file(at.getPath());
        return file == null ? null : () -> shrunk(file);
    }

    @Override
    public void listResources(PackType type, String namespace, String folder, ResourceOutput output) {
        if (type != PackType.CLIENT_RESOURCES || !NdiDisplays.MODID.equals(namespace)
                || ClientConfig.modelQuality().divisor <= 1) {
            return;
        }
        for (String ours : FOLDERS) {
            Path root = (ours + "/").startsWith(folder + "/") ? file(ours) : null;
            if (root == null) {
                continue;
            }
            try (Stream<Path> files = Files.list(root)) {
                files.forEach(file -> {
                    String path = ours + "/" + file.getFileName();
                    if (shrinks(path)) {
                        output.accept(new ResourceLocation(NdiDisplays.MODID, path), () -> shrunk(file));
                    }
                });
            } catch (IOException e) {
                com.mojang.logging.LogUtils.getLogger().warn("[ndidisplays] cannot list {}", ours, e);
            }
        }
    }

    @Override
    public Set<String> getNamespaces(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? Set.of(NdiDisplays.MODID) : Set.of();
    }

    @Override
    public void close() {
    }
}
