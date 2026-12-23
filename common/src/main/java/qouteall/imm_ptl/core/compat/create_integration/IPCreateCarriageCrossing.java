/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1 port: loaded in lot 1 so IPCarriageCrossingHolder compiles; the crossing logic arrives in lot 4.
 */
package qouteall.imm_ptl.core.compat.create_integration;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * A Create carriage crossing an IP portal. Placeholder for the compile-only lot: the crossing is filled in with
 * {@link IPCreateTrainSides} (lot 4).
 */
public final class IPCreateCarriageCrossing {
    public static final boolean STOCK = Boolean.getBoolean("ip_aeronautics.stockTrains");

    /**
     * One copy's crossing.
     *
     * @param keepPoint  a point of the portal plane, in the coordinates of this copy's track
     * @param keepNormal the plane's normal in those coordinates, pointing to the side this copy's own part lies on
     * @param farHalf    the carriage is not split: the part past the plane is drawn in the other dimension
     * @param otherKey   the key of the carriage's copy past the portal
     */
    public record Crossing(@Nullable Portal portal, Vec3 keepPoint, Vec3 keepNormal, boolean farHalf,
                           ResourceKey<Level> otherKey) {
    }

    private IPCreateCarriageCrossing() {
    }
}
