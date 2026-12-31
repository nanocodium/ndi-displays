package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.client.ndi.NdiStream;
import dev.nano.ndidisplays.client.relay.RelayChoice;
import me.walkerknapp.devolay.DevolayFrameFourCCType;
import me.walkerknapp.devolay.DevolaySender;
import me.walkerknapp.devolay.DevolayVideoFrame;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** A source that is seen but arrives too slowly moves to the server relay, and nothing keeps pulling it. */
final class SlowSource {

    private SlowSource() {
    }

    static void run(Engine e) {
        decisions(e);
        if (!NdiManager.isAvailable()) {
            throw new Scenarios.Skip("no NDI runtime");
        }
        AtomicBoolean on = new AtomicBoolean(true);
        AtomicInteger fps = new AtomicInteger(30);
        AtomicInteger watching = new AtomicInteger();
        String name = "Slow Source " + System.nanoTime() % 1_000_000; // not another test's on this machine
        Thread sender = new Thread(() -> send(name, on, fps, watching), "testkit-slow-source");
        sender.setDaemon(true);
        sender.start();
        try {
            e.until("the direct picture", 40, () -> {
                NdiStream s = NdiManager.acquire(name);
                return s != null && !s.isRelayed() && s.hasFrame();
            });
            // A fast source stays direct.
            hold(e, name, 15);
            e.check(e.client(() -> !NdiManager.acquire(name).isRelayed()), "a fast source left direct reception");
            // The runtime counts more than one connection for one receiver, so compare with this.
            int one = watching.get();
            e.check(one > 0, "the source does not count its receiver");

            // As if the line had brought one picture a second: the relay has them all, so it stays there.
            e.client(() -> RelayChoice.tryRelay(name, 1, System.currentTimeMillis()));
            e.until("the picture through the relay", 20, () -> {
                NdiStream s = NdiManager.acquire(name);
                return s != null && s.isRelayed() && s.hasFrame();
            });
            hold(e, name, 14);
            e.check(e.client(() -> NdiManager.acquire(name).isRelayed()), "a faster relay was left again");
            // The uploader's receiver is the only one: the wall's own let go of the source.
            e.check(watching.get() <= one, "an abandoned receiver still pulls the video: " + watching.get()
                    + " connections, one receiver has " + one);

            // Nobody looks any more: nobody pulls it either.
            e.until("everyone let go of the source", 40, () -> watching.get() == 0);

            // A source that is slow by itself is tried on the relay, and comes back.
            e.client(RelayChoice::clear);
            fps.set(2);
            e.until("the slow source tried on the relay", 40, () -> {
                NdiStream s = NdiManager.acquire(name);
                return s != null && s.isRelayed();
            });
            e.until("the slow source direct again", 40, () -> {
                NdiStream s = NdiManager.acquire(name);
                return s != null && !s.isRelayed() && s.hasFrame();
            });
        } finally {
            on.set(false);
            e.client(RelayChoice::clear);
        }
    }

    private static void hold(Engine e, String name, int seconds) {
        for (int i = 0; i < seconds * 4; i++) {
            e.client(() -> NdiManager.acquire(name));
            Engine.sleep(250);
        }
    }

    /** The rules alone, on a made-up clock. */
    private static void decisions(Engine e) {
        String n = "testkit decision";
        RelayChoice.clear();
        long t = 0;
        for (long f = 0; t < 60_000; t += 1000, f += 30) {
            RelayChoice.direct(n, t, 1, f, 30);
        }
        e.check(!RelayChoice.prefersRelay(n), "a source at full rate goes to the relay");
        for (long f = 0; t < 72_000; t += 1000, f += 2) {
            RelayChoice.direct(n, t, 2, f, 30);
        }
        e.check(RelayChoice.prefersRelay(n), "2 of 30 fps stays direct");
        for (long f = 0; t < 90_000; t += 1000, f += 25) {
            RelayChoice.relayed(n, t, 3, f);
        }
        e.check(RelayChoice.prefersRelay(n), "a relay at 25 fps loses to 2 fps");

        RelayChoice.clear();
        for (long f = 0; t < 102_000; t += 1000, f += 5) {
            RelayChoice.direct(n, t, 4, f, 60);
        }
        for (long f = 0; t < 120_000; t += 1000, f += 5) {
            RelayChoice.relayed(n, t, 5, f);
        }
        e.check(!RelayChoice.prefersRelay(n), "a relay that is no faster is kept");
        for (long f = 0; t < 150_000; t += 1000, f += 5) {
            RelayChoice.direct(n, t, 6, f, 60);
        }
        e.check(!RelayChoice.prefersRelay(n), "the relay is tried again at once");
        for (long f = 0; t < 200_000; t += 1000, f += 5) {
            RelayChoice.direct(n, t, 7, f, 60);
        }
        e.check(RelayChoice.prefersRelay(n), "the relay is never tried again");

        RelayChoice.clear();
        for (; t < 212_000; t += 1000) {
            RelayChoice.direct(n, t, 8, 0, 0);
        }
        e.check(RelayChoice.prefersRelay(n), "a source that is seen but brings nothing stays direct");
        RelayChoice.clear();
    }

    /** Says 30 fps whatever {@code fps} it really sends, like a source at the end of a thin line. */
    private static void send(String name, AtomicBoolean on, AtomicInteger fps, AtomicInteger watching) {
        int w = 640;
        int h = 360;
        ByteBuffer pixels = ByteBuffer.allocateDirect(w * h * 4);
        try (DevolaySender sender = new DevolaySender(name); DevolayVideoFrame frame = new DevolayVideoFrame()) {
            frame.setResolution(w, h);
            frame.setFourCCType(DevolayFrameFourCCType.BGRX);
            frame.setLineStride(w * 4);
            frame.setFrameRate(30, 1);
            frame.setData(pixels);
            for (int i = 0; on.get(); i++) {
                for (int p = 0; p < w * h; p += 7) {
                    pixels.putInt(p * 4, i * 0x010307 + p);
                }
                sender.sendVideoFrame(frame);
                watching.set(sender.getConnectionCount(0));
                Engine.sleep(1000 / fps.get());
            }
        }
    }
}
