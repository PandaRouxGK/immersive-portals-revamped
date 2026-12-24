/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * The projection raycast follows IPSable 0.5.0's IplProjectionAwareClipMixin and IplStraddleOutlineMixin by r2smith141
 * (Apache License 2.0).
 */
package qouteall.imm_ptl.core.compat.sable_straddle.client;

import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.LevelPoseProviderExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationClient;
import qouteall.imm_ptl.core.compat.sable_integration.IPShipBlockInteraction;
import qouteall.imm_ptl.core.compat.sable_straddle.IPPortalSimilarity;
import qouteall.imm_ptl.core.compat.sable_straddle.IPStraddleCut;
import qouteall.imm_ptl.core.compat.sable_straddle.IPStraddleInteraction;

import java.util.function.Supplier;

/**
 * Targeting blocks of Sable ships across portals, client side. Plot coordinates repeat between dimensions, so a block
 * on a ship of another dimension is an IP remote target in the ship's own dimension
 * ({@link BlockManipulationClient#remotePointedDim}); IP's block manipulation then breaks and places it there.
 * <ul>
 *     <li>through a portal: IP traces the terrain behind it; ships of that world and far halves of ships straddling
 *     into it are traced too ({@link #refineRemoteTarget});</li>
 *     <li>in the player's own world: the far half of a ship straddling into it ({@link #pickFarHalf}).</li>
 * </ul>
 * A far half is traced in the ship's own world with the ray mapped back through the portal, hitting only the part past
 * the portal plane ({@link IPStraddleInteraction#withFarHalfRay}); distances keep, the map being rigid.
 */
public final class IPStraddlePick {
    /**
     * A far half: {@code ship} straddles {@code portal} (an entity of the ship's own dimension) and is drawn in
     * {@code destDim} with {@code isometry}.
     */
    public record FarHalf(SubLevel ship, IPPortalSimilarity map, ResourceKey<Level> destDim, java.util.UUID portal) {
    }

    /**
     * @param distance from the ray start, in the frame of the traced world
     * @param farHalf  the far half hit, or null for a ship of the traced world itself
     */
    public record Hit(IPShipBlockInteraction.Target target, double distance, @Nullable FarHalf farHalf) {
    }

    @Nullable
    private static FarHalf farHalf;

    private IPStraddlePick() {
    }

    public static void onPickStart() {
        farHalf = null;
    }

    public static boolean isFarHalfTarget() {
        return farHalf != null && BlockManipulationClient.remotePointedDim != null;
    }

    @Nullable
    public static IPShipBlockInteraction.Target refineRemoteTarget(final Level world, final Vec3 from, final Vec3 to,
                                                                   final BlockHitResult terrain, final float partialTick) {
        if (!(world instanceof final ClientLevel level)) {
            return null;
        }
        final double terrainDistance = terrain.getType() == HitResult.Type.MISS || level.getBlockState(terrain.getBlockPos()).isAir()
            ? Double.POSITIVE_INFINITY : from.distanceTo(terrain.getLocation());
        final Hit best = nearest(level, from, to, partialTick, true);
        if (best == null || best.distance() >= terrainDistance) {
            return null;
        }
        farHalf = best.farHalf();
        return best.target();
    }

    @Nullable
    public static IPShipBlockInteraction.Target pickFarHalf(final Level level, final Vec3 from, final Vec3 to, final double limit,
                                                            final float partialTick) {
        if (!(level instanceof final ClientLevel clientLevel) || IPStraddleClientSessions.isEmpty()) {
            return null;
        }
        final Hit best = nearest(clientLevel, from, to, partialTick, false);
        if (best == null || best.distance() >= limit) {
            return null;
        }
        farHalf = best.farHalf();
        return best.target();
    }

    /**
     * The nearest ship block along {@code from -> to} in {@code level}, without touching the current target (the
     * physics staff, {@code IPPhysicsStaffPortalsClient}).
     *
     * @param ownShips whether ships of {@code level} itself count (IP's own raycast behind a portal sees only terrain)
     */
    @Nullable
    public static Hit nearest(final ClientLevel level, final Vec3 from, final Vec3 to, final float partialTick, final boolean ownShips) {
        Hit best = ownShips ? clipOwnShips(level, from, to, partialTick) : null;
        for (final IPStraddleCut.Projection projection : IPStraddleCut.projectionsInto(level)) {
            final Hit hit = clipFarHalf(level, projection, from, to, partialTick);
            if (hit != null && (best == null || hit.distance() < best.distance())) {
                best = hit;
            }
        }
        return best;
    }

    @Nullable
    private static Hit clipOwnShips(final ClientLevel level, final Vec3 from, final Vec3 to, final float partialTick) {
        final ClipContext context = new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, Minecraft.getInstance().player);
        ((ClipContextExtension) context).sable$setIgnoreMainLevel(true);
        final BlockHitResult hit = withRenderPoses(level, partialTick, () -> level.clip(context));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        final SubLevel ship = IPStraddleCut.shipAt(level, hit.getBlockPos());
        if (!(ship instanceof final ClientSubLevel clientShip)) {
            return null;
        }
        final Vec3 location = clientShip.renderPose(partialTick).transformPosition(hit.getLocation());
        return new Hit(new IPShipBlockInteraction.Target(level.dimension(), hit), from.distanceTo(location), null);
    }

    /**
     * @param from the ray start in {@code level}, the far half's destination world
     */
    @Nullable
    private static Hit clipFarHalf(final ClientLevel level, final IPStraddleCut.Projection projection, final Vec3 from, final Vec3 to,
                                   final float partialTick) {
        final SubLevel ship = projection.ship();
        if (!(ship instanceof final ClientSubLevel clientShip) || !(ship.getLevel() instanceof final ClientLevel shipLevel)) {
            return null;
        }
        // a ray starting within the margin found nothing (AABB.clip from inside a box is empty) and was not inside the
        // bounds themselves: within half a block of a far half it was never tried (a 0.5x player on a far half; every
        // ray through a portal starts on the plane, a far half's own face: seats were not clickable)
        final AABB reach = projection.mappedBounds().inflate(0.5);
        if (!reach.contains(from) && reach.clip(from, to).isEmpty()) {
            return null;
        }
        final IPPortalSimilarity isometry = projection.map();
        final Vec3 shipFrom = isometry.unmapPoint(from);
        final Vec3 shipTo = isometry.unmapPoint(to);
        final Pose3dc pose = new Pose3d(clientShip.renderPose(partialTick));
        final double[] plane = projection.localPlane(isometry.mapPose(pose));
        final ClipContext context = new ClipContext(shipFrom, shipTo, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, Minecraft.getInstance().player);
        ((ClipContextExtension) context).sable$setIgnoreMainLevel(true);
        ((ClipContextExtension) context).sable$setSubLevelIgnoring(other -> other != ship);
        final BlockHitResult hit = IPStraddleInteraction.withFarHalfRay(ship, plane,
            () -> withRenderPoses(shipLevel, partialTick, () -> shipLevel.clip(context)));
        if (hit.getType() != HitResult.Type.BLOCK || IPStraddleCut.shipAt(shipLevel, hit.getBlockPos()) != ship) {
            return null;
        }
        final Vec3 location = pose.transformPosition(hit.getLocation());
        // measured where the far half is seen, in the caller's world: through a portal of scale k the ship's own world
        // is 1/k times as large, and a far half picked by its own distance lost to terrain behind it (the physics staff
        // went through the far half of a ship in a portal of scale 0.5 unless held right up to it)
        return new Hit(new IPShipBlockInteraction.Target(shipLevel.dimension(), hit), from.distanceTo(isometry.mapPoint(location)),
            new FarHalf(ship, isometry, level.dimension(), projection.portal()));
    }

    /**
     * Sable's raycast poses ships of {@code level} with their interpolated render pose, as they are drawn (Sable does
     * this itself only for the player's level, during its pick).
     */
    private static <T> T withRenderPoses(final ClientLevel level, final float partialTick, final Supplier<T> raycast) {
        final LevelPoseProviderExtension poses = (LevelPoseProviderExtension) level;
        poses.sable$pushPoseSupplier(ship -> ((ClientSubLevel) ship).renderPose(partialTick));
        try {
            return raycast.get();
        } finally {
            poses.sable$popPoseSupplier();
        }
    }
}
