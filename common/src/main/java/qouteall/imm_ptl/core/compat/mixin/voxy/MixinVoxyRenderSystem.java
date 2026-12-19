package qouteall.imm_ptl.core.compat.mixin.voxy;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.compat.voxy_compatibility.VoxyCompat;

/**
 * Prevents Voxy from setting up its viewport or drawing unclipped LOD terrain into Immersive Portals
 * offscreen portal views. Applied only when Voxy is loaded and verified by {@code IPCompatMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "me.cortex.voxy.client.core.VoxyRenderSystem", remap = false)
public class MixinVoxyRenderSystem {
    @Inject(method = "setupViewport", at = @At("HEAD"), cancellable = true, require = 0)
    private void ip_skipSetupViewportInPortal(CallbackInfoReturnable<Object> cir) {
        if (VoxyCompat.shouldSuppressVoxyRender()) {
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "renderOpaque", at = @At("HEAD"), cancellable = true, require = 0)
    private void ip_skipRenderOpaqueInPortal(CallbackInfo ci) {
        if (VoxyCompat.shouldSuppressVoxyRender()) {
            ci.cancel();
        }
    }
}
