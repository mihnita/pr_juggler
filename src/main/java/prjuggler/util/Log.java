package prjuggler.util;

/** Minimal console logging to stderr, so stdout stays clean. */
public final class Log {
    private static volatile boolean verbose = false;

    private Log() {}

    public static void setVerbose(boolean v) {
        verbose = v;
    }

    public static void info(String fmt, Object... args) {
        System.err.println(String.format(fmt, args));
    }

    public static void debug(String fmt, Object... args) {
        if (verbose) {
            System.err.println("  " + String.format(fmt, args));
        }
    }

    public static void warn(String fmt, Object... args) {
        System.err.println("WARNING: " + String.format(fmt, args));
    }
}
