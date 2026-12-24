package dev.nano.ndidisplays.client.computer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import org.slf4j.Logger;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Pictures other players' games can show too. One on the web they fetch themselves; one from a disk they
 * cannot reach, so it goes along inside its address, made smaller where needed.
 */
final class SharedPictures {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int SMALL = 64 * 1024;
    private static final int BIG = 160 * 1024;

    /** Address on this disk to the one that can be shared; empty while it is being made or cannot be. */
    private static final Map<String, String> MADE = new LinkedHashMap<>();

    private SharedPictures() {
    }

    /** The address to give to others, or empty. Render thread only. */
    static String share(String url) {
        if (allowed(url)) {
            return url;
        }
        if (!url.toLowerCase(Locale.ROOT).startsWith("file:")) {
            return "";
        }
        String made = MADE.get(url);
        if (made == null) {
            if (MADE.size() > 64) {
                MADE.clear();
            }
            MADE.put(url, "");
            Util.ioPool().execute(() -> {
                try {
                    String inside = inside(OsPicture.fetch(url));
                    net.minecraft.client.Minecraft.getInstance().execute(() -> {
                        MADE.put(url, inside);
                        remember(inside, url);
                    });
                } catch (Exception e) {
                    LOGGER.warn("[ndidisplays] a picture on a computer cannot be shown to other players: {}", e.toString());
                }
            });
            return "";
        }
        return made;
    }

    /**
     * Whether an address may come from another player. Never one on this disk: whoever sends it would have
     * this game open the file, and perhaps put it on air.
     */
    static boolean allowed(String url) {
        String u = url.toLowerCase(Locale.ROOT);
        return u.startsWith("https://") || u.startsWith("http://") || u.startsWith("data:image/");
    }

    static String received(String url) {
        if (!allowed(url)) {
            return "";
        }
        if (url.startsWith("data:")) {
            // one of this player's own comes back: show the file itself, not the smaller copy
            String own = originals().get(name(url));
            if (own != null && exists(own)) {
                MADE.put(own, url);
                return own;
            }
        }
        return url;
    }

    // ------------------------------------------------------------------ this player's own

    /** What a copy was made from. Stays on this disk; nobody else learns where a file was. */
    private static Map<String, String> originals;

    private static Path list() {
        return net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get().resolve("ndidisplays/computers/shared-pictures.json");
    }

    private static Map<String, String> originals() {
        if (originals == null) {
            originals = new LinkedHashMap<>();
            try {
                if (Files.exists(list())) {
                    JsonParser.parseString(Files.readString(list())).getAsJsonObject().entrySet()
                            .forEach(e -> originals.put(e.getKey(), e.getValue().getAsString()));
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("[ndidisplays] the list of shared pictures cannot be read: {}", e.toString());
            }
        }
        return originals;
    }

    private static void remember(String inside, String url) {
        if (url.equals(originals().put(name(inside), url))) {
            return;
        }
        JsonObject all = new JsonObject();
        originals().forEach(all::addProperty);
        try {
            Files.createDirectories(list().getParent());
            Files.writeString(list(), all.toString());
        } catch (IOException e) {
            LOGGER.warn("[ndidisplays] the list of shared pictures cannot be saved: {}", e.toString());
        }
    }

    private static String name(String inside) {
        return java.util.UUID.nameUUIDFromBytes(inside.getBytes(StandardCharsets.US_ASCII)).toString();
    }

    private static boolean exists(String url) {
        try {
            return Files.exists(Path.of(URI.create(url)));
        } catch (RuntimeException notAPathHere) {
            return false;
        }
    }

    // ------------------------------------------------------------------ making a copy

    private static String inside(byte[] data) throws IOException {
        boolean png = data.length > 4 && (data[0] & 255) == 0x89 && data[1] == 'P';
        boolean jpeg = data.length > 4 && (data[0] & 255) == 0xFF && (data[1] & 255) == 0xD8;
        if (data.length <= SMALL && (png || jpeg)) {
            return "data:image/" + (png ? "png" : "jpeg") + ";base64," + Base64.getEncoder().encodeToString(data);
        }
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
        if (image == null) {
            throw new IOException("not a picture");
        }
        for (int most = 1280; ; most = most * 2 / 3) {
            byte[] made = jpeg(image, most);
            if (made.length <= BIG || most < 300) {
                return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(made);
            }
        }
    }

    private static byte[] jpeg(BufferedImage from, int most) throws IOException {
        double scale = Math.min(1, most / (double) Math.max(from.getWidth(), from.getHeight()));
        int w = Math.max(1, (int) Math.round(from.getWidth() * scale));
        int h = Math.max(1, (int) Math.round(from.getHeight() * scale));
        BufferedImage to = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = to.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(from, 0, 0, w, h, Color.BLACK, null);
        g.dispose();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam how = writer.getDefaultWriteParam();
            how.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            how.setCompressionQuality(0.8F);
            writer.write(null, new IIOImage(to, null, null), how);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
