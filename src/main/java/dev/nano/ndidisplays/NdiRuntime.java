package dev.nano.ndidisplays;

import com.mojang.logging.LogUtils;
import com.sun.jna.Function;
import com.sun.jna.WString;
import me.walkerknapp.devolay.Devolay;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Loads Devolay, after making sure it can find the NDI runtime.
 *
 * <p>On Windows, Devolay looks in exactly one place: the folder named by {@code NDI_RUNTIME_DIR_V5}.
 * NDI 6 names its folder in {@code NDI_RUNTIME_DIR_V6}, so a PC with only NDI 6 looked as if it had
 * no NDI at all. The variable is also missing when NDI was installed while the launcher was open.
 */
public final class NdiRuntime {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String LIBRARY = "Processing.NDI.Lib.x64.dll";
    private static final String DEVOLAY_VARIABLE = "NDI_RUNTIME_DIR_V5";
    private static final String[] INSTALL_FOLDERS = {
            "NDI/NDI 6 Runtime/v6", "NDI/NDI 6 Tools/Runtime", "NDI/NDI 6 SDK/Bin/x64",
            "NDI/NDI 5 Runtime/v5", "NDI/NDI 5 Tools/Runtime", "NDI/NDI 5 SDK/Bin/x64",
    };

    private NdiRuntime() {
    }

    /** Throws whatever Devolay throws when the runtime is missing or does not load. */
    public static synchronized void load() {
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            pointDevolayAtRuntime();
        }
        Devolay.loadLibraries();
    }

    /** The innermost reason: Devolay fails in a static initialiser, whose own message is empty. */
    public static String reason(Throwable failure) {
        Throwable cause = failure;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause.toString();
    }

    private static void pointDevolayAtRuntime() {
        Set<String> folders = new LinkedHashSet<>();
        // The variable Devolay reads comes first, so a setup that already works stays as it is.
        add(folders, System.getenv(DEVOLAY_VARIABLE), "");
        add(folders, System.getenv("NDI_RUNTIME_DIR_V6"), "");
        for (String installed : INSTALL_FOLDERS) {
            add(folders, System.getenv("ProgramFiles"), installed);
        }
        for (String folder : folders) {
            if (!Files.isRegularFile(Path.of(folder, LIBRARY))) {
                continue;
            }
            if (!folder.equals(System.getenv(DEVOLAY_VARIABLE))) {
                try {
                    // Devolay reads the C runtime's own copy of the environment, which only the
                    // same C runtime can change. This lasts until the game closes.
                    Function.getFunction("msvcrt", "_wputenv")
                            .invokeInt(new Object[]{new WString(DEVOLAY_VARIABLE + "=" + folder)});
                } catch (Throwable t) {
                    LOGGER.warn("[ndidisplays] Could not point Devolay at {}: {}", folder, t.toString());
                }
            }
            LOGGER.info("[ndidisplays] NDI runtime found in {}", folder);
            return;
        }
        LOGGER.warn("[ndidisplays] {} is in none of these folders: {}", LIBRARY, folders);
    }

    private static void add(Set<String> folders, String base, String child) {
        if (base == null || base.isBlank()) {
            return;
        }
        try {
            folders.add(Path.of(base, child).toString());
        } catch (InvalidPathException ignored) {
            // A mangled variable is the same as a missing one.
        }
    }
}
