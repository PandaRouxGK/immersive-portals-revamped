/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Minimal placeholder: the straddle hand-off latch (deferred old copy drawing) is not ported to 26.4.1 yet.
 */
package qouteall.imm_ptl.core.compat.sable_straddle.client;

import net.minecraft.world.level.Level;

import java.util.UUID;

public final class IPStraddleHandoffLatch {
    private IPStraddleHandoffLatch() {
    }

    public static boolean deferRemoval(Level level, int x, int z) {
        return false;
    }

    public static void releaseSlot(Level level, int x, int z, UUID id) {
    }

    public static void onTracked(Level level, UUID id) {
    }

    public static void clear() {
    }
}
