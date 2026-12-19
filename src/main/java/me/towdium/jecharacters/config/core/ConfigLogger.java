package me.towdium.jecharacters.config.core;

/**
 * Zero-dependency logger facade so {@code jech-config-core} works across every Java/Minecraft
 * runtime without coupling to a specific Log4j or SLF4J version.
 */
public interface ConfigLogger {

    void info(String message);

    void warn(String message);

    void warn(String message, Throwable error);

    void error(String message, Throwable error);

    final class Holder {
        private static volatile ConfigLogger delegate = STDERR;

        private Holder() {
        }

        public static void set(ConfigLogger logger) {
            delegate = logger != null ? logger : STDERR;
        }

        public static ConfigLogger get() {
            return delegate;
        }
    }

    ConfigLogger STDERR = new ConfigLogger() {
        @Override
        public void info(String message) {
            // Silent by default in headless/test mode unless explicitly overridden
        }

        @Override
        public void warn(String message) {
            System.err.println("[JECH Config WARN] " + message);
        }

        @Override
        public void warn(String message, Throwable error) {
            System.err.println("[JECH Config WARN] " + message + (error != null ? ": " + error.getMessage() : ""));
        }

        @Override
        public void error(String message, Throwable error) {
            System.err.println("[JECH Config ERROR] " + message);
            if (error != null) {
                error.printStackTrace(System.err);
            }
        }
    };
}
