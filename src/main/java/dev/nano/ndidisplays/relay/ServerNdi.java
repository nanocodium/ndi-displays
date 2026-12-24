package dev.nano.ndidisplays.relay;

import com.mojang.logging.LogUtils;
import dev.nano.ndidisplays.NdiRuntime;
import me.walkerknapp.devolay.Devolay;
import me.walkerknapp.devolay.DevolayAudioFrame;
import me.walkerknapp.devolay.DevolayFinder;
import me.walkerknapp.devolay.DevolayFrameType;
import me.walkerknapp.devolay.DevolayReceiver;
import me.walkerknapp.devolay.DevolaySource;
import me.walkerknapp.devolay.DevolayVideoFrame;
import org.slf4j.Logger;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The dedicated server's own NDI receiver, for a server that sits on the same LAN as the
 * sources (a venue box, a show-control PC). Every relayed source is received once here and
 * encoded once, however many players watch it.
 *
 * Same native hazards as the client's {@code NdiManager}: every finder call and every use of a
 * {@link DevolaySource} handle stays under one lock, because the finder frees the previous
 * poll's handles on the next poll; and receivers are never destroyed, because
 * {@code NDIlib_recv_destroy} is where the NDI 6 runtime crashes. Idle receivers go back to a
 * pool and are retargeted with {@code connect()} instead.
 */
final class ServerNdi {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Object SOURCE_LOCK = new Object();

    private static volatile boolean available;
    private static volatile List<String> sourceNames = List.of();
    private static DevolayFinder finder;
    private static boolean started;

    private record Pair(DevolayReceiver receiver, DevolayVideoFrame frame, DevolayAudioFrame sound) {
    }

    private static final Deque<Pair> IDLE = new ArrayDeque<>();
    private static final Map<String, Worker> WORKERS = new ConcurrentHashMap<>();

    private ServerNdi() {
    }

    static synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        try {
            NdiRuntime.load();
            finder = new DevolayFinder();
            available = true;
            Thread t = new Thread(ServerNdi::runFinder, "NDI-Relay-Finder");
            t.setDaemon(true);
            t.start();
            LOGGER.info("[ndidisplays] relay: server NDI receiver ready ({})", Devolay.getNDIVersion());
        } catch (Throwable t) {
            available = false;
            LOGGER.info("[ndidisplays] relay: no NDI runtime on this server ({}); sources will be"
                    + " relayed from players that share them", NdiRuntime.reason(t));
        }
    }

    static List<String> sourceNames() {
        return available ? sourceNames : List.of();
    }

    private static void runFinder() {
        while (true) {
            try {
                List<String> names;
                Thread.sleep(1000); // NDI keeps the list by itself: waiting for it would hold the lock
                synchronized (SOURCE_LOCK) {
                    DevolaySource[] found = finder.getCurrentSources();
                    names = new ArrayList<>(found.length);
                    for (DevolaySource src : found) {
                        names.add(src.getSourceName());
                    }
                }
                sourceNames = List.copyOf(names);
            } catch (InterruptedException e) {
                return;
            } catch (Throwable t) {
                LOGGER.warn("[ndidisplays] relay NDI finder error: {}", t.toString());
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    private static boolean connect(DevolayReceiver receiver, String name) {
        synchronized (SOURCE_LOCK) {
            for (DevolaySource src : finder.getCurrentSources()) {
                if (src.getSourceName().equals(name)) {
                    receiver.connect(src);
                    return true;
                }
            }
            return false;
        }
    }

    static void startFeed(String name) {
        if (!available) {
            return;
        }
        WORKERS.computeIfAbsent(name, Worker::new);
    }

    static void stopFeed(String name) {
        Worker worker = WORKERS.remove(name);
        if (worker != null) {
            worker.running = false;
        }
    }

    private static Pair borrow() {
        synchronized (IDLE) {
            Pair pair = IDLE.pollFirst();
            if (pair != null) {
                return pair;
            }
        }
        return new Pair(new DevolayReceiver(DevolayReceiver.ColorFormat.BGRX_BGRA,
                DevolayReceiver.RECEIVE_BANDWIDTH_HIGHEST, true, "ndidisplays-relay"),
                new DevolayVideoFrame(), new DevolayAudioFrame());
    }

    private static void giveBack(Pair pair) {
        // Disconnect first: a pooled receiver left connected keeps pulling the source's video.
        try {
            pair.receiver.connect(null);
        } catch (Throwable ignored) {
        }
        synchronized (IDLE) {
            IDLE.addLast(pair);
        }
    }

    /** One received source: capture, scale, encode, publish, at most at the configured rate. */
    private static final class Worker implements Runnable {

        private final String name;
        private final RelayEncoder encoder = new RelayEncoder();
        private final RelayAudioFeed sound;
        volatile boolean running = true;

        Worker(String name) {
            this.name = name;
            this.sound = new RelayAudioFeed(name);
            Thread t = new Thread(this, "NDI-Relay-" + name);
            t.setDaemon(true);
            t.start();
        }

        @Override
        public void run() {
            Pair pair;
            try {
                pair = borrow();
            } catch (Throwable t) {
                LOGGER.warn("[ndidisplays] relay could not open an NDI receiver for '{}': {}", name, t.toString());
                return;
            }
            boolean warned = false;
            try {
                while (running) {
                    if (!connect(pair.receiver, name)) {
                        Thread.sleep(1000);
                        continue;
                    }
                    long lastSent = 0L;
                    long lastVideo = System.currentTimeMillis();
                    while (running) {
                        DevolayFrameType type;
                        try {
                            type = pair.receiver.receiveCapture(pair.frame,
                                    RelayServer.hasListeners(name) ? pair.sound : null, null, 500);
                        } catch (IllegalArgumentException unknownFrameType) {
                            type = null; // NDI 6 control frames Devolay 2.1 cannot name
                        }
                        long now = System.currentTimeMillis();
                        if (type == DevolayFrameType.AUDIO) {
                            lastVideo = now;
                            RelayAudio.Mono mono = RelayAudio.mono(pair.sound);
                            if (mono != null && running && WORKERS.get(name) == this) {
                                sound.pass(mono, RelayServer::publishServerAudio);
                            }
                            continue;
                        }
                        if (type != DevolayFrameType.VIDEO) {
                            if (now - lastVideo > 10_000) {
                                break; // source gone: re-resolve it
                            }
                            continue;
                        }
                        lastVideo = now;
                        long interval = 1000L / Math.max(1, RelayConfig.fps());
                        if (now - lastSent < interval - 2 || !RelayServer.hasViewers(name)) {
                            continue;
                        }
                        lastSent = now;
                        try {
                            byte[] jpeg = encode(pair.frame);
                            if (jpeg != null) {
                                if (running && WORKERS.get(name) == this) {
                                    RelayServer.publishServerFrame(name, jpeg);
                                }
                            }
                        } catch (Throwable t) {
                            if (!warned) {
                                warned = true;
                                LOGGER.warn("[ndidisplays] relay could not encode '{}': {}", name, t.toString());
                            }
                        }
                    }
                }
            } catch (InterruptedException ignored) {
                // stopping
            } catch (Throwable t) {
                LOGGER.warn("[ndidisplays] relay NDI feed '{}' faulted: {}", name, t.toString());
            } finally {
                giveBack(pair);
            }
        }

        private byte[] encode(DevolayVideoFrame frame) throws java.io.IOException {
            ByteBuffer data = frame.getData();
            int w = frame.getXResolution();
            int h = frame.getYResolution();
            int stride = frame.getLineStride();
            if (data == null || w <= 0 || h <= 0 || stride < w * 4
                    || data.capacity() < (long) stride * h) {
                return null;
            }
            return encoder.encode(data, w, h, stride, RelayConfig.maxWidth(), RelayConfig.quality(),
                    RelayServer.budgetFor(name));
        }
    }
}
