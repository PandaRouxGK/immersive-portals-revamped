/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Destination-side image bodies for straddling Sable sub-levels: the part of the hull behind
 * the portal plane exists as a dynamic box in the destination physics scene, and its contact
 * corrections are fed back to the real body in the source dimension.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.object.box.BoxPhysicsObject;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Each straddling (ship, portal) pair gets one destination-side image box:
 * <ul>
 *     <li>The box is the part of the ship hull that is behind the portal plane (clipped at the
 *     plane), mapped through the portal to the destination dimension. It is a dynamic Sable
 *     {@link BoxPhysicsObject} in the destination physics pipeline, so the destination terrain
 *     colliders (uploaded around the image by Sable's physics chunk tickets) push it.</li>
 *     <li>Before every destination physics step the box starts at the mapped source pose and
 *     velocity. After the step its deviation from the mapped source pose and velocity is the
 *     destination contact correction: that correction is mapped back and applied to the real
 *     sub-level body in the source dimension, then the image is rebuilt at the corrected pose
 *     for the next tick.</li>
 * </ul>
 * No native change is needed; everything uses the public Sable physics API.
 */
public final class IPSableStraddleImages {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double POSITION_EPS = 1.0e-4;
    private static final double VELOCITY_EPS = 1.0e-3;
    private static final double MAX_CORRECTION = 1.5;

    private static final Map<Key, Image> IMAGES = new HashMap<>();
    /** Sessions that had a contact correction recently, for the contact log. */
    private static final Set<Key> CONTACT_LOGGED = new HashSet<>();

    private record Key(UUID ship, UUID portal) {
    }

    private static final class Image {
        BoxPhysicsObject box;
        SubLevelPhysicsSystem owner;
        boolean hadPose = false;
        final Vector3d startPos = new Vector3d();
        final Quaterniond startOrientation = new Quaterniond();
        final Vector3d startLinear = new Vector3d();
        final Vector3d startAngular = new Vector3d();
        final Vector3d gravity = new Vector3d();
        long lastContactLogTick = -1000;
    }

    private IPSableStraddleImages() {
    }

    public static void clearState() {
        IMAGES.clear();
        CONTACT_LOGGED.clear();
    }

    public static void removeShip(UUID shipId) {
        IMAGES.entrySet().removeIf(entry -> {
            if (entry.getKey().ship().equals(shipId)) {
                destroy(entry.getKey(), entry.getValue());
                return true;
            }
            return false;
        });
        CONTACT_LOGGED.removeIf(key -> key.ship().equals(shipId));
    }

    /**
     * Updates the image physics for every ship of a level. {@code straddling} lists the portals the
     * ship currently straddles; images for any other portal of the ship are removed.
     */
    public static void update(
        ServerLevel level, ServerSubLevelContainer container, ServerSubLevel sub,
        java.util.List<Portal> straddling, long tick
    ) {
        UUID shipId = sub.getUniqueId();
        Set<Key> alive = new HashSet<>();
        for (Portal portal : straddling) {
            Key key = new Key(shipId, portal.getUUID());
            alive.add(key);
            ServerLevel destLevel = level.getServer().getLevel(portal.getDestDim());
            if (destLevel == null) {
                continue;
            }
            ServerSubLevelContainer destContainer = SubLevelContainer.getContainer(destLevel);
            if (destContainer == null) {
                continue;
            }
            Image image = IMAGES.get(key);
            if (image != null) {
                stepSession(key, level, container, sub, portal, destLevel, destContainer, image, tick);
            } else {
                IMAGES.put(key, new Image());
            }
            Image current = IMAGES.get(key);
            createImageForNextTick(key, sub, portal, destContainer, current);
        }
        IMAGES.entrySet().removeIf(entry -> {
            if (entry.getKey().ship().equals(shipId) && !alive.contains(entry.getKey())) {
                destroy(entry.getKey(), entry.getValue());
                CONTACT_LOGGED.remove(entry.getKey());
                return true;
            }
            return false;
        });
    }

    private static void stepSession(
        Key key, ServerLevel srcLevel, ServerSubLevelContainer srcContainer, ServerSubLevel sub,
        Portal portal, ServerLevel destLevel, ServerSubLevelContainer destContainer, Image image, long tick
    ) {
        if (image.box == null || !image.box.isActive() || !image.hadPose) {
            return;
        }
        image.box.updatePose();
        Pose3d imagePose = new Pose3d(image.box.getPose());
        PhysicsPipeline destPipeline = destContainer.physicsSystem().getPipeline();
        Vector3d imageLinear = new Vector3d();
        Vector3d imageAngular = new Vector3d();
        try {
            destPipeline.getLinearVelocity(image.box, imageLinear);
            destPipeline.getAngularVelocity(image.box, imageAngular);
        } catch (Throwable ignored) {
        }

        Quaterniond rotation = portalRotation(portal);
        Quaterniond inverse = rotation == null ? new Quaterniond() : new Quaterniond(rotation).conjugate();

        // Compare the image against the trajectory it would follow with no destination contact
        // (semi-implicit Euler with the destination gravity), so only destination contacts count.
        final double dt = 1.0 / 20.0;
        Vector3d freeVel = new Vector3d(image.startLinear).add(new Vector3d(image.gravity).mul(dt));
        // Rapier's measured free step displaces by v0*dt + 0.5*g*dt^2 and ends at v0 + g*dt.
        Vector3d mappedPos = new Vector3d(image.startPos)
            .add(new Vector3d(image.startLinear).mul(dt))
            .add(new Vector3d(image.gravity).mul(0.5 * dt * dt));
        Vector3d sourceLinear = new Vector3d();
        Vector3d sourceAngular = new Vector3d();
        try {
            RigidBodyHandle handle = RigidBodyHandle.of(sub);
            if (handle != null) {
                handle.getLinearVelocity(sourceLinear);
                handle.getAngularVelocity(sourceAngular);
            }
        } catch (Throwable ignored) {
        }
        Vector3d mappedLinear = rotate(rotation, new Vector3d(sourceLinear));
        Vector3d mappedAngular = rotate(rotation, new Vector3d(sourceAngular));
        Quaterniond mappedOrientation = new Quaterniond(image.startOrientation);
        Quaterniond freeRotation = new Quaterniond().rotationXYZ(
            image.startAngular.x * dt, image.startAngular.y * dt, image.startAngular.z * dt
        );
        mappedOrientation.premul(freeRotation);

        Vector3d deltaPos = new Vector3d(imagePose.position()).sub(mappedPos);
        Vector3d deltaLinear = new Vector3d(imageLinear).sub(freeVel);
        Vector3d deltaAngular = new Vector3d(imageAngular).sub(image.startAngular);
        Quaterniond deltaRot = new Quaterniond(imagePose.orientation()).mul(new Quaterniond(mappedOrientation).conjugate());
        // angle axis of the orientation error (small angles): local rotation vector in destination
        Vector3d rotVec = new Vector3d(deltaRot.x, deltaRot.y, deltaRot.z);
        if (deltaRot.w < 0) {
            rotVec.mul(-1.0);
        }
        rotVec.mul(2.0);

        boolean contact = deltaPos.length() > POSITION_EPS
            || deltaLinear.length() > VELOCITY_EPS
            || deltaAngular.length() > VELOCITY_EPS
            || rotVec.length() > 0.01;
        if (!contact) {
            CONTACT_LOGGED.remove(key);
            return;
        }
        if (deltaPos.length() > MAX_CORRECTION) {
            deltaPos.mul(MAX_CORRECTION / deltaPos.length());
        }
        Vector3d srcCorrection = rotate(inverse, new Vector3d(deltaPos));
        Vector3d srcLinCorrection = rotate(inverse, new Vector3d(deltaLinear));
        Vector3d srcAngCorrection = rotate(inverse, new Vector3d(deltaAngular));
        Vector3d srcRotCorrection = rotate(inverse, rotVec);

        try {
            PhysicsPipeline srcPipeline = srcContainer.physicsSystem().getPipeline();
            Vector3d newPos = new Vector3d(sub.logicalPose().position()).add(srcCorrection);
            Quaterniond newOrient = new Quaterniond(sub.logicalPose().orientation());
            srcPipeline.teleport(sub, newPos, newOrient);
            srcPipeline.addLinearAndAngularVelocity(sub, srcLinCorrection, srcAngCorrection);
            srcPipeline.wakeUp(sub);
            sub.logicalPose().position().set(newPos);
            if (Math.abs(deltaPos.x) + Math.abs(deltaPos.y) + Math.abs(deltaPos.z) > POSITION_EPS) {
                // keep the source render/search pose in step with the corrected body
                sub.updateBoundingBox();
            }
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] applying destination contact correction failed: {}", e.toString());
        }
        boolean strongImpact = deltaLinear.length() > 0.5 || deltaPos.length() > 0.02;
        if (CONTACT_LOGGED.add(key) || strongImpact || tick - image.lastContactLogTick >= 20) {
            image.lastContactLogTick = tick;
            LOGGER.info(
                "[IPShipPortal] straddle image contact for ship {} via portal {}: destination correction pos {} vel {}",
                key.ship(), portal.getUUID(), srcCorrection, srcLinCorrection
            );
        }
    }

    /**
     * Rebuilds the image box for the next destination physics step: the part of the ship hull that is
     * behind the source portal plane, mapped through the portal and placed at the mapped source pose
     * with the mapped source velocity.
     */
    private static void createImageForNextTick(
        Key key, ServerSubLevel sub, Portal portal, ServerSubLevelContainer destContainer, Image image
    ) {
        destroyBox(image);
        image.hadPose = false;
        AABB hull = IPSableBridge.worldAabb(sub);
        AABB behind = clipBehindPlane(portal, hull);
        behind = clipToOpening(portal, behind);
        if (behind == null || behind.getXsize() <= 1.0e-3 || behind.getYsize() <= 1.0e-3 || behind.getZsize() <= 1.0e-3) {
            return;
        }
        Quaterniond rotation = portalRotation(portal);
        Vec3 mappedCenter = portal.transformPoint(behind.getCenter());
        Pose3d imagePose = new Pose3d();
        imagePose.position().set(mappedCenter.x, mappedCenter.y, mappedCenter.z);
        if (rotation != null) {
            imagePose.orientation().set(rotation);
        }
        Vector3d half = new Vector3d(
            Math.max(behind.getXsize() * 0.5, 0.05),
            Math.max(behind.getYsize() * 0.5, 0.05),
            Math.max(behind.getZsize() * 0.5, 0.05)
        );
        double mass;
        try {
            mass = Math.max(1.0, sub.getMassTracker().getMass());
        } catch (Throwable e) {
            mass = 10.0;
        }
        try {
            BoxPhysicsObject box = new BoxPhysicsObject(imagePose, half, mass);
            destContainer.physicsSystem().addObject(box);
            image.owner = destContainer.physicsSystem();
            PhysicsPipeline destPipeline = destContainer.physicsSystem().getPipeline();
            Vector3d linear = new Vector3d();
            Vector3d angular = new Vector3d();
            try {
                RigidBodyHandle handle = RigidBodyHandle.of(sub);
                if (handle != null) {
                    handle.getLinearVelocity(linear);
                    handle.getAngularVelocity(angular);
                }
            } catch (Throwable ignored) {
            }
            Vector3d mappedLinear = rotate(rotation, linear);
            Vector3d mappedAngular = rotate(rotation, angular);
            destPipeline.addLinearAndAngularVelocity(box, mappedLinear, mappedAngular);
            destPipeline.wakeUp(box);
            image.box = box;
            image.hadPose = true;
            image.startPos.set(imagePose.position());
            image.startOrientation.set(imagePose.orientation());
            image.startLinear.set(mappedLinear);
            image.startAngular.set(mappedAngular);
            Vector3d gravity = DimensionPhysicsData.getGravity(destContainer.physicsSystem().getLevel());
            image.gravity.set(gravity);
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] creating straddle image box failed: {}", e.toString());
            image.box = null;
        }
    }

    /**
     * Limits the image to the real portal opening window in the portal plane, so destination
     * contacts count only for the part of the hull that passes through the opening and never for
     * the overhang outside the frame. This clips the physics box itself (not only the visuals).
     */
    private static AABB clipToOpening(Portal portal, AABB hull) {
        if (hull == null) {
            return null;
        }
        Vec3 normal = portal.getNormal();
        AABB opening = portal.getBoundingBox();
        double minX = hull.minX, minY = hull.minY, minZ = hull.minZ;
        double maxX = hull.maxX, maxY = hull.maxY, maxZ = hull.maxZ;
        if (Math.abs(normal.x) > 0.99) {
            minY = Math.max(minY, opening.minY);
            maxY = Math.min(maxY, opening.maxY);
            minZ = Math.max(minZ, opening.minZ);
            maxZ = Math.min(maxZ, opening.maxZ);
        } else if (Math.abs(normal.y) > 0.99) {
            minX = Math.max(minX, opening.minX);
            maxX = Math.min(maxX, opening.maxX);
            minZ = Math.max(minZ, opening.minZ);
            maxZ = Math.min(maxZ, opening.maxZ);
        } else if (Math.abs(normal.z) > 0.99) {
            minX = Math.max(minX, opening.minX);
            maxX = Math.min(maxX, opening.maxX);
            minY = Math.max(minY, opening.minY);
            maxY = Math.min(maxY, opening.maxY);
        } else {
            // Non axis-aligned portal: keep the plane clip (coarse approximation).
            return hull;
        }
        if (minX >= maxX || minY >= maxY || minZ >= maxZ) {
            return null;
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static AABB clipBehindPlane(Portal portal, AABB hull) {
        Vec3 origin = portal.getOriginPos();
        Vec3 normal = portal.getNormal();
        double minX = hull.minX, minY = hull.minY, minZ = hull.minZ;
        double maxX = hull.maxX, maxY = hull.maxY, maxZ = hull.maxZ;
        boolean clipped = false;
        if (Math.abs(normal.x) > 0.99) {
            if (normal.x < 0) {
                minX = Math.max(minX, origin.x);
            } else {
                maxX = Math.min(maxX, origin.x);
            }
            clipped = true;
        } else if (Math.abs(normal.y) > 0.99) {
            if (normal.y < 0) {
                minY = Math.max(minY, origin.y);
            } else {
                maxY = Math.min(maxY, origin.y);
            }
            clipped = true;
        } else if (Math.abs(normal.z) > 0.99) {
            if (normal.z < 0) {
                minZ = Math.max(minZ, origin.z);
            } else {
                maxZ = Math.min(maxZ, origin.z);
            }
            clipped = true;
        }
        if (!clipped) {
            // Non axis-aligned portal: keep the whole hull as a coarse approximation.
            return hull;
        }
        if (minX >= maxX || minY >= maxY || minZ >= maxZ) {
            return null;
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static void destroy(Key key, Image image) {
        destroyBox(image);
    }

    private static void destroyBox(Image image) {
        if (image.box == null) {
            return;
        }
        try {
            BoxPhysicsObject box = image.box;
            SubLevelPhysicsSystem owner = image.owner;
            image.box = null;
            image.owner = null;
            if (owner != null) {
                owner.removeObject(box);
            } else {
                box.onRemoved();
            }
        } catch (Throwable ignored) {
        }
    }

    /** Removes images of ships that no longer exist in any level. */
    public static void retainShips(Set<UUID> seen) {
        IMAGES.entrySet().removeIf(entry -> {
            if (!seen.contains(entry.getKey().ship())) {
                destroy(entry.getKey(), entry.getValue());
                CONTACT_LOGGED.remove(entry.getKey());
                return true;
            }
            return false;
        });
    }

    private static Quaterniond portalRotation(Portal portal) {
        try {
            qouteall.q_misc_util.my_util.DQuaternion r = portal.getRotation();
            return r == null ? null : new Quaterniond(r.getX(), r.getY(), r.getZ(), r.getW());
        } catch (Throwable e) {
            return null;
        }
    }

    private static Vector3d rotate(Quaterniond rotation, Vector3d v) {
        if (rotation != null) {
            rotation.transform(v);
        }
        return v;
    }

    private static Quaterniond rotate(Quaterniond rotation, Quaterniond q) {
        if (rotation == null) {
            return q;
        }
        return new Quaterniond(rotation).mul(q);
    }

    private static Vector3d toVector(Vec3 v) {
        return new Vector3d(v.x, v.y, v.z);
    }
}
