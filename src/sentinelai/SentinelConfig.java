package sentinelai;

/**
 * Runtime configuration loaded from environment variables with safe local defaults.
 */
public final class SentinelConfig {

    private SentinelConfig() {}

    public static String streamUrl() {
        return env("SENTINEL_STREAM_URL", env("STREAM_URL", "http://192.168.4.1/stream"));
    }

    public static int connectTimeoutMs() {
        return envInt("SENTINEL_CONNECT_TIMEOUT_MS", 3000);
    }

    public static int readTimeoutMs() {
        return envInt("SENTINEL_READ_TIMEOUT_MS", 6000);
    }

    public static int maxFrameBytes() {
        return envInt("SENTINEL_MAX_FRAME_BYTES", 500_000);
    }

    public static int detectEveryNFrames() {
        return envInt("SENTINEL_DETECT_EVERY_N_FRAMES", 3);
    }

    public static String dbUrl() {
        return env("SENTINEL_DB_URL", env("DB_URL", "jdbc:postgresql://localhost:5432/sentinelai_db"));
    }

    public static String dbUser() {
        return env("SENTINEL_DB_USER", env("DB_USER", "postgres"));
    }

    public static String dbPass() {
        return env("SENTINEL_DB_PASS", env("DB_PASS", ""));
    }

    public static String openCvDllFallback() {
        return env("OPENCV_DLL_PATH",
                "C:\\Users\\megan\\Downloads\\opencv\\build\\java\\x64\\opencv_java490.dll");
    }

    public static int serverPort() {
        return envInt("PORT", envInt("SENTINEL_PORT", 8080));
    }

    public static boolean demoMode() {
        return Boolean.parseBoolean(env("SENTINEL_DEMO_MODE", "true"));
    }

    public static String webRoot() {
        return env("SENTINEL_WEB_ROOT", "docs");
    }

    private static String env(String key, String fallback) {
        String value = System.getenv(key);
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private static int envInt(String key, int fallback) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
