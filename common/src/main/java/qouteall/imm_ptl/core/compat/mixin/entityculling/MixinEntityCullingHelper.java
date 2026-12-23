package qouteall.imm_ptl.core.compat.mixin.entityculling;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.compat.entityculling_compatibility.EntityCullingCompat;

/**
 * Both EntityCulling's {@code WorldRendererMixin} (render extraction) and {@code ClientWorldMixin} (tick culling)
 * consult {@code NMSCullingHelper.ignoresCulling(Entity)}. Returning {@code true} during portal views, world
 * switches, or for entities in secondary dimensions prevents portal-visible entities from vanishing or freezing.
 */
@Pseudo
@Mixin(targets = "dev.tr7zw.entityculling.util.NMSCullingHelper", remap = false)
public class MixinEntityCullingHelper {
    @Inject(method = "ignoresCulling", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ip_ignoreCullingInPortal(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (EntityCullingCompat.shouldBypassEntityCulling(entity)) {
            cir.setReturnValue(true);
        }
    }
}
