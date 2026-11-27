package ts.ttsmic;

import net.fabricmc.loader.api.FabricLoader;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/** Mutable singleton config: config/ttsmic.properties. Edited by the GUI, read live by the engine. */
public final class Config {
    public static final int MIN_INTERVAL_FLOOR = 30;
    public static final int MAX_INTERVAL_CEIL = 3600;

    private static volatile Config current;

    public volatile boolean enabled = true;
    public volatile int minIntervalSeconds = 210;
    public volatile int maxIntervalSeconds = 480;
    public volatile int startupDelaySeconds = 25;
    public volatile String voiceName = "";
    public volatile int sapiRate = 0;
    public volatile int userSpeakingRms = 1000;
    public volatile int deferBelowMs = 500;
    public volatile double targetPeak = 0.55;
    public volatile boolean verbose = true;

    public final List<String> lines = new ArrayList<>();

    private Config() {
    }

    public static Config get() {
        Config c = current;
        if (c == null) {
            synchronized (Config.class) {
                c = current;
                if (c == null) {
                    c = load();
                }
            }
        }
        return c;
    }

    public static Path dir() {
        return FabricLoader.getInstance().getConfigDir().resolve("ttsmic");
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("ttsmic.properties");
    }

    public static synchronized Config load() {
        Config c = new Config();
        Properties p = new Properties();
        Path f = file();
        try {
            if (Files.exists(f)) {
                try (InputStream in = Files.newInputStream(f)) {
                    p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                }
            }
        } catch (Exception ignored) {
        }
        c.enabled = bool(p, "enabled", true);
        c.minIntervalSeconds = clamp(integer(p, "min_interval_seconds", 210), MIN_INTERVAL_FLOOR, MAX_INTERVAL_CEIL);
        c.maxIntervalSeconds = clamp(integer(p, "max_interval_seconds", 480), c.minIntervalSeconds + 10, MAX_INTERVAL_CEIL);
        c.startupDelaySeconds = Math.max(0, integer(p, "startup_delay_seconds", 25));
        c.voiceName = p.getProperty("sapi_voice", "").trim();
        c.sapiRate = clamp(integer(p, "sapi_rate", 0), -10, 10);
        c.userSpeakingRms = Math.max(0, integer(p, "user_speaking_rms", 1000));
        c.deferBelowMs = Math.max(0, integer(p, "defer_after_user_voice_ms", 500));
        try {
            c.targetPeak = Double.parseDouble(p.getProperty("target_peak", "0.55").trim());
        } catch (Exception ignored) {
        }
        c.verbose = bool(p, "verbose", true);
        c.lines.addAll(loadLines());
        current = c;
        if (!Files.exists(f)) {
            c.save();
        }
        return c;
    }

    public synchronized void save() {
        if (minIntervalSeconds > maxIntervalSeconds - 10) {
            maxIntervalSeconds = Math.min(MAX_INTERVAL_CEIL, minIntervalSeconds + 10);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("# TtsMic - synthesized English speech for Simple Voice Chat\n");
        sb.append("# sapi_voice: leave empty to auto-pick an English voice\n");
        sb.append("# min/max_interval_seconds: gap between utterances (jittered)\n");
        sb.append("# user_speaking_rms: pause the robot while your real mic is louder than this (0 = off)\n");
        sb.append("enabled=").append(enabled).append('\n');
        sb.append("startup_delay_seconds=").append(startupDelaySeconds).append('\n');
        sb.append("min_interval_seconds=").append(minIntervalSeconds).append('\n');
        sb.append("max_interval_seconds=").append(maxIntervalSeconds).append('\n');
        sb.append("sapi_voice=").append(voiceName).append('\n');
        sb.append("sapi_rate=").append(sapiRate).append('\n');
        sb.append("user_speaking_rms=").append(userSpeakingRms).append('\n');
        sb.append("defer_after_user_voice_ms=").append(deferBelowMs).append('\n');
        sb.append("target_peak=").append(targetPeak).append('\n');
        sb.append("verbose=").append(verbose).append('\n');
        try {
            Path f = file();
            Files.createDirectories(f.getParent());
            try (OutputStreamWriter w = new OutputStreamWriter(Files.newOutputStream(f), StandardCharsets.UTF_8)) {
                w.write(sb.toString());
            }
        } catch (Exception ignored) {
        }
    }

    private static List<String> loadLines() {
        List<String> out = new ArrayList<>();
        try (InputStream in = Config.class.getClassLoader().getResourceAsStream("ttsmic-lines.txt")) {
            if (in != null) {
                for (String raw : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                    String s = raw.trim();
                    if (!s.isEmpty() && !s.startsWith("#")) {
                        out.add(s);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        if (out.isEmpty()) {
            out.add("Yeah, I am still here.");
            out.add("Just mining some iron ore right now.");
        }
        return out;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static boolean bool(Properties p, String k, boolean d) {
        return Boolean.parseBoolean(p.getProperty(k, Boolean.toString(d)).trim());
    }

    private static int integer(Properties p, String k, int d) {
        try {
            return Integer.parseInt(p.getProperty(k, Integer.toString(d)).trim());
        } catch (Exception e) {
            return d;
        }
    }
}
