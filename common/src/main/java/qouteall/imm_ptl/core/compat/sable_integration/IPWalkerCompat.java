/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Minimal placeholder ported for the Sable integration. Walker support itself comes later.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import dev.ryanhcode.sable.companion.math.Pose3d;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;
import java.util.UUID;

public final class IPWalkerCompat {
    private IPWalkerCompat() {
    }

    public static void noteMove(ServerLevel level, UUID shipId, Pose3d from, Pose3d to) {
        // TODO(walkers): port the real IPWalkerCompat
    }

    public static void shiftLoadedWalkers(ServerLevel level, Map<UUID, BlockPos> shifts) {
        // TODO(walkers): port the real IPWalkerCompat
    }
}
