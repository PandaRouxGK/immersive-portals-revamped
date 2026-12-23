/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Sable-free gateway to the portal-side client ship sync, so common IP code never links Sable classes
 * when Sable is absent.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import net.minecraft.network.protocol.Packet;

public final class IPSablePortalSync {
    private static boolean sablePresent = false;

    private IPSablePortalSync() {
    }

    /** True when Sable is loaded. Kept here (no Sable types) so common code can test it without loading Sable classes. */
    public static boolean isSablePresent() {
        return sablePresent;
    }

    public static void setSablePresent(boolean present) {
        sablePresent = present;
    }

    /** Applies a redirected Sable packet to the portal-side client world. Returns false for other packets. */
    public static boolean handleClientRedirected(int dimensionIntId, Packet<?> packet) {
        if (!sablePresent) {
            return false;
        }
        try {
            return IPSablePortalSyncClient.handle(dimensionIntId, packet);
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * Applies a redirected vanilla chunk packet to a Sable plot of the portal-side client world.
     * Returns true when the chunk belongs to a sub-level plot (the packet is then consumed).
     */
    public static boolean handleClientPlotChunk(int dimensionIntId, net.minecraft.network.protocol.Packet<?> packet) {
        if (!sablePresent) {
            return false;
        }
        try {
            return IPSablePortalSyncClient.handlePlotChunk(dimensionIntId, packet);
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * Returns the Sable plot chunk at the given chunk position of a portal-side client world,
     * or null when the position is not inside a Sable plot.
     */
    public static net.minecraft.world.level.chunk.LevelChunk getClientPlotChunk(
        net.minecraft.world.level.Level level, int x, int z
    ) {
        if (!sablePresent) {
            return null;
        }
        try {
            return IPSablePortalSyncClient.getPlotChunk(level, x, z);
        } catch (Throwable e) {
            return null;
        }
    }

    /** Ticks the Sable container of every portal-side client world. */
    public static void tickPortalSideWorlds() {
        if (!sablePresent) {
            return;
        }
        try {
            IPSablePortalSyncClient.tickPortalSideWorlds();
        } catch (Throwable ignored) {
        }
    }
}
