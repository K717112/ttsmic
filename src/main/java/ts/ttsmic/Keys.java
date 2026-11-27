package ts.ttsmic;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Mod key bindings (rebindable in vanilla Controls) and their polling.
 *
 * <p>IMPORTANT: never resolve a key's *display name* before the game window/GLFW exists.
 * {@code KeyMapping#getTranslatedKeyMessage()} reaches {@code GLFW.glfwGetKeyName}, and Fabric runs
 * client entrypoints before {@code glfwInit()}, which latches GLFW_NOT_INITIALIZED (0x10001) and
 * makes Minecraft crash in {@code Window.checkGlfwError}. Hence {@link #displaySafe}.</p>
 */
public final class Keys {
    private static final int KEY_F9 = 298;
    private static final int KEY_F10 = 299;

    public static KeyMapping OPEN_SETTINGS;
    public static KeyMapping TOGGLE;

    private static volatile boolean displaySafe;

    private Keys() {
    }

    public static void register() {
        if (OPEN_SETTINGS != null) {
            return;
        }
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("ttsmic", "main"));
        OPEN_SETTINGS = new KeyMapping("key.ttsmic.open", KEY_F9, category);
        TOGGLE = new KeyMapping("key.ttsmic.toggle", KEY_F10, category);
    }

    /** Called once the render/window system is up (first client tick, or the settings screen). */
    public static void markDisplaySafe() {
        displaySafe = true;
    }

    /** Called once per client tick from the Minecraft mixin. */
    public static void tick() {
        markDisplaySafe();
        if (OPEN_SETTINGS == null || TOGGLE == null) {
            return;
        }
        while (TOGGLE.consumeClick()) {
            Config cfg = Config.get();
            cfg.enabled = !cfg.enabled;
            cfg.save();
            TtsBridge.setEnabled(cfg.enabled);
            TtsMicMod.info("toggled " + (cfg.enabled ? "ON" : "OFF") + " via key bind");
        }
        while (OPEN_SETTINGS.consumeClick()) {
            Minecraft mc = Minecraft.getInstance();
            mc.setScreen(new TtsConfigScreen(mc.screen));
        }
    }

    public static String openKeyName() {
        return name(OPEN_SETTINGS, "F9");
    }

    public static String toggleKeyName() {
        return name(TOGGLE, "F10");
    }

    private static String name(KeyMapping mapping, String fallback) {
        if (mapping == null) {
            return "?";
        }
        if (!displaySafe) {
            return fallback;
        }
        try {
            return mapping.getTranslatedKeyMessage().getString();
        } catch (Throwable t) {
            return fallback;
        }
    }
}
