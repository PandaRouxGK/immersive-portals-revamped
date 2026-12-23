/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Minimal placeholder: the Ship Player Ragdoll mod is not in the 26.4.1 jars.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class IPShipRagdollGuard {
    public static final long SUPPRESS_TICKS = 100L;
    private static final Map<UUID, Long> SUPPRESSED_UNTIL = new HashMap<>();

    private IPShipRagdollGuard() {
    }

    public static void tryRegister() {
        // TODO(ragdoll): no Ship Player Ragdoll jar for 26.4.1
    }

    public static void suppressFor(UUID playerId, long nowTick) {
        SUPPRESSED_UNTIL.put(playerId, nowTick + SUPPRESS_TICKS);
    }

    public static void reset() {
        SUPPRESSED_UNTIL.clear();
    }

    public static boolean isRagdollSubLevel(Object sub) {
        return false;
    }

    public static boolean isSuppressed(UUID playerId, long nowTick) {
        Long until = SUPPRESSED_UNTIL.get(playerId);
        return until != null && nowTick < until;
    }
}
