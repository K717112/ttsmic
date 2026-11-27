package ts.ttsmic.mixin;

import de.maxhenkel.voicechat.voice.client.MicrophoneProcessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ts.ttsmic.TtsBridge;

/**
 * Holds the talk key down (electrically): while TTS audio is queued, the processor reports
 * "transmitting", in both PTT and voice-activation modes, without touching real key bindings.
 */
@Mixin(value = MicrophoneProcessor.class, remap = false)
public abstract class MicrophoneProcessorMixin {

    @Inject(method = "shouldTransmitAudio", at = @At("RETURN"), cancellable = true, remap = false)
    private void ttsmic$forceTransmit(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && TtsBridge.shouldForceTransmit()) {
            cir.setReturnValue(Boolean.TRUE);
        }
    }
}
