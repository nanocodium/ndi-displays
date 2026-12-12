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
            int[] size = e.client(() -> {
                NdiStream s = NdiManager.acquire(name);
                s.uploadIfNeeded();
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
        } catch (java.io.IOException ex) {
            throw new Engine.Failure("codec: " + ex);
        }
    }
}
