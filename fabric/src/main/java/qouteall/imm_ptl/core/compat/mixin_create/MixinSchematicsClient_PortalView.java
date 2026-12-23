/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric port: Create's schematic render hooks read LevelExtractionContext.levelState(),
 * which Fabric leaves null during Immersive Portals' portal-view passes.
 */
package qouteall.imm_ptl.core.compat.mixin_create;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.simibubi.create.content.schematics.client.SchematicsClient", remap = false)
public class MixinSchematicsClient_PortalView {
    @Inject(method = "lambda$register$5", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ip_skipExtractionWithoutLevelState(LevelExtractionContext context, CallbackInfo ci) {
        if (context == null || context.levelState() == null) {
            ci.cancel();
        }
    }

    @Inject(method = "lambda$register$6", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ip_skipSubmitWithoutLevelState(LevelSubmitContext context, CallbackInfo ci) {
        if (context == null || context.levelState() == null) {
            ci.cancel();
        }
    }
}
