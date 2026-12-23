/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1 port: TrackBlockEntity has no persistent-data compound in 6.0.10-port.1;
 * the old Create Teleporters tags are never written, so nothing is left to that mod.
 */
package qouteall.imm_ptl.core.compat.create_integration;

import com.simibubi.create.content.trains.track.TrackBlockEntity;

/**
 * Create Teleporters' train tags (2.5.3-2.5.7) are not carried over in this port: no ported code writes them and
 * {@link IPCreateTrainSides} handles portals within one dimension on its own.
 */
public final class IPCreateTeleportersTrains {
    private IPCreateTeleportersTrains() {
    }

    /** Whether a track carries Create Teleporters' train tags; always false in this port. */
    public static boolean isLeftToIt(final TrackBlockEntity track) {
        return false;
    }

    /** Removes Create Teleporters' tags from a track; nothing to remove in this port. */
    public static void untag(final TrackBlockEntity track) {
    }
}
