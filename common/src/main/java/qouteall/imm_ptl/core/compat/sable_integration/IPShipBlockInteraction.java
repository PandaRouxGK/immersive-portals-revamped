/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1 port of the ship block interaction bridge (block pick and reach across portals).
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.compat.sable_straddle.IPStraddleInteraction;
import qouteall.imm_ptl.core.compat.sable_straddle.client.IPStraddlePick;
import qouteall.imm_ptl.core.platform_specific.EarlyPlatformCheck;

import java.util.List;

/**
 * Block interaction with Sable ships across portals, for IP's block manipulation:
 * <ul>
 *     <li>client: a ship hit is in plot coordinates; {@link #toWorld} gives where it is. Ships seen through a portal
 *     and far halves of straddling ships are targeted as IP remote targets in the ship's own dimension
 *     ({@link #refineRemoteTarget}, {@link #pickFarHalf});</li>
 *     <li>server: the reach check measures a ship block where the ship and its far halves are ({@link #reachPoints}).</li>
 * </ul>
 */
public final class IPShipBlockInteraction {
    private static final boolean SABLE = EarlyPlatformCheck.isModLoaded("sable");

    /**
     * A block targeted on a ship.
     *
     * @param dimension the ship's own dimension
     * @param hit       the hit, in that dimension's plot coordinates
     */
    public record Target(ResourceKey<Level> dimension, BlockHitResult hit) {
    }

    private IPShipBlockInteraction() {
    }

    /**
     * @return the world position of a hit location in {@code level} (a ship hit is in plot coordinates)
     */
    public static Vec3 toWorld(final Level level, final Vec3 location) {
        if (!SABLE || !IPSableCompatHelper.isPlotSpacePosition(location.x, location.z)) {
            return location;
        }
        return IPStraddleInteraction.toWorld(level, location);
    }

    /**
     * @return whether the block at {@code pos} of {@code level}, a portal block, is on a ship with a portal at it: IP
     * gives a portal block no outline where a portal is ({@code MixinClipContext}), looking at the block's own
     * position, which on a ship is in plot space
     */
    public static boolean isShipPortalBlock(final Level level, final BlockPos pos) {
        return SABLE && IPSableCompatHelper.isPlotSpacePosition(pos.getX() + 0.5, pos.getZ() + 0.5)
            && IPStraddleInteraction.isShipPortalBlock(level, pos);
    }

    /**
     * Client, before IP looks for a target through a portal: forgets the previous far-half target.
     */
    public static void onPickStart() {
        if (SABLE) {
            IPStraddlePick.onPickStart();
        }
    }

    /**
     * Client: IP traced a ray through a portal into {@code world} and found {@code terrain}; ships of that world, and
     * far halves of ships straddling into it, may be nearer.
     *
     * @param from the ray start in {@code world} (on the portal)
     * @param to   the ray end in {@code world}
     * @return the nearer ship target, or null when the terrain hit stands
     */
    @Nullable
    public static Target refineRemoteTarget(final Level world, final Vec3 from, final Vec3 to, final BlockHitResult terrain,
                                            final float partialTick) {
        if (!SABLE) {
            return null;
        }
        return IPStraddlePick.refineRemoteTarget(world, from, to, terrain, partialTick);
    }

    /**
     * Client, after IP picked its target: the far half of a ship straddling into the player's own world may be nearer.
     *
     * @param limit how far the current target is along the ray (to the portal when IP points through one)
     * @return the far-half target, or null
     */
    @Nullable
    public static Target pickFarHalf(final Level level, final Vec3 from, final Vec3 to, final double limit,
                                     final float partialTick) {
        if (!SABLE) {
            return null;
        }
        return IPStraddlePick.pickFarHalf(level, from, to, limit, partialTick);
    }

    /**
     * @return whether the current IP remote target is on the far half of a straddling ship: it is drawn in the
     * destination dimension, not in the ship's own
     */
    public static boolean isFarHalfTarget() {
        return SABLE && IPStraddlePick.isFarHalfTarget();
    }

    /**
     * Server: where the block at {@code pos} of {@code world} is, as (dimension, position) pairs.
     */
    public static List<IPStraddleInteraction.ReachPoint> reachPoints(final ServerLevel world, final BlockPos pos) {
        if (!SABLE) {
            return List.of(new IPStraddleInteraction.ReachPoint(world.dimension(), Vec3.atCenterOf(pos)));
        }
        return IPStraddleInteraction.reachPoints(world, pos);
    }

    public static void onPlayerLeftLevel(final ServerPlayer player, final ServerLevel from) {
        if (SABLE) {
            IPShipThroughPortalSync.onPlayerLeftLevel(player, from);
        }
    }

    public static void onClientLevelsDropped(final ServerPlayer player) {
        if (SABLE) {
            IPShipThroughPortalSync.onClientLevelsDropped(player);
        }
    }

    public static List<ServerPlayer> withPortalViewers(final ServerLevel level, final ChunkPos pos, final List<ServerPlayer> players) {
        if (!SABLE) {
            return players;
        }
        return IPShipThroughPortalSync.withPortalViewers(level, pos, players);
    }
}
