package dev.nano.ndidisplays.testkit;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraftforge.fml.ModList;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Consumer;

/** What the client and the server engine share: catching logged errors, and writing the report. */
final class LogWatch {

    private LogWatch() {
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

    /** Any error the mod logs, or that is logged with the mod in its stack trace, goes to {@code problems}. */
    static void start(Consumer<String> problems) {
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
                    problems.accept("exception logged: " + text.lines().findFirst().orElse("") + " | " + trace(thrown));
                } else if (ours && event.getLevel().isMoreSpecificThan(Level.ERROR)) {
                    problems.accept("error logged: " + text);
                } else if (ours && text.matches("(?s).*(failed|could not|cannot).*")
                        && !text.contains("NDI")) {
                    problems.accept("warning logged: " + text);
                }
            }
        };
        appender.start();
        ((org.apache.logging.log4j.core.Logger) LogManager.getRootLogger()).addAppender(appender);
    }

    /** {@code results}: scenario name to status, milliseconds and details. */
    static void report(Path file, boolean complete, long seed, Map<String, String[]> results) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("complete", complete);
        root.addProperty("seed", seed);
        JsonArray mods = new JsonArray();
        ModList.get().getMods().forEach(m -> mods.add(m.getModId() + " " + m.getVersion()));
        root.add("mods", mods);
        JsonArray list = new JsonArray();
        results.forEach((name, r) -> {
            JsonObject o = new JsonObject();
            o.addProperty("name", name);
            o.addProperty("status", r[0]);
            o.addProperty("ms", Long.parseLong(r[1]));
            o.addProperty("details", r[2]);
            list.add(o);
        });
        root.add("scenarios", list);
        Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(root));
    }
}
