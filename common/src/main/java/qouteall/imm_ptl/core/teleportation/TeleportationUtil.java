package qouteall.imm_ptl.core.teleportation;

import com.mojang.logging.LogUtils;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalState;
import qouteall.imm_ptl.core.portal.animation.UnilateralPortalState;
import qouteall.imm_ptl.core.portal.shape.PortalShape;
import qouteall.q_misc_util.my_util.RayTraceResult;

import java.util.Comparator;
import java.util.List;

/**
 * Calculating teleportation between a moving portal and a moving player is tricky.
 */
public class TeleportationUtil {
    private static final Logger LOGGER = LogUtils.getLogger();
    
    /**
     * We have to carefully calculate the relative velocity between a moving player and a moving portal.
     * The velocity in each point is different if the portal is rotating.
     * <p>
     * The velocity is calculated from the two states of the portal assuming the portal moves linearly.
     * However, this will be wrong when the portal is rotating.
     */
    public static PortalPointVelocity getPortalPointVelocity(
        PortalState lastTickState,
        PortalState thisTickState,
        Vec3 localPos
    ) {
        Vec3 lastThisSidePos = lastTickState.getThisSideState()
            .transformLocalToGlobal(localPos);
        Vec3 currentThisSidePos = thisTickState.getThisSideState()
            .transformLocalToGlobal(localPos);
        
        Vec3 thisSideVelocity = currentThisSidePos.subtract(lastThisSidePos);
        
        Vec3 lastOtherSidePos = lastTickState.transformPoint(lastThisSidePos);
        Vec3 currentOtherSidePos = thisTickState.transformPoint(currentThisSidePos);
        Vec3 otherSideVelocity = currentOtherSidePos.subtract(lastOtherSidePos);
        
        return new PortalPointVelocity(thisSideVelocity, otherSideVelocity);
    }
    
    // extra distances tried in front of the minimal exit point, in blocks, before moving sideways.
    // small steps: a blocked minimal point must not turn into a bigger jump than needed
    private static final double[] EXIT_FORWARD_STEPS = {0.0, 0.15, 0.3, 0.45, 0.6, 0.9, 1.2, 1.8, 2.4};
    private static final double[] EXIT_SIDE_STEPS = {0.75, -0.75, 1.5, -1.5};
    private static final double EXIT_UP_STEP = 1.2;

    // how far past the plane the entity has to be, beyond its own half width, so that it does not touch the plane
    private static final double EXIT_CLEARANCE = 0.01;

    private static final org.slf4j.Logger IPEXIT_LOGGER =
        org.slf4j.LoggerFactory.getLogger("IPEXIT");

    /**
     * The direction an entity has to leave the destination portal to.
     * <p>
     * It is the destination content side, the side the dynamic teleportation code keeps the camera on
     * ({@link #checkDynamicTeleportation}). The entity's own direction is only a last resort: a still, falling
     * or slowly moving entity gives a tiny or downward vector, and its sign is then noise. Leaving on the wrong
     * side puts the entity inside the destination portal, so the next tick sends it back and the two portals
     * throw it from one dimension to the other.
     */
    public static Vec3 getExitOutDirection(Portal portal, Vec3 exitDirection) {
        Vec3 out = portal.getContentDirection();
        if (out.lengthSqr() < 1.0E-6) {
            out = exitDirection;
        }
        if (out.lengthSqr() < 1.0E-6) {
            out = portal.getNormal();
        }
        if (out.lengthSqr() < 1.0E-6) {
            return Vec3.ZERO;
        }
        return out.normalize();
    }

    /**
     * Where an entity must stand after going through a portal.
     * <p>
     * {@code portal.transformPoint(...)} maps the crossing point onto the destination plane, so an entity that
     * crosses ends up standing inside the destination portal. The next tick it collides with that portal again and
     * is sent back. So the landing point is pushed past the destination plane, on the side the entity leaves to,
     * just far enough for the entity box to clear the plane: its half width along the exit direction plus a few
     * millimetres. A bigger push is a jump the player sees, so the smallest free distance wins. When that spot is
     * taken, the next free place is used: further forward, then to the sides, then above.
     *
     * @param mappedEyePos   the eye position produced by the portal transform
     * @param exitDirection  world direction the entity keeps moving to, in the destination frame
     * @param boxAtMappedPos the entity bounding box at {@code mappedEyePos}
     * @param destWorld      destination world for the obstruction test, null when unknown
     */
    public static Vec3 getExitEyePos(
        Portal portal,
        Vec3 mappedEyePos,
        Vec3 exitDirection,
        net.minecraft.world.phys.AABB boxAtMappedPos,
        @Nullable net.minecraft.world.level.Level destWorld
    ) {
        Vec3 dir = getExitOutDirection(portal, exitDirection);
        if (dir.lengthSqr() < 0.5) {
            return mappedEyePos;
        }

        Vec3 side = dir.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < 1.0E-6) {
            // vertical destination plane normal: take any horizontal axis of the opening
            side = new Vec3(1, 0, 0);
        }
        side = side.normalize();

        // half width of the entity along the exit direction, measured from the plane
        double halfWidth = 0.5 * (
            Math.abs(dir.x) * boxAtMappedPos.getXsize()
                + Math.abs(dir.y) * boxAtMappedPos.getYsize()
                + Math.abs(dir.z) * boxAtMappedPos.getZsize()
        );
        double minPlaneDist = halfWidth + EXIT_CLEARANCE;

        // the mapped point may already be a little past the plane, that part counts
        double mappedPlaneDist = mappedEyePos.subtract(portal.getDestPos()).dot(dir);
        double basePush = Math.max(0.0, minPlaneDist - mappedPlaneDist);

        for (int i = 0; i < EXIT_FORWARD_STEPS.length; i++) {
            double step = EXIT_FORWARD_STEPS[i];
            Vec3 candidate = mappedEyePos.add(dir.scale(basePush + step));
            if (tryCandidate("forward+" + step, candidate, minPlaneDist,
                mappedEyePos, boxAtMappedPos, destWorld)) {
                return logChosen(portal, mappedEyePos, dir, candidate, halfWidth, "forward+" + step);
            }
        }
        for (double offset : EXIT_SIDE_STEPS) {
            Vec3 candidate = mappedEyePos.add(dir.scale(basePush)).add(side.scale(offset));
            if (tryCandidate("side" + offset, candidate, minPlaneDist,
                mappedEyePos, boxAtMappedPos, destWorld)) {
                return logChosen(portal, mappedEyePos, dir, candidate, halfWidth, "side" + offset);
            }
        }
        Vec3 above = mappedEyePos.add(dir.scale(basePush)).add(0, EXIT_UP_STEP, 0);
        if (tryCandidate("above", above, minPlaneDist, mappedEyePos, boxAtMappedPos, destWorld)) {
            return logChosen(portal, mappedEyePos, dir, above, halfWidth, "above");
        }
        // everything is taken: the plain pushed-out position is still better than the plane itself
        return logChosen(portal, mappedEyePos, dir, mappedEyePos.add(dir.scale(basePush)), halfWidth, "fallback");
    }

    private static Vec3 logChosen(
        Portal portal, Vec3 mappedEyePos, Vec3 dir, Vec3 chosen, double halfWidth, String tier
    ) {
        IPEXIT_LOGGER.info(
            "IPEXIT portal={} dim={} mapped={} outDir={} minPlaneDist={} halfWidth={} tier={} shift={} chosen={}",
            portal.getUUID(), portal.getDestDim().identifier(), mappedEyePos, dir,
            String.format("%.3f", halfWidth + EXIT_CLEARANCE), String.format("%.3f", halfWidth), tier,
            String.format("%.3f", chosen.subtract(mappedEyePos).length()), chosen
        );
        return chosen;
    }

    /**
     * Where a player must stand after going through a portal: the exact mapped position, no push.
     * <p>
     * A player must be able to stand in the middle of a portal, half on each side, and still see the other side
     * through it. Leaving the plane is no longer needed to stop the crossing from being detected again: that is
     * the job of {@link PortalTeleportLock}. The one exception is a landing point inside solid blocks, where a
     * player would be stuck; he is pushed out then, and the log says why.
     */
    public static Vec3 getPlayerExitEyePos(
        Portal portal,
        Vec3 mappedEyePos,
        net.minecraft.world.phys.AABB boxAtMappedPos,
        @Nullable net.minecraft.world.level.Level destWorld
    ) {
        if (destWorld == null || destWorld.noCollision(boxAtMappedPos)) {
            IPEXIT_LOGGER.info(
                "IPEXIT player portal={} dim={} mapped={} shift=0.000 stuck=false",
                portal.getUUID(), portal.getDestDim().identifier(), mappedEyePos
            );
            return mappedEyePos;
        }

        IPEXIT_LOGGER.info(
            "IPEXIT player portal={} dim={} mapped={} shift=pushed stuck=true reason=solid-blocks",
            portal.getUUID(), portal.getDestDim().identifier(), mappedEyePos
        );
        return getExitEyePos(portal, mappedEyePos, Vec3.ZERO, boxAtMappedPos, destWorld);
    }

    /**
     * @return true when the entity box at {@code candidateEyePos} clears the blocks of the destination world
     */
    private static boolean tryCandidate(
        String tier, Vec3 candidateEyePos, double minPlaneDist,
        Vec3 mappedEyePos, net.minecraft.world.phys.AABB boxAtMappedPos,
        @Nullable net.minecraft.world.level.Level destWorld
    ) {
        if (destWorld == null) {
            IPEXIT_LOGGER.info("IPEXIT try tier={} free=no-world candidate={}", tier, candidateEyePos);
            return true;
        }
        net.minecraft.world.phys.AABB moved = boxAtMappedPos.move(candidateEyePos.subtract(mappedEyePos));
        net.minecraft.core.BlockPos center = net.minecraft.core.BlockPos.containing(moved.getCenter());
        boolean loaded = destWorld.hasChunkAt(center);
        String obstruction;
        if (!loaded) {
            // the chunk is not loaded, so nothing can be said: take this position instead of searching blindly
            obstruction = null;
        }
        else {
            obstruction = destWorld.noCollision(moved) ? null : "collision";
        }
        IPEXIT_LOGGER.info(
            "IPEXIT try tier={} minPlaneDist={} loaded={} free={} obstruction={} candidate={}",
            tier, String.format("%.3f", minPlaneDist), loaded, obstruction == null, obstruction, candidateEyePos
        );
        return obstruction == null;
    }

    public static void transformEntityVelocity(
        Portal portal, Entity entity,
        PortalPointVelocity portalPointVelocity,
        Vec3 oldEntityPos
    ) {
        Vec3 oldVelocityRelativeToPortal = McHelper.getWorldVelocity(entity).subtract(portalPointVelocity.thisSidePointVelocity());
        Vec3 transformedVelocityRelativeToPortal = portal.transformVelocityRelativeToPortal(oldVelocityRelativeToPortal, entity, oldEntityPos);
        Vec3 newVelocity = transformedVelocityRelativeToPortal.add(portalPointVelocity.otherSidePointVelocity());
        McHelper.setWorldVelocity(entity, newVelocity);
    }
    
    public static record Teleportation(
        boolean isDynamic,
        Portal portal,
        Vec3 lastWorldEyePos, Vec3 currentWorldEyePos,
        Vec3 lastLocalEyePos, Vec3 currentLocalEyePos,
        Vec3 localCollisionPoint,
        double tOfCollision,
        Vec3 worldCollisionPoint,
        Vec3 worldSurfaceNormal,
        PortalState collidingPortalState, // for a moving portal, it's the portal state at the time of collision
        PortalState lastFrameState, PortalState thisFrameState,
        PortalState lastTickState, PortalState thisTickState,
        PortalPointVelocity portalPointVelocity,
        Vec3 teleportationCheckpoint,
        Vec3 newLastTickEyePos, Vec3 newThisTickEyePos
    ) {}
    
    public static record PortalPointVelocity(
        Vec3 thisSidePointVelocity,
        Vec3 otherSidePointVelocity
    ) {
        public static final PortalPointVelocity ZERO = new PortalPointVelocity(Vec3.ZERO, Vec3.ZERO);
    }
    
    public static record PortalPointOffset(
        Vec3 thisSideOffset,
        Vec3 otherSideOffse
    ) {}
    
    private static record CollisionInfo(
        double portalLocalX, double portalLocalY,
        double tOfCollision, Vec3 collisionPos
    ) {}
    
    // check teleportation to an un-animated portal
    @Nullable
    public static Teleportation checkStaticTeleportation(
        Portal portal, Vec3 lastPos, Vec3 currentPos,
        Vec3 lastTickEyePos, Vec3 thisTickEyePos
    ) {
        Vec3 lastLocalPos = portal.transformFromWorldToPortalLocal(lastPos);
        Vec3 currentLocalPos = portal.transformFromWorldToPortalLocal(currentPos);
        
        PortalShape portalShape = portal.getPortalShape();
        UnilateralPortalState portalThisSideState = portal.getThisSideState();
        
        // use portal-local coordinate to simplify teleportation check
        RayTraceResult localRayTraceResult = portalShape.raytracePortalShapeByLocalPos(
            portalThisSideState,
            lastLocalPos, currentLocalPos,
            0
        );
        
        if (localRayTraceResult == null) {
            return null;
        }
        
        Vec3 worldHitPos = portalThisSideState.transformLocalToGlobal(
            localRayTraceResult.hitPos()
        );
        
        Vec3 newLastTickEyePos = portal.transformPoint(lastTickEyePos);
        Vec3 newThisTickEyePos = portal.transformPoint(thisTickEyePos);
        
        PortalState portalState = portal.getPortalState();
        return new Teleportation(
            false,
            portal,
            lastPos, currentPos,
            lastLocalPos, currentLocalPos,
            localRayTraceResult.hitPos(),
            localRayTraceResult.t(),
            worldHitPos,
            portalThisSideState.transformVecLocalToGlobal(localRayTraceResult.surfaceNormal()),
            portalState,
            portalState, portalState,
            portalState, portalState,
            PortalPointVelocity.ZERO,
            portal.transformPoint(worldHitPos),
            newLastTickEyePos, newThisTickEyePos
        );
    }
    
    // check teleportation to an animated portal
    @Nullable
    public static Teleportation checkDynamicTeleportation(
        Portal portal,
        PortalState lastFrameState, PortalState currentFrameState,
        Vec3 lastFrameEyePos, Vec3 currentFrameEyePos,
        PortalState lastTickState, PortalState thisTickState,
        Vec3 lastTickEyePos, Vec3 thisTickEyePos, float partialTicks
    ) {
        Vec3 lastLocalPos = lastFrameState.worldPosToPortalLocalPos(lastFrameEyePos);
        Vec3 currentLocalPos = currentFrameState.worldPosToPortalLocalPos(currentFrameEyePos);
        
        UnilateralPortalState portalThisSideState = portal.getThisSideState();
        PortalShape portalShape = portal.getPortalShape();
        
        RayTraceResult rayTraceResult = portalShape.raytracePortalShapeByLocalPos(
            portalThisSideState, lastLocalPos, currentLocalPos,
            0
        );
        
        if (rayTraceResult == null) {
            return null;
        }
        
        Vec3 localHitPos = rayTraceResult.hitPos();
        Vec3 worldHitPos = portalThisSideState.transformLocalToGlobal(localHitPos);
        
        PortalPointVelocity portalPointVelocity = getPortalPointVelocity(
            lastTickState, thisTickState,
            localHitPos
        );
        
        PortalState collisionPortalState =
            PortalState.interpolate(
                lastFrameState, currentFrameState,
                rayTraceResult.t(), false
            );
        Vec3 collisionPointMappedToThisFrame =
            thisTickState.getThisSideState()
                .transformLocalToGlobal(localHitPos);
        Vec3 collisionPointMappedToLastFrame =
            lastFrameState.getThisSideState()
                .transformLocalToGlobal(localHitPos);
        
        Vec3 newOtherSideLastTickPos = lastTickState.transformPoint(lastTickEyePos);
        Vec3 newOtherSideThisTickPos = thisTickState.transformPoint(thisTickEyePos);
        
        Vec3 newImmediateCameraPos = newOtherSideLastTickPos.lerp(newOtherSideThisTickPos, partialTicks);
        
        Vec3 correctImmediateCameraPos =
            collisionPortalState.transformPoint(currentFrameEyePos);
        
        Vec3 deltaVelocity = portalPointVelocity.otherSidePointVelocity().subtract(
            collisionPortalState.transformVec(portalPointVelocity.thisSidePointVelocity())
        );
        
        Vec3 offset = correctImmediateCameraPos.subtract(newImmediateCameraPos);
        
        newOtherSideLastTickPos = newOtherSideLastTickPos.add(offset);
        newOtherSideThisTickPos = newOtherSideThisTickPos.add(offset);
        
        if (portalShape.isPlanar()) {
            {
                // make sure that the end-tick pos is in portal destination side
                double dot = newOtherSideThisTickPos
                    .subtract(thisTickState.toPos)
                    .dot(thisTickState.getContentDirection());
                if (dot < 0.00001) {
                    LOGGER.info("Teleported to behind the end-tick portal destination. Corrected.");
                    Vec3 offset1 = thisTickState.getContentDirection().scale(Math.max(-dot, 0) + 0.00001);
                    newOtherSideThisTickPos = newOtherSideThisTickPos.add(offset1);
                    newOtherSideLastTickPos = newOtherSideLastTickPos.add(offset1);
                }
            }
            
            {
                // make sure that the end-frame camera pos in portal destination side
                newImmediateCameraPos = newOtherSideLastTickPos.lerp(newOtherSideThisTickPos, partialTicks);
                
                double dot = newImmediateCameraPos
                    .subtract(currentFrameState.toPos)
                    .dot(currentFrameState.getContentDirection());
                if (dot < 0.00001) {
                    LOGGER.info("Teleported to behind the end-frame portal destination. Corrected.");
                    Vec3 offset1 = currentFrameState.getContentDirection().scale(Math.max(-dot, 0) + 0.00001);
                    newOtherSideThisTickPos = newOtherSideThisTickPos.add(offset1);
                    newOtherSideLastTickPos = newOtherSideLastTickPos.add(offset1);
                }
            }
            
            {
                // make sure that the last-frame camera pos in portal destination side
                // the portal destination may move backwards
                newImmediateCameraPos = newOtherSideLastTickPos.lerp(newOtherSideThisTickPos, partialTicks);
                
                double dot = newImmediateCameraPos
                    .subtract(lastFrameState.toPos)
                    .dot(lastFrameState.getContentDirection());
                if (dot < 0.00001) {
                    LOGGER.info("Teleported to behind the last-frame portal destination. Corrected.");
                    Vec3 offset1 = lastFrameState.getContentDirection().scale(Math.max(-dot, 0) + 0.001);
                    newOtherSideThisTickPos = newOtherSideThisTickPos.add(offset1);
                    newOtherSideLastTickPos = newOtherSideLastTickPos.add(offset1);
                }
            }
        }
        
        Vec3 teleportationCheckpoint =
            newOtherSideLastTickPos.lerp(newOtherSideThisTickPos, partialTicks);
        
        return new Teleportation(
            true,
            portal,
            lastFrameEyePos, currentFrameEyePos,
            lastLocalPos, currentLocalPos,
            localHitPos,
            rayTraceResult.t(),
            worldHitPos,
            portalThisSideState.transformVecLocalToGlobal(rayTraceResult.surfaceNormal()),
            collisionPortalState,
            lastFrameState, currentFrameState,
            lastTickState, thisTickState,
            portalPointVelocity,
            teleportationCheckpoint,
            newOtherSideLastTickPos, newOtherSideThisTickPos
        );
    }
    
    /**
     * When the portal is rotating, the outer point velocity is bigger than inner point velocity.
     * When the player teleports through portal in a tilted manner,
     * the this-side point velocity projected to normal may be smaller than the player velocity projected to normal.
     */
    @Deprecated
    private static PortalPointVelocity getConservativePortalPointVelocity(
        PortalState lastTickState, PortalState thisTickState,
        Vec3 lastTickPos, Vec3 thisTickPos
    ) {
        List<Vec3> localPoses = List.of(
            lastTickState.worldPosToPortalLocalPos(lastTickPos),
            lastTickState.worldPosToPortalLocalPos(thisTickPos),
            thisTickState.worldPosToPortalLocalPos(lastTickPos),
            thisTickState.worldPosToPortalLocalPos(thisTickPos)
        );
        
        List<PortalPointVelocity> portalPointVelocities = localPoses.stream().map(localPos ->
            getPortalPointVelocity(
                lastTickState, thisTickState,
                localPos
            )
        ).toList();
        
        return new PortalPointVelocity(
            portalPointVelocities.stream()
                .map(v -> v.thisSidePointVelocity)
                .max(Comparator.comparingDouble(
                    p -> p.dot(lastTickState.getNormal())
                ))
                .orElseThrow(),
            portalPointVelocities.stream()
                .map(v -> v.otherSidePointVelocity)
                .max(Comparator.comparingDouble(
                    p -> p.dot(thisTickState.getContentDirection())
                ))
                .orElseThrow()
        );
    }
}
