package qouteall.imm_ptl.core.teleportation;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Stops the same crossing from being detected twice in a row, and lets the entity come back at once.
 * <p>
 * A player may stand in the middle of a portal and look through it. His position is then on the destination
 * plane, so a naive crossing test sees him go through again on the next tick. A zone lock (block him until he
 * walks away) fixed that but forbade the return: a player who stays on the portal block could never go back.
 * <p>
 * This lock is directional. At the arrival it remembers the side of the destination plane the entity is on.
 * It stays locked while the entity is on that side, and it unlocks as soon as the entity reaches the other
 * side, even by a few centimetres and without leaving the portal. The game portal cooldown is set too, so two
 * crossings never happen within two ticks.
 */
public final class PortalTeleportLock {
    /**
     * Ticks blocked right after a crossing. The game decrements it, and every teleport path reads it.
     */
    private static final int RELEASE_TICKS = 2;

    /**
     * How far past the plane the entity has to go to count as "on the other side". Without it, the tiny
     * jitter of a standing player would unlock the portal and send him back.
     */
    private static final double UNLOCK_DISTANCE = 0.05;

    private static final org.slf4j.Logger IPEXIT_LOGGER =
        org.slf4j.LoggerFactory.getLogger("IPEXIT");

    private record Lock(
        ResourceKey<Level> dimension,
        Vec3 planePoint,
        Vec3 planeNormal,
        int arrivalSide
    ) {}

    private static final Map<Entity, Lock> LOCKS = new WeakHashMap<>();

    private PortalTeleportLock() {}

    /**
     * Call right after the entity has been placed on the other side.
     *
     * @param arrivalPoint  a point of the destination plane (the mapped eye position)
     * @param planeNormal   the direction the entity leaves the destination portal to
     * @param arrivalSide   +1 when the entity is on the normal side of the plane, -1 otherwise
     */
    public static void arm(
        Entity entity, ResourceKey<Level> dimension, Vec3 arrivalPoint, Vec3 planeNormal, int arrivalSide
    ) {
        Vec3 normal = planeNormal.lengthSqr() < 1.0E-8 ? new Vec3(0, 1, 0) : planeNormal.normalize();
        int side = arrivalSide >= 0 ? 1 : -1;

        // The side of the plane is measured from the centre of the body, not from the eye: the eye is
        // 0.35 block lower when the player crouches, so an eye based test changes with the pose. The
        // arrival point is moved along the normal so that the centre sits exactly on the plane.
        Vec3 centre = getBodyCentre(entity);
        Vec3 planePoint = centre.subtract(normal.scale(centre.subtract(arrivalPoint).dot(normal)));

        LOCKS.put(entity, new Lock(dimension, planePoint, normal, side));
        entity.setPortalCooldown(RELEASE_TICKS);

        IPEXIT_LOGGER.info(
            "IPEXIT lock arm entity={} dim={} planePoint={} normal={} side={} cooldown={}",
            entity.getType(), dimension.identifier(), arrivalPoint, normal, side, entity.getPortalCooldown()
        );
    }

    /**
     * @return true if a teleport of this entity must be ignored right now
     */
    public static boolean isLocked(@Nullable Entity entity) {
        if (entity == null) {
            return false;
        }

        Lock lock = LOCKS.get(entity);

        if (lock == null) {
            return entity.isOnPortalCooldown();
        }

        if (entity.level().dimension() != lock.dimension()) {
            release(entity, "left the dimension");
            return entity.isOnPortalCooldown();
        }

        double signedDistance = getBodyCentre(entity).subtract(lock.planePoint()).dot(lock.planeNormal());
        boolean onArrivalSide = lock.arrivalSide() > 0
            ? signedDistance > -UNLOCK_DISTANCE
            : signedDistance < UNLOCK_DISTANCE;

        if (!onArrivalSide) {
            release(entity, "other side, signedDistance=" + String.format("%.3f", signedDistance));
            return entity.isOnPortalCooldown();
        }

        return true;
    }

    private static Vec3 getBodyCentre(Entity entity) {
        return entity.getBoundingBox().getCenter();
    }

    private static void release(Entity entity, String reason) {
        LOCKS.remove(entity);
        IPEXIT_LOGGER.info(
            "IPEXIT lock release entity={} reason={} centre={}", entity.getType(), reason, getBodyCentre(entity)
        );
    }

    /**
     * For the log: what the lock holds, if anything.
     */
    public static String describe(Entity entity) {
        Lock lock = LOCKS.get(entity);
        if (lock == null) {
            return "cooldown=" + entity.getPortalCooldown();
        }
        double signedDistance = getBodyCentre(entity).subtract(lock.planePoint()).dot(lock.planeNormal());
        return "side=" + lock.arrivalSide() + " signedDistance=" + String.format("%.3f", signedDistance)
            + " cooldown=" + entity.getPortalCooldown();
    }
}
