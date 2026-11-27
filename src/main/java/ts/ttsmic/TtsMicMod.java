package ts.ttsmic;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Client entry point: config, key binds, TTS engine. */
public final class TtsMicMod implements ClientModInitializer {
    public static final String ID = "ttsmic";
    private static Logger log;

    @Override
    public void onInitializeClient() {
        log = LoggerFactory.getLogger(ID);
        Config cfg = Config.load();
        info("TtsMic " + version() + " loading; enabled=" + cfg.enabled
                + ", voice='" + (cfg.voiceName.isEmpty() ? "<auto en>" : cfg.voiceName) + "'");
        try {
            Keys.register();
            // NOTE: no display-name lookup here - GLFW is not initialized yet at this point.
            info("key binds registered (defaults F9 = open settings, F10 = toggle; rebind in Controls)");
        } catch (Throwable t) {
            info("key bind registration failed: " + t);
        }
        if (!TtsEngine.cacheWritable()) {
            info("WARNING: config/ttsmic/cache is not writable, synthesis will fail");
        }
        TtsEngine.start();
    }

    private static String version() {
        try {
            return net.fabricmc.loader.api.FabricLoader.getInstance()
                    .getModContainer(ID).map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
        } catch (Throwable t) {
            return "?";
        }
    }

    public static void info(String s) {
        if (log != null) {
            log.info("[TtsMic] {}", s);
        } else {
            System.out.println("[TtsMic] " + s);
        }
    }
}
