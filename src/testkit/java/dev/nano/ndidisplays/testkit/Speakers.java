package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.ClientConfig;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.ProjectorBlock;
import dev.nano.ndidisplays.block.ProjectorBlockEntity;
import dev.nano.ndidisplays.client.ProjectorSpeakers;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.client.ndi.NdiStream;
import dev.nano.ndidisplays.relay.RelayAudio;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A tone sent over NDI, heard out of projectors. Start the game with ALSOFT_DRIVERS=wave to keep what
 * was played; the times of each step are logged.
 */
final class Speakers {

    private Speakers() {
    }

    static void projector(Engine e) {
        ready();
        Scenarios.home(e);
        AtomicBoolean on = new AtomicBoolean(true);
        String source = tone(on, new AtomicBoolean(true));
        BlockPos a = Scenarios.HOME.offset(0, 2, 4);
        BlockPos b = Scenarios.HOME.offset(3, 2, 4);
        try {
            volumeUp(e);
            put(e, a, source, 0, true);
            e.ticks(140);
            expect(e, "one projector", 1);
            e.ticks(200);
            expect(e, "one projector, 10 s on", 1);
            put(e, b, source, 0, true);
            e.ticks(40);
            expect(e, "two on one source play it once", 1);
            put(e, b, source, 0, false);
            e.ticks(20);
            expect(e, "one switched off", 1);
            put(e, a, source, 1, true);
            e.ticks(20);
            expect(e, "test pattern", 0);
            put(e, a, source, 0, true);
            e.ticks(40);
            expect(e, "back to the source", 1);
            e.client(() -> ClientConfig.PROJECTOR_SOUND.set(false));
            e.ticks(20);
            expect(e, "off for this player", 0);
            e.client(() -> ClientConfig.PROJECTOR_SOUND.set(true));
            e.ticks(40);
            expect(e, "on again", 1);
            // from ever further off, then with it on the left and on the right: see the recording
            for (int[] step : new int[][]{{4, 0}, {12, 0}, {24, 0}, {36, 0}, {44, 0}, {52, 0}, {8, -90}, {8, 90}}) {
                e.server(() -> {
                    var p = Scenarios.player(e);
                    p.getAbilities().mayfly = true;
                    p.getAbilities().flying = true;
                    p.onUpdateAbilities();
                    p.teleportTo(Scenarios.level(e), a.getX() + 0.5, a.getY() - 1.0, a.getZ() + 0.5 - step[0], step[1], 0);
                });
                e.ticks(40);
                expect(e, step[0] + " blocks off, turned " + step[1], step[0] < 48 ? 1 : 0);
            }
            e.server(() -> Scenarios.level(e).removeBlock(a, false));
            e.ticks(20);
            expect(e, "taken away", 0);
        } finally {
            on.set(false);
            e.client(() -> {
                ClientConfig.PROJECTOR_SOUND.set(true);
                e.mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
            });
        }
    }

    private static void ready() {
        if (!NdiManager.isAvailable()) {
            throw new Scenarios.Skip("no NDI runtime");
        }
        String driver = System.getenv("ALSOFT_DRIVERS");
        if (!"wave".equals(driver) && !"null".equals(driver)) {
            throw new Scenarios.Skip("would be heard: set ALSOFT_DRIVERS to wave or null");
        }
    }

    private static void volumeUp(Engine e) {
        e.client(() -> {
            for (SoundSource s : SoundSource.values()) {
                e.mc.options.getSoundSourceOptionInstance(s)
                        .set(s == SoundSource.MASTER || s == SoundSource.RECORDS ? 1.0 : 0.0);
            }
        });
    }

    /** The same through the server, which sends sound only while there is some and somebody to hear it. */
    static void relay(Engine e) {
        float[] wave = new float[9601];
        for (int i = 0; i < wave.length; i++) {
            wave[i] = (float) (0.3 * Math.sin(i * 0.0576) + 0.1 * Math.sin(i * 0.41));
        }
        var encoder = new RelayAudio.Encoder();
        double noise = 0, signal = 0;
        for (int from = 0; from < wave.length; from += 1601) {
            int n = Math.min(1601, wave.length - from);
            float[] back = RelayAudio.decode(encoder.encode(wave, from, n));
            e.check(back != null && back.length == n, "a block of sound changed length");
            for (int i = 0; i < n; i++) {
                noise += Math.pow(back[i] - wave[from + i], 2);
                signal += Math.pow(wave[from + i], 2);
            }
        }
        double db = 10 * Math.log10(signal / noise);
        Testkit.LOG.info("[testkit] relayed sound: {} dB over its noise", db);
        e.check(db > 30, "relayed sound is noisy: " + db + " dB");
        e.check(RelayAudio.decode(new byte[]{0, 0, 120, 0, 1}) == null, "a broken block of sound is played");

        ready();
        Scenarios.home(e);
        AtomicBoolean on = new AtomicBoolean(true);
        AtomicBoolean loud = new AtomicBoolean(true);
        String source = tone(on, loud);
        BlockPos at = Scenarios.HOME.offset(0, 2, 4);
        try {
            volumeUp(e);
            e.client(() -> ClientConfig.RELAY_MODE.set(ClientConfig.RelayMode.ALWAYS));
            put(e, at, source, 0, true);
            e.until("sound through the server", 25, () -> ProjectorSpeakers.playing() == 1
                    && NdiManager.acquire(source).isRelayed());
            e.ticks(200);
            expect(e, "relayed, 10 s on", 1);
            loud.set(false);
            e.ticks(80);
            expect(e, "relayed, the source silent", 0);
            loud.set(true);
            e.ticks(40);
            expect(e, "relayed, sound again", 1);
            put(e, at, source, 0, false);
            e.ticks(100);
            expect(e, "relayed, speaker off", 0);
            boolean sent = e.client(() -> {
                NdiStream s = NdiManager.acquire(source);
                return s.isListenedTo() || s.heardWithin(1_000);
            });
            e.check(!sent, "sound is still sent with nobody to hear it");
        } finally {
            on.set(false);
            e.client(() -> {
                ClientConfig.RELAY_MODE.set(ClientConfig.RelayMode.AUTO);
                e.mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
            });
            Scenarios.home(e);
        }
    }

    private static void expect(Engine e, String what, int count) {
        int now = e.client(ProjectorSpeakers::playing);
        System.out.println("[speakers] " + what + ": " + now);
        if (now != count) {
            e.problem(what + ": " + now + " playing, not " + count);
        }
    }

    private static void put(Engine e, BlockPos at, String source, int pattern, boolean speaker) {
        e.server(() -> {
            if (!(Scenarios.level(e).getBlockEntity(at) instanceof ProjectorBlockEntity)) {
                Scenarios.level(e).setBlock(at, NdiDisplays.PROJECTOR.get().defaultBlockState()
                        .setValue(ProjectorBlock.FACING, Direction.SOUTH), 3);
            }
            var be = (ProjectorBlockEntity) Scenarios.level(e).getBlockEntity(at);
            be.applyConfig(source, pattern, 0, 0, 24, 16F / 9F, 1, 10, 0, 0, 0, 0, 1, 0, true, false);
            be.setSpeaker(speaker, 1.0F);
            Scenarios.level(e).sendBlockUpdated(at, be.getBlockState(), be.getBlockState(), 3);
        });
    }

    /** 440 Hz on both channels, and no picture at all. */
    private static String tone(AtomicBoolean on, AtomicBoolean loud) {
        String source = "Testkit Tone " + ProcessHandle.current().pid() + " " + System.nanoTime() % 100000;
        Thread pump = new Thread(() -> {
            int n = 1600;
            ByteBuffer data = ByteBuffer.allocateDirect(n * 2 * 4).order(ByteOrder.nativeOrder());
            long t = 0;
            long start = System.nanoTime();
            try (var sender = new me.walkerknapp.devolay.DevolaySender(source, null, false, false);
                 var frame = new me.walkerknapp.devolay.DevolayAudioFrame()) {
                while (on.get()) {
                    for (int i = 0; i < n; i++, t++) {
                        float s = !loud.get() ? 0.0F : (float) (0.4 * Math.sin(2 * Math.PI * 440 * t / 48000.0));
                        data.putFloat(i * 4, s).putFloat((n + i) * 4, s);
                    }
                    frame.setSampleRate(48000);
                    frame.setChannels(2);
                    frame.setSamples(n);
                    frame.setChannelStride(n * 4);
                    frame.setData(data);
                    sender.sendAudioFrame(frame);
                    long wait = start + t * 1_000_000_000L / 48000 - System.nanoTime();
                    if (wait > 0) {
                        Engine.sleep(wait / 1_000_000);
                    }
                }
            }
        }, "testkit-tone");
        pump.setDaemon(true);
        pump.start();
        return source;
    }
}
