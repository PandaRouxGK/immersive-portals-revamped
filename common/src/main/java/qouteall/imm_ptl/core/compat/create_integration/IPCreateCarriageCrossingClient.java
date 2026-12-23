/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1 port: crossing lookup for the client seated view, rider trace and new-copy alignment.
 * The upstream Flywheel/vanilla render-plane rewrite is not ported yet; Create's own cut and the
 * IP portal view draw the crossing.
 */
package qouteall.imm_ptl.core.compat.create_integration;

import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import org.jetbrains.annotations.Nullable;

/** Client side of a carriage crossing an IP portal ({@link IPCreateCarriageCrossing}). */
public final class IPCreateCarriageCrossingClient {
    private IPCreateCarriageCrossingClient() {
    }

    /** @return the crossing of this carriage copy, or null when it does not cross an IP portal */
    @Nullable
    public static IPCreateCarriageCrossing.Crossing crossingOf(@Nullable final CarriageContraptionEntity entity) {
        if (IPCreateCarriageCrossing.STOCK || entity == null || !entity.level().isClientSide()) {
            return null;
        }
        final Carriage carriage = entity.getCarriage();
        if (carriage == null) {
            return null;
        }
        final Carriage.DimensionalCarriageEntity own = IPCreateTrainSides.existingRecordOf(carriage, entity);
        final Carriage.DimensionalCarriageEntity dce = own != null ? own : carriage.getDimensional(entity.level());
        return IPCreateCarriageCrossing.of(entity, dce);
    }

    /** Keeps a copy not reached by this client's carriage on its anchor (no-op in this lot). */
    public static void follow(final CarriageContraptionEntity entity) {
    }

    /** Rebuilds the rendered blocks when the crossing changes (no-op in this lot). */
    public static void refreshRendered(final CarriageContraptionEntity entity) {
    }
}
