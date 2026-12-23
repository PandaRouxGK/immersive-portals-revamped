/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1 port: Create 6.0.10-port.1 has its own PortalTrackProvider/TrackPortalConnection
 * transaction, so only the scale predicate the crossing code needs is kept here.
 */
package qouteall.imm_ptl.core.compat.create_integration;

import qouteall.imm_ptl.core.compat.portal_pieces.IPPortalFaces;
import qouteall.imm_ptl.core.compat.ship_portals.IPShipPortals;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * Create tracks through IP portals. Create 6.0.10-port.1 pairs the portal tracks itself through its
 * {@code PortalTrackProvider} registry ({@link IPCreatePortalTrackProvider}) for pairs across dimensions; the
 * player-laid same-dimension pair linking of upstream IPR is not ported here yet.
 */
public final class IPCreatePortalTracks {
    private IPCreatePortalTracks() {
    }

    /**
     * Whether trains go through {@code portal} from a track in a frame of {@code nearScale} (a scaled ship's, 1 in the
     * world): when it takes one track block to one track block ({@link IPPortalFaces#blockForBlock}).
     */
    public static boolean trainsCross(final Portal portal, final double nearScale) {
        return IPPortalFaces.blockForBlock(portal, nearScale);
    }

    /** {@link #trainsCross(Portal, double)} from the portal's own side. */
    public static boolean trainsCross(final Portal portal) {
        return trainsCross(portal, IPShipPortals.sideScale(portal, true));
    }
}
