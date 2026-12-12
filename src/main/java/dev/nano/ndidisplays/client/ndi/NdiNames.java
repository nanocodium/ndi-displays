package dev.nano.ndidisplays.client.ndi;

/**
 * Makes a typed name safe to hand to the NDI runtime.
 *
 * Devolay passes names through JNI's "modified UTF-8", which encodes anything outside the Basic
 * Multilingual Plane (every emoji) as a surrogate pair. That is not valid UTF-8, and on Linux the
 * runtime passes it on to Avahi over D-Bus, where the assertion that rejects it aborts the process:
 * an emoji in a camera's name closed the game, with no crash report.
 */
public final class NdiNames {

    private NdiNames() {
    }

    /** The name as it is published, with unsafe characters left out; {@code fallback} if none remain. */
    public static String publishable(String name, String fallback) {
        String safe = safe(name);
        return safe.isBlank() ? fallback : safe;
    }

    /** Drops surrogates, control characters and the non-characters D-Bus also rejects. */
    public static String safe(String name) {
        if (name == null) {
            return "";
        }
        StringBuilder out = null;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean ok = !Character.isSurrogate(c) && !Character.isISOControl(c)
                    && c < '\uFFFE' && (c < '\uFDD0' || c > '\uFDEF');
            if (!ok && out == null) {
                out = new StringBuilder(name.length()).append(name, 0, i);
            } else if (ok && out != null) {
                out.append(c);
            }
        }
        return out == null ? name : out.toString().trim();
    }
}
