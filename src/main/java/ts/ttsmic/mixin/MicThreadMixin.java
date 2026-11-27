package ts.ttsmic.mixin;

import de.maxhenkel.voicechat.voice.client.MicThread;
import de.maxhenkel.voicechat.voice.client.MicrophoneException;
import de.maxhenkel.voicechat.voice.client.microphone.Microphone;
import de.maxhenkel.voicechat.voice.client.microphone.MicrophoneManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import ts.ttsmic.TtsMicMod;
import ts.ttsmic.TtsMicrophone;

/**
 * Replaces the microphone that Simple Voice Chat's capture thread opens with a soft-mixer:
 * real device audio (optional) + synthesized English speech, paced at 20ms/frame.
 * Everything downstream (Opus encode, MicPacket, UDP) stays untouched, so the server sees
 * an ordinary player speaking.
 */
@Mixin(value = MicThread.class, remap = false)
public class MicThreadMixin {

    @Redirect(
            method = "getMic",
            remap = false,
            at = @At(
                    value = "INVOKE",
                    remap = false,
                    target = "Lde/maxhenkel/voicechat/voice/client/microphone/MicrophoneManager;createMicrophone()Lde/maxhenkel/voicechat/voice/client/microphone/Microphone;"))
    private static Microphone ttsmic$createMicrophone() throws MicrophoneException {
        Microphone real = null;
        try {
            real = MicrophoneManager.createMicrophone();
        } catch (Throwable t) {
            TtsMicMod.info("no real microphone (" + t + "), synthetic-only mode");
        }
        return TtsMicrophone.wrap(real);
    }
}
