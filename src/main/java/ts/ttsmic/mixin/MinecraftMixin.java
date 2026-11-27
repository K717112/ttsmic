package ts.ttsmic.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ts.ttsmic.Keys;

/** Polls the mod key bindings once per client tick (open settings / toggle on-off). */
@Mixin(value = Minecraft.class, remap = false)
public class MinecraftMixin {

    @Inject(method = "tick", at = @At("TAIL"), remap = false)
    private void ttsmic$tick(CallbackInfo ci) {
        try {
            Keys.tick();
        } catch (Throwable ignored) {
        }
    }
}
