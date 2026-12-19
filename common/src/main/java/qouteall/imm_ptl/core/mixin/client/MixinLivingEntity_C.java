package qouteall.imm_ptl.core.mixin.client;

import net.minecraft.world.entity.AbstractInterpolationHandler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.ducks.IEEntity;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * 26.x moved entity position interpolation into {@link InterpolationHandler}
 * (in 26.3 {@code InterpolationHandler} became an interface backed by {@link AbstractInterpolationHandler}).
 * Avoid entity position interpolation when crossing portal to the same dimension.
 * (Class name kept from the 1.21 port.)
 */
@Mixin(AbstractInterpolationHandler.class)
public abstract class MixinLivingEntity_C {
    @Shadow
    @Final
    protected Entity entity;

    @Inject(
        method = "interpolateTo(Lnet/minecraft/world/entity/PositionPath;FF)V",
        at = @At("RETURN")
    )
    private void onInterpolateTo(PositionPath positionPath, float yRot, float xRot, CallbackInfo ci) {
        if (positionPath == null) {
            return;
        }
        Vec3 position = positionPath.endPosition();
        if (!IPGlobal.allowClientEntityPosInterpolation) {
            entity.setPos(position.x, position.y, position.z);
            ((InterpolationHandler) (Object) this).cancel();
            return;
        }

        Portal collidingPortal = ((IEEntity) entity).ip_getCollidingPortal();
        if (collidingPortal != null) {
            double dx = entity.getX() - position.x;
            double dy = entity.getY() - position.y;
            double dz = entity.getZ() - position.z;
            if (dx * dx + dy * dy + dz * dz > 4) {
                McHelper.setPosAndLastTickPos(
                    entity,
                    position,
                    position.subtract(McHelper.getWorldVelocity(entity))
                );
                McHelper.updateBoundingBox(entity);
                ((InterpolationHandler) (Object) this).cancel();
            }
        }
    }
}
