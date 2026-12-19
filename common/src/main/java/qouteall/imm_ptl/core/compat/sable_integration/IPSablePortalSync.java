/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Sable-free gateway to the portal-side client ship sync, so common IP code never links Sable classes
 * when Sable is absent.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import net.minecraft.network.protocol.Packet;

public final class IPSablePortalSync {
    private IPSablePortalSync() {
    }

    /** Applies a redirected Sable packet to the portal-side client world. Returns false for other packets. */
    public static boolean handleClientRedirected(int dimensionIntId, Packet<?> packet) {
        try {
            return IPSablePortalSyncClient.handle(dimensionIntId, packet);
        } catch (Throwable e) {
            return false;
        }
    }

    /** Ticks the Sable container of every portal-side client world. */
    public static void tickPortalSideWorlds() {
        try {
            IPSablePortalSyncClient.tickPortalSideWorlds();
        } catch (Throwable ignored) {
        }
    }
}
