/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 *
 * Minimal placeholder: ship straddling is not ported to 26.4.1 yet; the lookups used by handles return null.
 */
package qouteall.imm_ptl.core.compat.sable_straddle;

import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public final class IPStraddleCut {
    private IPStraddleCut() {
    }

    @Nullable
    public static SubLevel shipAt(final Level level, final BlockPos pos) {
        final SubLevel ship = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, pos);
        return ship != null && !ship.isRemoved() ? ship : null;
    }

    /** The far half of a ship seen through a portal: none until straddling is ported. */
    @Nullable
    public static SubLevel farHalfShipUnder(final Player player, final double margin) {
        return null;
    }
}
