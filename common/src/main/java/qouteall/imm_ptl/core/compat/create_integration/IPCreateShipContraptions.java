/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Minimal placeholder until the Create integration lot: no Create contraption blocks are
 * merged into the straddle crossing detector yet.
 */
package qouteall.imm_ptl.core.compat.create_integration;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class IPCreateShipContraptions {
    private IPCreateShipContraptions() {
    }

    public static boolean addBlocks(final ServerSubLevel ship, final List<BlockPos> out) {
        return false;
    }

    public static @Nullable AABB extent(final ServerSubLevel ship) {
        return null;
    }
}
