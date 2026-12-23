/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 */
package qouteall.imm_ptl.core.compat.mixin_create;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.compat.create_integration.IPCreateTrainControls;

/** Lets a driver reach train controls through a portal, in another dimension or out of direct reach. */
@Mixin(value = CarriageContraptionEntity.class, remap = false)
public abstract class MixinCarriageContraptionEntity_TrainControls {
    @Inject(method = "validControlPosition", at = @At("HEAD"), cancellable = true)
    private void ip_controlsThroughPortal(final BlockPos position, final Player player,
                                          final CallbackInfoReturnable<Boolean> cir) {
        final CarriageContraptionEntity self = (CarriageContraptionEntity) (Object) this;
        if (player == null || !self.isAlive() || self.getCarriage() == null
            || self.getCarriage().train.isRestoring() || !self.hasOwnedStructure()
            || !player.isAlive() || player.isSpectator()) {
            return;
        }
        if (IPCreateTrainControls.canReach(self, player, Vec3.atCenterOf(position), 8.0)) {
            cir.setReturnValue(true);
        }
    }
}
