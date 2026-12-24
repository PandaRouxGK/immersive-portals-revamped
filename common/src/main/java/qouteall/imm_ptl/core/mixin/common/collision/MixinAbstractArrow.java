package qouteall.imm_ptl.core.mixin.common.collision;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.collision.IPMovePortals;
import qouteall.imm_ptl.core.teleportation.ServerTeleportationManager;

@Mixin(AbstractArrow.class)
public class MixinAbstractArrow {
    // Immersive Portals Revamped: the arrow's own block hit test must not hit blocks behind the portal it enters
    @WrapOperation(
        method = "tick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;clipIncludingBorder(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"
        )
    )
    private BlockHitResult ip_filterPortalBlockHit(Level level, ClipContext context, Operation<BlockHitResult> original) {
        BlockHitResult result = original.call(level, context);
        Entity entity = (Entity) (Object) this;
        ServerTeleportationManager.onProjectileMove(entity, level, context.getFrom(), context.getTo());
        return (BlockHitResult) IPMovePortals.filterProjectileHit(
            entity, level, context.getFrom(), context.getTo(), result
        );
    }
}
