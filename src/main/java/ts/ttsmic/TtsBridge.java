package ts.ttsmic;

/** Shared state between the mic pipeline and the TTS worker. No Minecraft types. */
public final class TtsBridge {
    private static volatile AudioQueue queue;
    private static volatile boolean enabled;
    private static volatile int userRms = 1000;
    private static volatile int deferMs = 500;
    private static volatile long lastUserVoiceNs = System.nanoTime() - 10_000_000_000L;

    private TtsBridge() {
    }

    static void init(Config cfg, AudioQueue q) {
        init(cfg.enabled, cfg.userSpeakingRms, cfg.deferBelowMs, q);
    }

    static void init(boolean enable, int userSpeakingRms, int deferAfterUserVoiceMs, AudioQueue q) {
        queue = q;
        enabled = enable;
        userRms = userSpeakingRms;
        deferMs = deferAfterUserVoiceMs;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static void setUserSpeakingRms(int value) {
        userRms = value;
    }

    public static void setDeferMs(int value) {
        deferMs = value;
    }

    public static AudioQueue queue() {
        return queue;
    }

    public static int userSpeakingRms() {
        return userRms;
    }

    static void noteUserVoice() {
        lastUserVoiceNs = System.nanoTime();
    }

    /** True while TTS audio is queued and the player is not talking himself. */
    public static boolean shouldForceTransmit() {
        AudioQueue q = queue;
        if (!enabled || q == null || !q.hasData()) {
            return false;
        }
        long sinceMs = (System.nanoTime() - lastUserVoiceNs) / 1_000_000L;
        return sinceMs >= deferMs;
    }

    public static boolean isSpeaking() {
        AudioQueue q = queue;
        return q != null && q.hasData();
    }
}
