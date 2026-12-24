package qouteall.imm_ptl.core.mixin.common.collision;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.collision.IPMovePortals;
import qouteall.imm_ptl.core.teleportation.ServerTeleportationManager;

import java.util.function.Predicate;

/**
 * Immersive Portals Revamped: the block hit test of throwables, fireballs and other projectiles that use
 * {@link ProjectileUtil#getHitResultOnMoveVector} must not hit blocks behind the portal they enter (the teleport
 * runs at the end of the tick, when the projectile is still in the source world).
 */
@Mixin(ProjectileUtil.class)
public class MixinProjectileUtil {
    @Inject(
        method = "getHitResultOnMoveVector(Lnet/minecraft/world/entity/Entity;Ljava/util/function/Predicate;)Lnet/minecraft/world/phys/HitResult;",
        at = @At("RETURN"),
        cancellable = true
    )
    private static void ip_filterPortalHit1(
        Entity entity, Predicate<Entity> predicate, CallbackInfoReturnable<HitResult> cir
    ) {
        ip_filterPortalHit(entity, cir);
    }

    @Inject(
        method = "getHitResultOnMoveVector(Lnet/minecraft/world/entity/Entity;Ljava/util/function/Predicate;Lnet/minecraft/world/level/ClipContext$Block;)Lnet/minecraft/world/phys/HitResult;",
        at = @At("RETURN"),
        cancellable = true
    )
    private static void ip_filterPortalHit2(
        Entity entity, Predicate<Entity> predicate, ClipContext.Block block,
        CallbackInfoReturnable<HitResult> cir
    ) {
        ip_filterPortalHit(entity, cir);
    }

    private static void ip_filterPortalHit(Entity entity, CallbackInfoReturnable<HitResult> cir) {
        HitResult result = cir.getReturnValue();
        if (entity != null) {
            Vec3 from = entity.position();
            Vec3 to = from.add(entity.getDeltaMovement());
            ServerTeleportationManager.onProjectileMove(entity, entity.level(), from, to);
            if (result instanceof BlockHitResult) {
                HitResult filtered = IPMovePortals.filterProjectileHit(entity, entity.level(), from, to, result);
                if (filtered != result) {
                    cir.setReturnValue(filtered);
                }
            }
        }
    }
}
