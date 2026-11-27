package ts.ttsmic;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

/** Picks random English sentences, synthesizes them offline, and feeds the mic pipeline. */
public final class TtsEngine implements Runnable {
    private static volatile TtsEngine instance;

    private final AudioQueue queue = new AudioQueue();
    private final Random random = new Random();
    private final Sapi sapi;
    private volatile boolean running = true;
    private volatile boolean speakNow;
    private volatile String lastLine = "";
    private volatile long nextSpeakAtMs;
    private volatile int utterances;

    private TtsEngine() {
        Path base = Config.dir();
        this.sapi = new Sapi(base, base.resolve("cache"), "", 0);
    }

    public static synchronized TtsEngine start() {
        if (instance != null) {
            return instance;
        }
        TtsEngine e = new TtsEngine();
        TtsBridge.init(Config.get(), e.queue);
        instance = e;
        Thread t = new Thread(e, "TtsMic-Engine");
        t.setDaemon(true);
        t.start();
        return e;
    }

    public static TtsEngine get() {
        return instance;
    }

    public AudioQueue queueRef() {
        return queue;
    }

    public String lastLine() {
        return lastLine;
    }

    public int utterances() {
        return utterances;
    }

    public int pendingFrames() {
        return queue.pendingFrames();
    }

    public long secondsUntilNext() {
        long next = nextSpeakAtMs;
        return next == 0L ? -1L : Math.max(0L, (next - System.currentTimeMillis()) / 1000L);
    }

    /** Speak one line right now (GUI "speak now"). */
    public void requestSpeakNow() {
        speakNow = true;
    }

    public void shutdown() {
        running = false;
    }

    @Override
    public void run() {
        TtsMicMod.info("engine up; " + Config.get().lines.size() + " lines, cache " + Config.dir().resolve("cache"));
        sleep(Math.max(0, Config.get().startupDelaySeconds) * 1000L);
        while (running) {
            Config cfg = Config.get();
            TtsBridge.setEnabled(cfg.enabled);
            if (cfg.enabled) {
                TtsBridge.setUserSpeakingRms(cfg.userSpeakingRms);
                TtsBridge.setDeferMs(cfg.deferBelowMs);
            }
            if (speakNow) {
                speakNow = false;
                if (!queue.hasData()) {
                    try {
                        speak(cfg);
                    } catch (Throwable t) {
                        TtsMicMod.info("speak failed: " + t);
                    }
                }
                continue;
            }
            if (queue.hasData()) {
                sleep(200);
                continue;
            }
            if (!cfg.enabled) {
                nextSpeakAtMs = 0L;
                sleep(500);
                continue;
            }
            int span = Math.max(1, cfg.maxIntervalSeconds - cfg.minIntervalSeconds);
            int delay = cfg.minIntervalSeconds + random.nextInt(span + 1);
            nextSpeakAtMs = System.currentTimeMillis() + delay * 1000L;
            if (cfg.verbose) {
                TtsMicMod.info("next utterance in " + delay + "s");
            }
            if (!waitFor(delay * 1000L)) {
                continue;
            }
            nextSpeakAtMs = 0L;
            if (!running) {
                break;
            }
            if (queue.hasData() || speakNow) {
                continue;
            }
            try {
                speak(cfg);
            } catch (Throwable t) {
                TtsMicMod.info("speak failed: " + t);
                sleep(5000);
            }
        }
        TtsMicMod.info("engine stopped");
    }

    private void speak(Config cfg) throws Exception {
        String line = pickLine(cfg.lines);
        sapi.configure(cfg.voiceName, cfg.sapiRate);
        long t0 = System.currentTimeMillis();
        Path wav = sapi.synthesize(line);
        short[] pcm = Pcm.readWavTo48kMono(wav.toFile());
        Pcm.normalize(pcm, cfg.targetPeak);
        pcm = Pcm.withEnvelope(pcm, 120, 260);
        List<short[]> frames = Pcm.toFrames(pcm);
        queue.pushAll(frames, line);
        lastLine = line;
        utterances++;
        TtsMicMod.info("queued #" + utterances + " (" + (pcm.length * 1000L / Pcm.SAMPLE_RATE) + "ms, synth "
                + (System.currentTimeMillis() - t0) + "ms): " + line);
    }

    private String pickLine(List<String> pool) {
        if (pool.isEmpty()) {
            return "Yeah, I am still here.";
        }
        String line = pool.get(random.nextInt(pool.size()));
        for (int i = 0; i < 4 && line.equals(lastLine) && pool.size() > 1; i++) {
            line = pool.get(random.nextInt(pool.size()));
        }
        return line;
    }

    /** Sleeps up to ms, but wakes on shutdown or a pending "speak now". */
    private boolean waitFor(long ms) {
        long deadline = System.currentTimeMillis() + ms;
        while (running && !speakNow && System.currentTimeMillis() < deadline) {
            sleep(Math.min(200L, Math.max(1L, deadline - System.currentTimeMillis())));
        }
        return running && !speakNow;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public static boolean cacheWritable() {
        try {
            Path cache = Config.dir().resolve("cache");
            Files.createDirectories(cache);
            return Files.isWritable(cache);
        } catch (Exception e) {
            return false;
        }
    }
}
