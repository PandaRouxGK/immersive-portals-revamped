/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric port note: clean stub for 26.4.1. Fluid transport through a portal needs the
 * old portal_pieces piece kinds/frames and NeoForge fluid capabilities/FlowSource APIs
 * that Create 6.0.10-port.1 no longer exposes in the same shape. The lookup surface is
 * kept so callers compile and pipes behave as ordinary stock pipes.
 */
package qouteall.imm_ptl.core.compat.create_integration;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * Create pipes and pumps through IP portals (stub).
 * <p>
 * Missing APIs: {@code portal_pieces} kind/frame helpers and the NeoForge
 * {@code IFluidHandler}/{@code FlowSource} capability layer.
 */
public final class IPCreatePortalPipes {
    private IPCreatePortalPipes() {
    }

    /** A portal face that a pipe network continues through. */
    public record Link(Portal portal, ServerLevel farLevel, BlockPos farPos, Direction farSide) {
    }

    public static boolean isPortalFace(final BlockGetter level, final BlockPos pos, final Direction side) {
        return false;
    }

    public static boolean isPortalBeyondWorldEdge(final Level level, final BlockPos pos) {
        return false;
    }

    public static @Nullable Link link(final ServerLevel level, final BlockPos pos, final Direction side) {
        return null;
    }

    public static void propagateAcross(
        final LevelAccessor world, final BlockPos changedPos, final BlockState changedState, final Set<BlockPos> visited
    ) {
    }
}
