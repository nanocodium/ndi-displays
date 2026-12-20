package dev.nano.ndidisplays.client.computer;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;

/** A picture from the web or from disk, fetched in the background. */
final class OsPicture {

    private static final int MAX_BYTES = 32 * 1024 * 1024;

    final String url;
    private DynamicTexture texture;
    private int width;
    private int height;
    private String status = "Loading…";
    private boolean closed;

    OsPicture(String url) {
        this.url = url;
        Util.ioPool().execute(() -> {
            try {
                byte[] data = fetch(url);
                // PNG declares its size in the IHDR chunk: refuse huge images before decoding.
                if (data.length >= 24 && (data[0] & 0xFF) == 0x89 && data[1] == 'P') {
                    java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(data, 16, 8);
                    int w = b.getInt();
                    int h = b.getInt();
                    if (w <= 0 || h <= 0 || w > 8192 || h > 8192) {
                        status = "Could not load it: image is too large (" + w + "x" + h + ")";
                        return;
                    }
                }
                NativeImage image = NativeImage.read(new ByteArrayInputStream(data));
                Minecraft.getInstance().execute(() -> show(image));
            } catch (Exception e) {
                status = "Could not load it: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
        });
    }

    private static byte[] fetch(String url) throws IOException {
        if (url.startsWith("file:")) {
            return Files.readAllBytes(Path.of(URI.create(url)));
        }
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(10000);
        connection.setRequestProperty("User-Agent", "NDI-Displays-Computer");
        try (InputStream in = connection.getInputStream()) {
            byte[] bytes = in.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                throw new IOException("larger than 32 MB");
            }
            return bytes;
        }
    }

    private void show(NativeImage image) {
        if (closed) {
            image.close();
            return;
        }
        width = image.getWidth();
        height = image.getHeight();
        texture = new DynamicTexture(image);
        texture.setFilter(true, false);
        status = width + " × " + height;
    }

    boolean ready() {
        return texture != null;
    }

    int texture() {
        return texture == null ? 0 : texture.getId();
    }

    float aspect() {
        return width / (float) Math.max(1, height);
    }

    String status() {
        return status;
    }

    void close() {
        closed = true;
        if (texture != null) {
            texture.close();
            texture = null;
        }
    }
}
