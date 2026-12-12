package dev.nano.ndidisplays.testkit;

import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Runs scenarios as straight-line code on a worker thread. Each step hops to the thread it needs
 * ({@link #client}, {@link #server}, {@link #atFrameStart}) and waits for the result, so a test
 * reads top to bottom instead of as a tick-driven state machine.
 *
 * <p>Any ERROR logged with the mod in its stack trace fails the scenario that was running, which
 * is how exceptions the mod or Forge swallows are still caught. The report is rewritten after
 * every scenario: if the game crashes, the last one marked RUNNING is the culprit.
 */
final class Engine {
    interface Body {
        void run(Engine e) throws Exception;
    }

    record Scenario(String name, Body body) {
    }

    static final class Failure extends RuntimeException {
        Failure(String message) {
            super(message);
        }
    }

    private static final long STEP_TIMEOUT_SECONDS = 90;
    private static final Path OUT = Path.of("testkit");

    final long seed = Long.getLong("ndidisplays.testkit.seed", 20261212L);
    final int rounds = Math.max(1, Integer.getInteger("ndidisplays.testkit.rounds", 1));
    final Minecraft mc = Minecraft.getInstance();

    private final AtomicLong frames = new AtomicLong();
    private final AtomicLong ticks = new AtomicLong();
    private final Queue<Runnable> frameStart = new ConcurrentLinkedQueue<>();
    private final Queue<Runnable> frameEnd = new ConcurrentLinkedQueue<>();
    private final Queue<String> problems = new ConcurrentLinkedQueue<>();
    private final Map<String, String[]> results = new LinkedHashMap<>();

    static void start() {
        Engine engine = new Engine();
        // before the camera rigs film into the same target
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false,
                TickEvent.RenderTickEvent.class, engine::onFrame);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false,
                TickEvent.ClientTickEvent.class, engine::onTick);
        engine.watchLog();
        Thread thread = new Thread(engine::main, "ndi-testkit");
        thread.setDaemon(true);
        thread.start();
    }

    private void onFrame(TickEvent.RenderTickEvent event) {
        boolean start = event.phase == TickEvent.Phase.START;
        Queue<Runnable> queue = start ? frameStart : frameEnd;
        // Only what was queued before this frame: a job may queue its own successor.
        for (int n = queue.size(); n > 0; n--) {
            queue.remove().run();
        }
        if (!start) {
            frames.incrementAndGet();
        }
    }

    private void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            ticks.incrementAndGet();
        }
    }

    // ------------------------------------------------------------------ steps

    <T> T client(Callable<T> job) {
        return await(CompletableFuture.supplyAsync(() -> call(job), mc));
    }

    void client(Runnable job) {
        client(() -> {
            job.run();
            return null;
        });
    }

    <T> T server(Callable<T> job) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) {
            throw new Failure("no integrated server");
        }
        return await(CompletableFuture.supplyAsync(() -> call(job), server));
    }

    void server(Runnable job) {
        server(() -> {
            job.run();
            return null;
        });
    }

    /** Runs where camera captures run: after every other mod's start-of-frame work. */
    <T> T atFrameStart(Callable<T> job) {
        return onQueue(frameStart, job);
    }

    /** Runs with the player's finished frame in the main render target. */
    <T> T atFrameEnd(Callable<T> job) {
        return onQueue(frameEnd, job);
    }

    private <T> T onQueue(Queue<Runnable> queue, Callable<T> job) {
        CompletableFuture<T> result = new CompletableFuture<>();
        queue.add(() -> {
            try {
                result.complete(job.call());
            } catch (Throwable t) {
                result.completeExceptionally(t);
            }
        });
        return await(result);
    }

    void frames(int n) {
        waitFor(frames, n, "frames");
    }

    void ticks(int n) {
        waitFor(ticks, n, "ticks");
    }

    private void waitFor(AtomicLong counter, int n, String what) {
        long target = counter.get() + n;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(STEP_TIMEOUT_SECONDS);
        while (counter.get() < target) {
            if (System.nanoTime() > deadline) {
                throw new Failure("game stalled: " + what + " stopped advancing");
            }
            sleep(2);
        }
    }

    void until(String what, int seconds, Callable<Boolean> condition) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (!client(condition)) {
            if (System.nanoTime() > deadline) {
                throw new Failure("timed out waiting for " + what);
            }
            sleep(50);
        }
    }

    static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static <T> T call(Callable<T> job) {
        try {
            return job.call();
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static <T> T await(CompletableFuture<T> future) {
        try {
            return future.get(STEP_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException r) {
                throw r;
            }
            throw new IllegalStateException(cause);
        } catch (java.util.concurrent.TimeoutException e) {
            throw new Failure("step timed out: the game thread is stuck");
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ verdicts

    /** Records a failure and carries on, so one scenario can report everything it finds. */
    void problem(String message) {
        if (problems.size() < 60) {
            problems.add(message);
        }
        Testkit.LOG.info("[testkit] problem: {}", message);
    }

    void check(boolean ok, String message) {
        if (!ok) {
            problem(message);
        }
    }

    static Path artifact(String name) throws IOException {
        Files.createDirectories(OUT);
        return OUT.resolve(name);
    }

    static String trace(Throwable t) {
        StringBuilder out = new StringBuilder(String.valueOf(t));
        int shown = 0;
        for (StackTraceElement frame : t.getStackTrace()) {
            if (frame.getClassName().startsWith("dev.nano.ndidisplays") || shown < 2) {
                out.append(" <- ").append(frame.getClassName().replaceFirst(".*\\.", "")).append('.')
                        .append(frame.getMethodName()).append(':').append(frame.getLineNumber());
                if (++shown >= 6) {
                    break;
                }
            }
        }
        if (t.getCause() != null && t.getCause() != t) {
            out.append(" | caused by ").append(trace(t.getCause()));
        }
        return out.toString();
    }

    private static boolean mentionsMod(Throwable t) {
        for (; t != null; t = t.getCause() == t ? null : t.getCause()) {
            for (StackTraceElement frame : t.getStackTrace()) {
                if (frame.getClassName().startsWith("dev.nano.ndidisplays")
                        && !frame.getClassName().startsWith("dev.nano.ndidisplays.testkit")) {
                    return true;
                }
            }
        }
        return false;
    }

    private void watchLog() {
        AbstractAppender appender = new AbstractAppender("ndi-testkit", null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                if (!event.getLevel().isMoreSpecificThan(Level.WARN)
                        || event.getLoggerName().contains("testkit")) {
                    return;
                }
                Throwable thrown = event.getThrown();
                String text = event.getMessage().getFormattedMessage();
                boolean ours = event.getLoggerName().startsWith("dev.nano.ndidisplays");
                if (thrown != null && mentionsMod(thrown)) {
                    problems.add("exception logged: " + text.lines().findFirst().orElse("") + " | " + trace(thrown));
                } else if (ours && event.getLevel().isMoreSpecificThan(Level.ERROR)) {
                    problems.add("error logged: " + text);
                } else if (ours && text.matches("(?s).*(failed|could not|cannot).*")
                        && !text.contains("NDI")) {
                    problems.add("warning logged: " + text);
                }
            }
        };
        appender.start();
        ((org.apache.logging.log4j.core.Logger) LogManager.getRootLogger()).addAppender(appender);
    }

    // ------------------------------------------------------------------ main

    private void main() {
        int failed = 0;
        try {
            sleep(3000);
            until("the title screen", 240, () -> mc.getOverlay() == null && mc.screen != null);
            List<Scenario> all = new ArrayList<>();
            Scenarios.register(all);
            String only = System.getProperty("ndidisplays.testkit.only", "");
            for (Scenario scenario : all) {
                if (!scenario.name().equals("world") && !only.isBlank()
                        && java.util.Arrays.stream(only.split(",")).noneMatch(p -> scenario.name().startsWith(p.trim()))) {
                    continue;
                }
                if (!runOne(scenario)) {
                    failed++;
                    if (scenario.name().equals("world")) {
                        break;
                    }
                }
            }
            report(true);
        } catch (Throwable t) {
            failed++;
            Testkit.LOG.error("[testkit] engine died", t);
        }
        Testkit.LOG.info("[testkit] finished, {} scenario(s) failed", failed);
        mc.execute(mc::stop);
    }

    private boolean runOne(Scenario scenario) throws IOException {
        Testkit.LOG.info("[testkit] >>> {}", scenario.name());
        problems.clear();
        results.put(scenario.name(), new String[]{"RUNNING", "0", ""});
        report(false);
        long t0 = System.nanoTime();
        String status;
        try {
            scenario.body().run(this);
            status = problems.isEmpty() ? "PASS" : "FAIL";
        } catch (Scenarios.Skip skip) {
            problems.add(skip.getMessage());
            status = "SKIP";
        } catch (Throwable t) {
            problems.add(trace(t));
            status = "FAIL";
        }
        String details = String.join("\n", new java.util.LinkedHashSet<>(problems));
        results.put(scenario.name(), new String[]{status,
                String.valueOf((System.nanoTime() - t0) / 1_000_000L), details});
        Testkit.LOG.info("[testkit] <<< {} {}", scenario.name(), status);
        report(false);
        return !status.equals("FAIL");
    }

    private void report(boolean complete) throws IOException {
        com.google.gson.JsonObject root = new com.google.gson.JsonObject();
        root.addProperty("complete", complete);
        root.addProperty("seed", seed);
        com.google.gson.JsonArray mods = new com.google.gson.JsonArray();
        net.minecraftforge.fml.ModList.get().getMods().forEach(m -> mods.add(m.getModId() + " " + m.getVersion()));
        root.add("mods", mods);
        com.google.gson.JsonArray list = new com.google.gson.JsonArray();
        results.forEach((name, r) -> {
            com.google.gson.JsonObject o = new com.google.gson.JsonObject();
            o.addProperty("name", name);
            o.addProperty("status", r[0]);
            o.addProperty("ms", Long.parseLong(r[1]));
            o.addProperty("details", r[2]);
            list.add(o);
        });
        root.add("scenarios", list);
        Files.writeString(artifact("report.json"),
                new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(root));
    }
}
