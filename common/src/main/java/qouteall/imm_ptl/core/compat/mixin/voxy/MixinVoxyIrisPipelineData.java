package qouteall.imm_ptl.core.compat.mixin.voxy;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.compat.voxy_compatibility.VoxyCompat;

/**
 * Skips building Voxy's Iris LOD pipeline data when Immersive Portals constructs per-view
 * {@code IrisRenderingPipeline} instances (Voxy does not draw inside portal views and all Voxy
 * callers null-check {@code voxy$getPipelineData()}). Prevents extra shader compilation and GL resource leaks.
 */
@Pseudo
@Mixin(targets = "me.cortex.voxy.client.iris.IrisVoxyRenderPipelineData", remap = false)
public class MixinVoxyIrisPipelineData {
    @Inject(method = "buildPipeline", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ip_skipBuildForPortalView(CallbackInfoReturnable<Object> cir) {
        if (VoxyCompat.shouldSuppressVoxyPipelineBuild()) {
            cir.setReturnValue(null);
        }
    }
}
