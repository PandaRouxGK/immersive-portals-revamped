/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric port: Create/Catnip render hooks read levelState() null during IP portal views.
 */
package qouteall.imm_ptl.core.compat.mixin_create;

import net.fabricmc.fabric.api.client.rendering.v1.level.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxRenderHandler", remap = false)
public class MixinValueBoxRenderHandler_PortalView {
    @Inject(method = "lambda$register$2", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ip_skip0(LevelSubmitContext context, CallbackInfo ci) {
        if (context == null || context.levelState() == null) {
            ci.cancel();
        }
    }

    @Inject(method = "lambda$register$1", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ip_skip1(LevelExtractionContext context, CallbackInfo ci) {
        if (context == null || context.levelState() == null) {
            ci.cancel();
        }
    }

}
