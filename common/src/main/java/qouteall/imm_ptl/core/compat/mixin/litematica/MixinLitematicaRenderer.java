package qouteall.imm_ptl.core.compat.mixin.litematica;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.litematica_compatibility.LitematicaCompat;

/**
 * Prevents Litematica's singleton {@code LitematicaRenderer} from tearing down shared GPU resources
 * (notably {@code GameRenderer.fogRenderer} when Iris shaders are active) when a secondary Immersive Portals
 * {@code LevelRenderer} is closed or ends its frame.
 * Applied only when Litematica is loaded and verified by {@code IPCompatMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "fi.dy.masa.litematica.render.LitematicaRenderer", remap = false)
public class MixinLitematicaRenderer {
    @Inject(method = "onClose", at = @At("HEAD"), cancellable = true, require = 0)
    private void ip_skipOnCloseForSecondaryLevelRenderer(CallbackInfo ci) {
        if (LitematicaCompat.shouldSuppressClose()) {
            ci.cancel();
        }
    }

    @Inject(method = "onEndFrame", at = @At("HEAD"), cancellable = true, require = 0)
    private void ip_skipOnEndFrameForSecondaryLevelRenderer(CallbackInfo ci) {
        if (LitematicaCompat.shouldSuppressEndFrame()) {
            ci.cancel();
        }
    }
}
