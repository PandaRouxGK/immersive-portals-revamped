package qouteall.imm_ptl.core.compat.mixin.voxy;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.voxy_compatibility.VoxyCompat;

/**
 * Ensures any warm {@code VoxyRenderSystem} instances kept across visited dimensions are shut down
 * before Voxy tears down its {@code VoxyInstance} at session end, preventing {@code VoxyInstance.shutdown()}
 * from blocking on a live {@code WorldEngine} reference count.
 * Applied only when Voxy is loaded and verified by {@code IPCompatMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "me.cortex.voxy.client.ClientSessionEvents", remap = false)
public class MixinVoxyClientSessionEvents {
    @Inject(method = "sessionEnd", at = @At("HEAD"), require = 0)
    private static void ip_shutdownWarmVoxyRenderersBeforeSessionEnd(CallbackInfo ci) {
        VoxyCompat.onClientSessionEnd();
    }
}
