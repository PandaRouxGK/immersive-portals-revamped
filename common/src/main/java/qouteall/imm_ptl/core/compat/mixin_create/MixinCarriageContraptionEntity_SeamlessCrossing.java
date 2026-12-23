/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1 port: spawnPortalParticles moved to the client CarriageClientEffects; the client crossing
 * diagnostics follow with IPCreateCarriageCrossingClient (lot 4).
 */
package qouteall.imm_ptl.core.compat.mixin_create;

import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.create_integration.IPCreateCarriageCrossing;
import qouteall.imm_ptl.core.compat.create_integration.IPCreateTrainSides;

/**
 * Client side of a carriage crossing an IP portal: a copy Create has just created in the other dimension is aligned to
 * the carriage's shared anchors at once while it is reached by this client's carriage.
 */
@Mixin(value = CarriageContraptionEntity.class, remap = false)
public class MixinCarriageContraptionEntity_SeamlessCrossing {
    @Inject(method = "tickContraption", at = @At("RETURN"), require = 0, expect = 0)
    private void ip_alignNewCopy(final CallbackInfo ci) {
        final CarriageContraptionEntity self = (CarriageContraptionEntity) (Object) this;
        final Carriage carriage = self.getCarriage();
        if (IPCreateCarriageCrossing.STOCK || carriage == null || !self.level().isClientSide() || self.isRemoved()) {
            return;
        }
        final Carriage.DimensionalCarriageEntity own = IPCreateTrainSides.recordOf(carriage, self);
        final Carriage.DimensionalCarriageEntity dce = own != null ? own : carriage.getDimensional(self.level());
        if (dce.pointsInitialised) {
            return;
        }
        if (!hasPointIn(carriage, IPCreateTrainSides.keyOf(self))) {
            return;
        }
        if (dce.positionAnchor == null || dce.rotationAnchors.either(a -> a == null)) {
            return;
        }
        self.xo = self.getX();
        self.yo = self.getY();
        self.zo = self.getZ();
        dce.alignEntity(self);
        self.firstPositionUpdate = false;
        self.validForRender = true;
    }

    private static boolean hasPointIn(final Carriage carriage, final ResourceKey<Level> dimension) {
        for (final CarriageBogey bogey : carriage.bogeys) {
            if (bogey == null) {
                continue;
            }
            for (final TravellingPoint point : new TravellingPoint[]{bogey.leading(), bogey.trailing()}) {
                if (point.node1 == null || dimension.equals(IPCreateTrainSides.pointKey(carriage, point))) {
                    return true;
                }
            }
        }
        return false;
    }
}
