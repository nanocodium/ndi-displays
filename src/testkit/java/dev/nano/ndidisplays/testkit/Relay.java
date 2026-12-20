package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.ClientConfig;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.client.ndi.NdiStream;
import dev.nano.ndidisplays.relay.RelayCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.nio.ByteBuffer;
import java.util.List;

/** The server relay: a camera's picture goes up to the Minecraft server and comes back to a screen. */
final class Relay {

    private Relay() {
    }

    static void run(Engine e) {
        codec(e);
        List<String> names = List.of("PC (MC Cam 1,-60,10)", "PC (MC Cam 1,-60,1)");
        e.check(NdiManager.match(names, "MC Cam 1,-60,1") == 1, "a relayed name finds a longer one");
        if (!NdiManager.isAvailable()) {
            throw new Scenarios.Skip("no NDI runtime");
        }
        Scenarios.home(e);
        BlockPos at = Scenarios.STAGE.offset(0, 0, 2);
        String name = "MC Cam " + at.getX() + "," + at.getY() + "," + at.getZ();
        try {
            e.server(() -> Scenarios.level(e).setBlock(at, NdiDisplays.BROADCAST_CAMERA.get().defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), 3));
            e.client(() -> ClientConfig.RELAY_MODE.set(ClientConfig.RelayMode.ALWAYS));
            e.until("the picture through the server", 40, () -> {
                NdiStream s = NdiManager.acquire(name);
                return s != null && s.isRelayed() && s.hasFrame();
            });
            e.until("the relayed picture on the GPU", 10, () -> {
                NdiStream s = NdiManager.acquire(name);
                s.uploadIfNeeded();
                return s.getTextureId() != 0;
            });
            int[] size = e.client(() -> {
                NdiStream s = NdiManager.acquire(name);
                return new int[]{s.getVideoWidth(), s.getVideoHeight()};
            });
            e.check(size[0] == 960 && size[1] == 540, "relayed size " + size[0] + "x" + size[1]);
            e.client(() -> ClientConfig.RELAY_MODE.set(ClientConfig.RelayMode.AUTO));
            e.until("the direct picture again", 20, () -> {
                NdiStream s = NdiManager.acquire(name);
                return s != null && !s.isRelayed() && s.hasFrame();
            });
        } finally {
            e.client(() -> ClientConfig.RELAY_MODE.set(ClientConfig.RelayMode.AUTO));
            Scenarios.home(e);
        }
    }

    private static void codec(Engine e) {
        try {
            ByteBuffer red = ByteBuffer.allocate(64 * 32 * 4);
            while (red.hasRemaining()) {
                red.put((byte) 0).put((byte) 0).put((byte) 255).put((byte) 255);
            }
            red.flip();
            byte[] jpeg = RelayCodec.encodeJpeg(RelayCodec.scaleBgra(red, 64, 32, 256, 32, 16), 32, 16, 0.8F);
            RelayCodec.Decoded back = RelayCodec.decodeJpeg(jpeg);
            e.check(back != null && back.width() == 32 && back.height() == 16, "the picture changed size");
            e.check((back.bgra()[2] & 255) > 230 && (back.bgra()[0] & 255) < 25, "red does not stay red");
            // The same file claiming 65000 x 65000 pixels: must be refused before it is unpacked.
            for (int i = 0; i < jpeg.length - 9; i++) {
                if ((jpeg[i] & 255) == 0xFF && (jpeg[i + 1] & 255) == 0xC0) {
                    jpeg[i + 5] = jpeg[i + 7] = (byte) 0xFD;
                    break;
                }
            }
            e.check(RelayCodec.decodeJpeg(jpeg) == null, "a giant picture is unpacked");
            encoder(e);
            pacing(e);
        } catch (java.io.IOException ex) {
            throw new Engine.Failure("codec: " + ex);
        }
    }

    /**
     * Pacing and frame budget over modelled links: a fast one keeps full quality, a home upload
     * keeps the frame rate at a smaller picture with no backlog, and even a very thin one never
     * builds up seconds of delay (the old relay did: one frame now and then, seconds late).
     */
    private static void pacing(Engine e) {
        var lan = RelayLinkModel.run(200e6 / 8, 2, 85_000, 30);
        e.check(lan.fps() > 29 && lan.lastBudget() >= 85_000, "fast link lost quality or frames: " + lan);
        var home = RelayLinkModel.run(10e6 / 8, 80, 85_000, 30);
        e.check(home.fps() > 27 && home.worstDelayMs() < 400, "10 Mbit link: " + home);
        var thin = RelayLinkModel.run(1.5e6 / 8, 200, 85_000, 30);
        e.check(thin.fps() > 15 && thin.worstDelayMs() < 800, "1.5 Mbit link: " + thin);
        Testkit.LOG.info("[testkit] relay pacing: LAN {} fps; 10 Mbit {} fps, worst {} ms; 1.5 Mbit {} fps, worst {} ms",
                lan.fps(), home.fps(), home.worstDelayMs(), thin.fps(), thin.worstDelayMs());
    }

    /** A still picture goes out now and then, a changed one at once; and how fast both are. */
    private static void encoder(Engine e) throws java.io.IOException {
        int w = 1920;
        int h = 1080;
        java.util.Random random = new java.util.Random(3);
        ByteBuffer picture = org.lwjgl.system.MemoryUtil.memAlloc(w * h * 4);
        try {
            for (int i = 0; i < w * h; i++) {
                picture.putInt(i * 4, (i % w / 8) * 0x010201 + random.nextInt(8));
            }
            var encoder = new dev.nano.ndidisplays.relay.RelayEncoder();
            e.check(encoder.encode(picture, w, h, w * 4, 960, 0.72F) != null, "the first picture is not sent");
            e.check(encoder.encode(picture, w, h, w * 4, 960, 0.72F) == null, "a still picture is sent again at once");
            picture.putInt(0, 0xFFFFFF);
            byte[] changed = encoder.encode(picture, w, h, w * 4, 960, 0.72F);
            e.check(changed != null, "a changed picture is not sent");
            Engine.sleep(600);
            byte[] again = encoder.encode(picture, w, h, w * 4, 960, 0.72F);
            e.check(java.util.Arrays.equals(changed, again), "a still picture is not repeated for new viewers");
            int sent = 0;
            long from = System.nanoTime();
            for (int i = 0; i < 90; i++) {
                sent += encoder.encode(picture, w, h, w * 4, 960, 0.72F) == null ? 0 : 1;
            }
            double still = (System.nanoTime() - from) / 90e6;
            from = System.nanoTime();
            for (int i = 0; i < 90; i++) {
                RelayCodec.encodeJpeg(RelayCodec.scaleBgra(picture, w, h, w * 4, 960, 540), 960, 540, 0.72F);
            }
            double moving = (System.nanoTime() - from) / 90e6;
            Testkit.LOG.info("[testkit] load: relay frame {} KB; still {} ms ({} of 90 sent), always sending {} ms",
                    changed.length / 1024, still, sent, moving);
        } finally {
            org.lwjgl.system.MemoryUtil.memFree(picture);
        }
    }
}
