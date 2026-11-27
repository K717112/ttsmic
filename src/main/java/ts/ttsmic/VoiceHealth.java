package ts.ttsmic;

import de.maxhenkel.voicechat.voice.client.ClientManager;
import de.maxhenkel.voicechat.voice.client.ClientVoicechat;
import de.maxhenkel.voicechat.voice.client.ClientVoicechatConnection;
import de.maxhenkel.voicechat.voice.client.MicThread;

/**
 * Read-only health view of Simple Voice Chat's client state, so the GUI can prove that the
 * synthesized audio really reaches the voice pipeline instead of only sitting in a queue.
 * Touches Simple Voice Chat classes only (no Minecraft types), and never throws.
 */
public final class VoiceHealth {
    private VoiceHealth() {
    }

    public static boolean connected() {
        try {
            ClientVoicechat client = client();
            if (client == null) {
                return false;
            }
            ClientVoicechatConnection connection = client.getConnection();
            return connection != null && connection.isConnected() && connection.isInitialized();
        } catch (Throwable t) {
            return false;
        }
    }

    /** True while Simple Voice Chat itself considers the local player to be transmitting. */
    public static boolean talking() {
        try {
            ClientVoicechat client = client();
            if (client == null) {
                return false;
            }
            MicThread mic = client.getMicThread();
            return mic != null && !mic.isClosed() && mic.isTalking();
        } catch (Throwable t) {
            return false;
        }
    }

    public static String describe() {
        try {
            ClientVoicechat client = client();
            if (client == null) {
                return "SVC: not connected";
            }
            ClientVoicechatConnection connection = client.getConnection();
            boolean up = connection != null && connection.isConnected() && connection.isInitialized();
            if (!up) {
                return "SVC: not connected";
            }
            MicThread mic = client.getMicThread();
            if (mic == null) {
                return "SVC: connected, mic thread not started";
            }
            if (mic.isClosed()) {
                return "SVC: connected, mic thread closed";
            }
            return "SVC: connected, transmitting=" + (mic.isTalking() ? "YES" : "no");
        } catch (Throwable t) {
            return "SVC: state unavailable";
        }
    }

    private static ClientVoicechat client() {
        return ClientManager.getClient();
    }
}
