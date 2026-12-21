/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Destination-side image bodies for straddling Sable sub-levels: the part of the hull behind
 * the portal plane exists as dynamic boxes in the destination physics scene, and their contact
 * corrections are fed back to the real body in the source dimension.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.object.box.BoxPhysicsObject;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Each straddling (ship, portal) pair gets destination-side image boxes built from the real hull:
 * <ul>
 *     <li>The occupied blocks of the sub-level are merged into a small set of local boxes (one per
 *     solid section, so a hollow or L-shaped hull keeps its real shape). Each block box is clipped
 *     against the exact portal opening in the portal's own frame (two lateral planes, two height
 *     planes and the portal plane), then mapped through the portal to the destination dimension.
 *     This is exact for rotated and tilted portals, not a world-axis bounding box.</li>
 *     <li>Every clipped box is a dynamic Sable {@link BoxPhysicsObject} in the destination physics
 *     pipeline, so destination terrain colliders push it where the real hull part would touch.</li>
 *     <li>Before every destination physics step the boxes start at the mapped source pose and
 *     velocity. After the step, the strongest deviation from the mapped free trajectory is the
 *     destination contact correction: it is mapped back and applied to the real sub-level body,
 *     then the images are rebuilt at the corrected pose for the next tick.</li>
 * </ul>
 * No native change is needed; everything uses the public Sable physics API.
 */
public final class IPSableStraddleImages {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double POSITION_EPS = 1.0e-4;
    private static final double VELOCITY_EPS = 1.0e-3;
    private static final double MAX_CORRECTION = 0.5;
    private static final double CONTACT_OFFSET = 0.01;
    private static final double POSITION_SLOP = 0.03;
    private static final double POSITION_GAIN = 0.5;
    private static final long STATE_LOG_INTERVAL = 20;
    private static final int MAX_IMAGE_BOXES = 64;

    private static final Map<Key, Image> IMAGES = new HashMap<>();
    /** Sessions that had a contact correction recently, for the contact log. */
    private static final Set<Key> CONTACT_LOGGED = new HashSet<>();

    private record Key(UUID ship, UUID portal) {
    }

    private static final class ImageBox {
        BoxPhysicsObject box;
        Pose3d startPose = new Pose3d();
        Vector3d startPos = new Vector3d();
        Quaterniond startOrientation = new Quaterniond();
        Vector3d startLinear = new Vector3d();
        Vector3d startAngular = new Vector3d();
    }

    private static final class Image {
        final List<ImageBox> boxes = new ArrayList<>();
        SubLevelPhysicsSystem owner;
        boolean hadPose = false;
        final Vector3d gravity = new Vector3d();
        final Vector3d pendingPos = new Vector3d();
        long lastContactLogTick = -1000;
        long lastStateLogTick = -1000;
        int lastBoxCount = -1;
    }

    private record LocalBox(int x1, int y1, int z1, int x2, int y2, int z2) {
    }

    private record DestBox(Vec3 center, Vector3d half, Quaterniond orientation) {
    }

    private static final class Plane {
        final double nx, ny, nz, c;

        Plane(double nx, double ny, double nz, double c) {
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            this.c = c;
        }

        double distance(Vec3 p) {
            return nx * p.x + ny * p.y + nz * p.z + c;
        }
    }

    private IPSableStraddleImages() {
    }

    public static void clearState() {
        for (Image image : IMAGES.values()) {
            destroyBoxes(image);
        }
        IMAGES.clear();
        CONTACT_LOGGED.clear();
    }

    public static void removeShip(UUID shipId) {
        IMAGES.entrySet().removeIf(entry -> {
            if (entry.getKey().ship().equals(shipId)) {
                destroyBoxes(entry.getValue());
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
                destroyBoxes(entry.getValue());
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
        if (image.boxes.isEmpty() || !image.hadPose) {
            return;
        }
        PhysicsPipeline destPipeline = destContainer.physicsSystem().getPipeline();
        Quaterniond rotation = portalRotation(portal);
        Quaterniond inverse = rotation == null ? new Quaterniond() : new Quaterniond(rotation).conjugate();
        final double dt = 1.0 / 20.0;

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

        // Compare every image box against the trajectory it would follow with no destination contact
        // (semi-implicit Euler with the destination gravity), so only destination contacts count.
        // The strongest correction wins: the deepest contact must stop the whole hull.
        Vector3d bestDeltaPos = null;
        Vector3d bestDeltaLinear = null;
        Vector3d bestDeltaAngular = null;
        Vector3d bestRotVec = null;
        double bestScore = 0.0;
        int contacts = 0;
        for (ImageBox imageBox : image.boxes) {
            BoxPhysicsObject box = imageBox.box;
            if (box == null || !box.isActive()) {
                continue;
            }
            try {
                box.updatePose();
            } catch (Throwable ignored) {
                continue;
            }
            Pose3d imagePose = new Pose3d(box.getPose());
            Vector3d imageLinear = new Vector3d();
            Vector3d imageAngular = new Vector3d();
            try {
                destPipeline.getLinearVelocity(box, imageLinear);
                destPipeline.getAngularVelocity(box, imageAngular);
            } catch (Throwable ignored) {
            }

            Vector3d freeVel = new Vector3d(imageBox.startLinear).add(new Vector3d(image.gravity).mul(dt));
            Vector3d mappedPos = new Vector3d(imageBox.startPos)
                .add(new Vector3d(imageBox.startLinear).mul(dt))
                .add(new Vector3d(image.gravity).mul(0.5 * dt * dt));
            Quaterniond mappedOrientation = new Quaterniond(imageBox.startOrientation);
            Quaterniond freeRotation = new Quaterniond().rotationXYZ(
                imageBox.startAngular.x * dt, imageBox.startAngular.y * dt, imageBox.startAngular.z * dt
            );
            mappedOrientation.premul(freeRotation);

            Vector3d deltaPos = new Vector3d(imagePose.position()).sub(mappedPos);
            Vector3d deltaLinear = new Vector3d(imageLinear).sub(freeVel);
            Vector3d deltaAngular = new Vector3d(imageAngular).sub(imageBox.startAngular);
            Quaterniond deltaRot = new Quaterniond(imagePose.orientation()).mul(new Quaterniond(mappedOrientation).conjugate());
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
                continue;
            }
            contacts++;
            double score = deltaPos.length() + deltaLinear.length() * 0.05 + rotVec.length() * 0.05;
            if (score > bestScore) {
                bestScore = score;
                bestDeltaPos = deltaPos;
                bestDeltaLinear = deltaLinear;
                bestDeltaAngular = deltaAngular;
                bestRotVec = rotVec;
            }
        }

        if (bestDeltaPos == null) {
            CONTACT_LOGGED.remove(key);
            image.pendingPos.zero();
            return;
        }
        Vector3d rawSrcCorrection = rotate(inverse, new Vector3d(bestDeltaPos));
        Vector3d srcLinCorrection = rotate(inverse, new Vector3d(bestDeltaLinear));
        Vector3d srcAngCorrection = rotate(inverse, new Vector3d(bestDeltaAngular));

        // Rapier-style contact skin: small resting penetrations stay below POSITION_SLOP and are carried by
        // velocity feedback only. Larger penetration is corrected softly and the residual stays bounded,
        // so source and destination image cannot drift apart or jump when the hull slows down.
        image.pendingPos.add(rawSrcCorrection);
        Vector3d applyPos = new Vector3d();
        if (image.pendingPos.length() > POSITION_SLOP) {
            applyPos.set(image.pendingPos);
            Vector3d keep = new Vector3d(applyPos).normalize().mul(POSITION_SLOP);
            applyPos.sub(keep).mul(POSITION_GAIN);
            if (applyPos.length() > MAX_CORRECTION) {
                applyPos.mul(MAX_CORRECTION / applyPos.length());
            }
            image.pendingPos.sub(applyPos);
        }

        boolean moved = applyPos.lengthSquared() > 1.0e-18;
        boolean rotated = srcAngCorrection.lengthSquared() > 1.0e-10;
        try {
            PhysicsPipeline srcPipeline = srcContainer.physicsSystem().getPipeline();
            if (moved || rotated) {
                Vector3d newPos = new Vector3d(sub.logicalPose().position()).add(applyPos);
                Quaterniond newOrient = new Quaterniond(sub.logicalPose().orientation());
                if (rotated) {
                    newOrient.premul(new Quaterniond().rotationXYZ(
                        srcAngCorrection.x * dt, srcAngCorrection.y * dt, srcAngCorrection.z * dt
                    ));
                }
                srcPipeline.teleport(sub, newPos, newOrient);
                sub.logicalPose().position().set(newPos);
                sub.logicalPose().orientation().set(newOrient);
                sub.updateBoundingBox();
            }
            srcPipeline.addLinearAndAngularVelocity(sub, srcLinCorrection, srcAngCorrection);
            srcPipeline.wakeUp(sub);
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] applying destination contact correction failed: {}", e.toString());
        }
        boolean strongImpact = srcLinCorrection.length() > 0.5 || applyPos.length() > 0.05;
        if (CONTACT_LOGGED.add(key) || strongImpact || tick - image.lastContactLogTick >= 20) {
            image.lastContactLogTick = tick;
            LOGGER.info(
                "[IPShipPortal] straddle image contact for ship {} via portal {}: {} of {} boxes touched, correction pos {} (raw {}) vel {} pending {}",
                key.ship(), portal.getUUID(), contacts, image.boxes.size(),
                applyPos, rawSrcCorrection, srcLinCorrection, image.pendingPos
            );
        }
        if (tick - image.lastStateLogTick >= STATE_LOG_INTERVAL) {
            image.lastStateLogTick = tick;
            Vector3d srcPos = new Vector3d(sub.logicalPose().position());
            Vector3d imgPos = new Vector3d();
            Vector3d imgVel = new Vector3d();
            if (!image.boxes.isEmpty() && image.boxes.get(0).box != null) {
                try {
                    image.boxes.get(0).box.updatePose();
                    imgPos.set(image.boxes.get(0).box.getPose().position());
                    destPipeline.getLinearVelocity(image.boxes.get(0).box, imgVel);
                } catch (Throwable ignored) {
                }
            }
            LOGGER.info(
                "[IPShipPortal] straddle state ship {} via portal {}: source pos {} image pos {} source vel {} image vel {} pending {} corrected {}",
                key.ship(), portal.getUUID(), srcPos, imgPos, sourceLinear, imgVel, image.pendingPos, moved
            );
        }
    }

    /**
     * Rebuilds the image boxes for the next destination physics step: the occupied block boxes of
     * the ship hull, clipped against the exact portal opening in the portal's frame and mapped
     * through the portal at the mapped source pose with the mapped source velocity.
     */
    private static void createImageForNextTick(
        Key key, ServerSubLevel sub, Portal portal, ServerSubLevelContainer destContainer, Image image
    ) {
        Quaterniond rotation = portalRotation(portal);
        Quaterniond portalBasis = portalBasis(portal);
        List<DestBox> destBoxes = buildDestinationBoxes(sub, portal, rotation, portalBasis);
        if (destBoxes.isEmpty()) {
            destroyBoxes(image);
            image.hadPose = false;
            return;
        }
        if (destBoxes.size() > MAX_IMAGE_BOXES) {
            destBoxes = destBoxes.subList(0, MAX_IMAGE_BOXES);
        }
        double totalMass;
        try {
            totalMass = Math.max(1.0, sub.getMassTracker().getMass());
        } catch (Throwable e) {
            totalMass = 10.0;
        }
        double totalVolume = 0.0;
        for (DestBox destBox : destBoxes) {
            totalVolume += 8.0 * destBox.half.x * destBox.half.y * destBox.half.z;
        }
        if (totalVolume <= 0.0) {
            totalVolume = destBoxes.size();
        }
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

        try {
            SubLevelPhysicsSystem owner = destContainer.physicsSystem();
            PhysicsPipeline destPipeline = owner.getPipeline();
            Vector3d gravity = DimensionPhysicsData.getGravity(owner.getLevel());
            boolean sameShape = image.owner == owner && image.hadPose && sameShape(image, destBoxes);
            if (sameShape) {
                // source -> image: keep the persistent destination boxes exactly at the mapped source
                // pose and velocity before the next destination step, so both sides share one state.
                for (int i = 0; i < destBoxes.size(); i++) {
                    DestBox destBox = destBoxes.get(i);
                    ImageBox imageBox = image.boxes.get(i);
                    BoxPhysicsObject box = imageBox.box;
                    if (box == null || !box.isActive()) {
                        sameShape = false;
                        break;
                    }
                    Vector3d pos = new Vector3d(destBox.center.x, destBox.center.y, destBox.center.z);
                    destPipeline.teleport(box, pos, destBox.orientation);
                    destPipeline.resetVelocity(box);
                    destPipeline.addLinearAndAngularVelocity(box, mappedLinear, mappedAngular);
                    destPipeline.wakeUp(box);
                    box.updatePose();
                    imageBox.startPos.set(pos);
                    imageBox.startOrientation.set(destBox.orientation);
                    imageBox.startLinear.set(mappedLinear);
                    imageBox.startAngular.set(mappedAngular);
                    imageBox.startPose.position().set(pos);
                    imageBox.startPose.orientation().set(destBox.orientation);
                }
                if (sameShape) {
                    image.gravity.set(gravity);
                    image.hadPose = true;
                    return;
                }
            }
            destroyBoxes(image);
            image.boxes.clear();
            image.pendingPos.zero();
            image.owner = owner;
            for (DestBox destBox : destBoxes) {
                double volume = 8.0 * destBox.half.x * destBox.half.y * destBox.half.z;
                double mass = Math.max(0.25, totalMass * volume / totalVolume);
                Pose3d imagePose = new Pose3d();
                imagePose.position().set(destBox.center.x, destBox.center.y, destBox.center.z);
                imagePose.orientation().set(destBox.orientation);
                Vector3d halfWithSkin = new Vector3d(
                    destBox.half.x + CONTACT_OFFSET,
                    destBox.half.y + CONTACT_OFFSET,
                    destBox.half.z + CONTACT_OFFSET
                );
                BoxPhysicsObject box = new BoxPhysicsObject(imagePose, halfWithSkin, mass);
                owner.addObject(box);
                destPipeline.resetVelocity(box);
                destPipeline.addLinearAndAngularVelocity(box, mappedLinear, mappedAngular);
                destPipeline.wakeUp(box);
                ImageBox imageBox = new ImageBox();
                imageBox.box = box;
                imageBox.startPose = imagePose;
                imageBox.startPos.set(imagePose.position());
                imageBox.startOrientation.set(imagePose.orientation());
                imageBox.startLinear.set(mappedLinear);
                imageBox.startAngular.set(mappedAngular);
                image.boxes.add(imageBox);
            }
            image.gravity.set(gravity);
            image.hadPose = true;
            if (image.lastBoxCount != destBoxes.size()) {
                image.lastBoxCount = destBoxes.size();
                LOGGER.info(
                    "[IPShipPortal] straddle image for ship {} via portal {}: {} destination boxes (contact offset {})",
                    key.ship(), portal.getUUID(), destBoxes.size(), CONTACT_OFFSET
                );
            }
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] creating straddle image boxes failed: {}", e.toString());
            destroyBoxes(image);
            image.hadPose = false;
        }
    }

    /**
     * Builds the destination boxes from the real block hull of the sub-level. Each merged local
     * box is transformed to its world OBB, clipped against the portal opening in portal-local
     * coordinates (lateral, height and plane half-spaces), then mapped to the destination.
     */
    private static List<DestBox> buildDestinationBoxes(
        ServerSubLevel sub, Portal portal, Quaterniond rotation, Quaterniond portalBasis
    ) {
        List<LocalBox> localBoxes = collectLocalBoxes(sub);
        if (localBoxes.isEmpty()) {
            return List.of();
        }
        Pose3d pose = new Pose3d(sub.logicalPose());
        Quaterniond subOrientation = new Quaterniond(pose.orientation());
        Vector3d scale = new Vector3d(pose.scale());

        double halfW = portal.getWidth() * 0.5;
        double halfH = portal.getHeight() * 0.5;
        List<Plane> planes = List.of(
            new Plane(1, 0, 0, -halfW),
            new Plane(-1, 0, 0, -halfW),
            new Plane(0, 1, 0, -halfH),
            new Plane(0, -1, 0, -halfH),
            new Plane(0, 0, 1, 0)
        );
        Quaterniond destOrientation = rotation == null
            ? new Quaterniond(portalBasis)
            : new Quaterniond(rotation).mul(portalBasis);

        List<DestBox> result = new ArrayList<>();
        for (LocalBox localBox : localBoxes) {
            double cx = (localBox.x1 + localBox.x2 + 1) * 0.5;
            double cy = (localBox.y1 + localBox.y2 + 1) * 0.5;
            double cz = (localBox.z1 + localBox.z2 + 1) * 0.5;
            double hx = (localBox.x2 - localBox.x1 + 1) * 0.5 * scale.x;
            double hy = (localBox.y2 - localBox.y1 + 1) * 0.5 * scale.z;
            double hz = (localBox.z2 - localBox.z1 + 1) * 0.5 * scale.y;
            // plot axes are X, Y (vertical), Z; pose.scale() is (x, y, z)
            hy = (localBox.y2 - localBox.y1 + 1) * 0.5 * scale.y;
            hz = (localBox.z2 - localBox.z1 + 1) * 0.5 * scale.z;
            if (hx <= 0 || hy <= 0 || hz <= 0) {
                continue;
            }
            Vector3d worldCenter = pose.transformPosition(new Vector3d(cx, cy, cz));
            Vec3[] localCorners = new Vec3[8];
            for (int i = 0; i < 8; i++) {
                double sx = (i & 1) == 0 ? -hx : hx;
                double sy = (i & 2) == 0 ? -hy : hy;
                double sz = (i & 4) == 0 ? -hz : hz;
                Vector3d offset = new Vector3d(sx, sy, sz);
                subOrientation.transform(offset);
                Vec3 worldCorner = new Vec3(
                    worldCenter.x + offset.x, worldCenter.y + offset.y, worldCenter.z + offset.z
                );
                localCorners[i] = portal.transformFromWorldToPortalLocal(worldCorner);
            }
            List<Vec3> clipped = clipLocalBoxToOpening(localCorners, planes);
            if (clipped.isEmpty()) {
                continue;
            }
            double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
            for (Vec3 p : clipped) {
                minX = Math.min(minX, p.x);
                maxX = Math.max(maxX, p.x);
                minY = Math.min(minY, p.y);
                maxY = Math.max(maxY, p.y);
                minZ = Math.min(minZ, p.z);
                maxZ = Math.max(maxZ, p.z);
            }
            double sizeX = maxX - minX;
            double sizeY = maxY - minY;
            double sizeZ = maxZ - minZ;
            if (sizeX <= 1.0e-3 || sizeY <= 1.0e-3 || sizeZ <= 1.0e-3) {
                continue;
            }
            Vec3 localCenter = new Vec3(
                (minX + maxX) * 0.5, (minY + maxY) * 0.5, (minZ + maxZ) * 0.5
            );
            Vec3 sourceWorldCenter = portal.transformFromPortalLocalToWorld(localCenter);
            Vec3 mappedCenter = portal.transformPoint(sourceWorldCenter);
            result.add(new DestBox(
                mappedCenter,
                new Vector3d(Math.max(sizeX * 0.5, 0.05), Math.max(sizeY * 0.5, 0.05), Math.max(sizeZ * 0.5, 0.05)),
                destOrientation
            ));
        }
        return result;
    }

    /** Clips the convex box (8 corners in portal-local space) against the opening half-spaces. */
    private static List<Vec3> clipLocalBoxToOpening(Vec3[] corners, List<Plane> planes) {
        List<List<Vec3>> faces = new ArrayList<>();
        faces.add(List.of(corners[0], corners[2], corners[6], corners[4]));
        faces.add(List.of(corners[1], corners[5], corners[7], corners[3]));
        faces.add(List.of(corners[0], corners[4], corners[5], corners[1]));
        faces.add(List.of(corners[2], corners[3], corners[7], corners[6]));
        faces.add(List.of(corners[0], corners[1], corners[3], corners[2]));
        faces.add(List.of(corners[4], corners[6], corners[7], corners[5]));
        for (Plane plane : planes) {
            List<List<Vec3>> next = new ArrayList<>();
            for (List<Vec3> face : faces) {
                List<Vec3> clipped = clipPolygon(face, plane);
                if (clipped.size() >= 3) {
                    next.add(clipped);
                }
            }
            faces = next;
            if (faces.isEmpty()) {
                return List.of();
            }
        }
        List<Vec3> vertices = new ArrayList<>();
        for (List<Vec3> face : faces) {
            for (Vec3 p : face) {
                boolean duplicate = false;
                for (Vec3 existing : vertices) {
                    if (existing.distanceToSqr(p) < 1.0e-12) {
                        duplicate = true;
                        break;
                    }
                }
                if (!duplicate) {
                    vertices.add(p);
                }
            }
        }
        return vertices;
    }

    private static List<Vec3> clipPolygon(List<Vec3> polygon, Plane plane) {
        List<Vec3> output = new ArrayList<>();
        int size = polygon.size();
        for (int i = 0; i < size; i++) {
            Vec3 a = polygon.get(i);
            Vec3 b = polygon.get((i + 1) % size);
            double da = plane.distance(a);
            double db = plane.distance(b);
            boolean inA = da <= 0.0;
            boolean inB = db <= 0.0;
            if (inA) {
                output.add(a);
            }
            if (inA != inB) {
                double t = da / (da - db);
                output.add(new Vec3(
                    a.x + (b.x - a.x) * t,
                    a.y + (b.y - a.y) * t,
                    a.z + (b.z - a.z) * t
                ));
            }
        }
        return output;
    }

    /**
     * Collects the occupied blocks of the sub-level plot and merges them greedily into local boxes,
     * so solid or stepped hulls become a small number of boxes that keep their real shape.
     */
    private static List<LocalBox> collectLocalBoxes(ServerSubLevel sub) {
        Set<BlockPos> blocks = new HashSet<>();
        try {
            LevelPlot plot = sub.getPlot();
            for (PlotChunkHolder holder : plot.getLoadedChunks()) {
                LevelChunk chunk = holder.getChunk();
                if (chunk == null) {
                    continue;
                }
                ChunkPos chunkPos = chunk.getPos();
                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    LevelChunkSection section = sections[i];
                    if (section == null || section.hasOnlyAir()) {
                        continue;
                    }
                    int minY = chunk.getSectionYFromSectionIndex(i) << 4;
                    for (int x = 0; x < 16; x++) {
                        for (int y = 0; y < 16; y++) {
                            for (int z = 0; z < 16; z++) {
                                BlockState state = section.getBlockState(x, y, z);
                                if (!state.isAir()) {
                                    blocks.add(new BlockPos(
                                        chunkPos.getMinBlockX() + x, minY + y, chunkPos.getMinBlockZ() + z
                                    ));
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] reading sub-level hull blocks failed: {}", e.toString());
            return List.of();
        }
        List<LocalBox> boxes = new ArrayList<>();
        Set<BlockPos> remaining = new HashSet<>(blocks);
        while (!remaining.isEmpty()) {
            BlockPos start = null;
            for (BlockPos pos : remaining) {
                if (start == null || pos.asLong() < start.asLong()) {
                    start = pos;
                }
            }
            int x1 = start.getX(), y1 = start.getY(), z1 = start.getZ();
            int x2 = x1;
            while (remaining.contains(new BlockPos(x2 + 1, y1, z1))) {
                x2++;
            }
            int z2 = z1;
            zLoop:
            while (true) {
                for (int x = x1; x <= x2; x++) {
                    if (!remaining.contains(new BlockPos(x, y1, z2 + 1))) {
                        break zLoop;
                    }
                }
                z2++;
            }
            int y2 = y1;
            yLoop:
            while (true) {
                for (int x = x1; x <= x2; x++) {
                    for (int z = z1; z <= z2; z++) {
                        if (!remaining.contains(new BlockPos(x, y2 + 1, z))) {
                            break yLoop;
                        }
                    }
                }
                y2++;
            }
            for (int x = x1; x <= x2; x++) {
                for (int y = y1; y <= y2; y++) {
                    for (int z = z1; z <= z2; z++) {
                        remaining.remove(new BlockPos(x, y, z));
                    }
                }
            }
            boxes.add(new LocalBox(x1, y1, z1, x2, y2, z2));
        }
        return boxes;
    }

    /** Same clipped box count and half extents means the persistent boxes can be teleported instead of rebuilt. */
    private static boolean sameShape(Image image, List<DestBox> destBoxes) {
        if (image.boxes.size() != destBoxes.size()) {
            return false;
        }
        for (int i = 0; i < destBoxes.size(); i++) {
            ImageBox imageBox = image.boxes.get(i);
            DestBox destBox = destBoxes.get(i);
            if (imageBox.box == null || !imageBox.box.isActive()) {
                return false;
            }
            Vector3d half = new Vector3d(imageBox.box.getHalfExtents());
            if (Math.abs(half.x - (destBox.half.x + CONTACT_OFFSET)) > 1.0e-3
                || Math.abs(half.y - (destBox.half.y + CONTACT_OFFSET)) > 1.0e-3
                || Math.abs(half.z - (destBox.half.z + CONTACT_OFFSET)) > 1.0e-3) {
                return false;
            }
            Quaterniond oldOrient = new Quaterniond(imageBox.startOrientation);
            double dot = Math.abs(oldOrient.dot(destBox.orientation));
            if (dot < 0.9999) {
                return false;
            }
        }
        return true;
    }

    private static void destroy(Key key, Image image) {
        destroyBoxes(image);
    }

    private static void destroyBoxes(Image image) {
        if (image.boxes.isEmpty()) {
            return;
        }
        List<ImageBox> boxes = new ArrayList<>(image.boxes);
        image.boxes.clear();
        SubLevelPhysicsSystem owner = image.owner;
        image.owner = null;
        for (ImageBox imageBox : boxes) {
            BoxPhysicsObject box = imageBox.box;
            imageBox.box = null;
            if (box == null) {
                continue;
            }
            try {
                if (owner != null) {
                    owner.removeObject(box);
                } else {
                    box.onRemoved();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    /** Removes images of ships that no longer exist in any level. */
    public static void retainShips(Set<UUID> seen) {
        IMAGES.entrySet().removeIf(entry -> {
            if (!seen.contains(entry.getKey().ship())) {
                destroyBoxes(entry.getValue());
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

    /** Orientation of the portal plane frame (axisW, axisH, normal) in the source world. */
    private static Quaterniond portalBasis(Portal portal) {
        Vec3 w = portal.getAxisW();
        Vec3 h = portal.getAxisH();
        Vec3 n = portal.getNormal();
        Matrix3d m = new Matrix3d(
            w.x, h.x, n.x,
            w.y, h.y, n.y,
            w.z, h.z, n.z
        );
        return new Quaterniond().setFromNormalized(m);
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
