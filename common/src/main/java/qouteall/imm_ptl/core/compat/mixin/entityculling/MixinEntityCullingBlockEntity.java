package qouteall.imm_ptl.core.compat.mixin.entityculling;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.compat.entityculling_compatibility.EntityCullingCompat;

/**
 * EntityCulling's {@code CullableMixin} adds {@code isForcedVisible()} to {@link BlockEntity} and
 * {@code BlockEntityRenderDispatcherMixin} skips culling when it returns {@code true}. Forces block entities
 * visible during portal views, world switches, or in secondary dimensions.
 */
@Mixin(value = BlockEntity.class, priority = 1500)
public class MixinEntityCullingBlockEntity {
    @Inject(method = "isForcedVisible", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void ip_forceBlockEntityVisibleInPortal(CallbackInfoReturnable<Boolean> cir) {
        if (EntityCullingCompat.shouldBypassBlockEntityCulling((BlockEntity) (Object) this)) {
            cir.setReturnValue(true);
        }
    }
}
