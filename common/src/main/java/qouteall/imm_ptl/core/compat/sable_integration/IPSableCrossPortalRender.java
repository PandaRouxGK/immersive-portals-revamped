/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Draws the part of a Sable sub-level that straddles a portal in the destination view:
 * - inside a portal view, transformed section snapshots are added to the view terrain and the
 *   view's own oblique projection clips them at the destination plane;
 * - in the main view of the destination dimension, the geometry is clipped on the CPU against
 *   the exact portal window (lateral, height and plane half-spaces), mapped through the portal
 *   and submitted in the destination terrain list at the mapped pose. No proxy entity is needed.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.render.SablePlotTerrainHooks;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.dispatcher.SubLevelRenderDispatcher;
import dev.ryanhcode.sable.sublevel.render.vanilla.PlotSectionMesh;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.portal.Mirror;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.portalview.PortalViewRenderer;
import qouteall.q_misc_util.my_util.DQuaternion;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registers a {@link SablePlotTerrainHooks.Hook}: it adds destination geometry for Sable
 * sub-levels that straddle a portal.
 */
public final class IPSableCrossPortalRender {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean registered = false;
    private static boolean errorLogged = false;
    private static final Map<UUID, Boolean> MAIN_LOGGED = new ConcurrentHashMap<>();

    private IPSableCrossPortalRender() {
    }

    public static void init() {
        if (registered) {
            return;
        }
        registered = true;
        SablePlotTerrainHooks.register(IPSableCrossPortalRender::addCrossPortalTerrain);
        LOGGER.info("[IPShipPortal] cross-portal Sable sub-level terrain hook registered");
    }

    private static void addCrossPortalTerrain(
        ClientLevel viewLevel, Camera camera, float partialTick, List<PlotSectionMesh.Snapshot> terrain
    ) {
        try {
            Portal extracting = PortalViewRenderer.getExtractingPortal();
            if (extracting != null) {
                addPortalViewTerrain(extracting, viewLevel, camera, partialTick, terrain);
                return;
            }
            addDestinationMainViewTerrain(viewLevel, camera, partialTick, terrain);
        } catch (Throwable e) {
            if (!errorLogged) {
                errorLogged = true;
                LOGGER.warn("[IPShipPortal] cross-portal sub-level render failed: {}", e.toString());
            }
        }
    }

    /**
     * While a portal view extracts the destination level, the source sub-levels are added to that
     * view (the destination view's oblique plane then clips them at the portal plane).
     */
    private static void addPortalViewTerrain(
        Portal portal, ClientLevel viewLevel, Camera camera, float partialTick,
        List<PlotSectionMesh.Snapshot> terrain
    ) {
        if (portal.isRemoved() || !portal.isPortalValid() || portal instanceof Mirror) {
            return;
        }
        if (portal.getDestDim() != viewLevel.dimension()) {
            return;
        }
        Level source = portal.level();
        if (!(source instanceof ClientLevel sourceLevel) || sourceLevel == viewLevel) {
            return;
        }

        ClientSubLevelContainer container = SubLevelContainer.getContainer(sourceLevel);
        if (container == null) {
            return;
        }
        List<ClientSubLevel> straddling = new ArrayList<>();
        for (ClientSubLevel sub : container.getAllSubLevels()) {
            if (sub == null || sub.isRemoved()) {
                continue;
            }
            if (crossesPortalPlane(portal, sub)) {
                straddling.add(sub);
            }
        }
        if (straddling.isEmpty()) {
            return;
        }

        List<PlotSectionMesh.Snapshot> sourceSnapshots =
            SubLevelRenderDispatcher.get().extractTerrain(straddling, camera, partialTick);
        if (sourceSnapshots.isEmpty()) {
            return;
        }

        Vec3 viewCamera = camera.position();
        DQuaternion rotation = portal.getRotation();
        Quaternionf portalRotation = rotation == null ? new Quaternionf() : rotation.toMcQuaternion();
        float portalScale = (float) portal.getScaling();

        for (PlotSectionMesh.Snapshot snapshot : sourceSnapshots) {
            // extract() stores the section origin relative to camera.position(). Adding the view camera
            // cancels the (wrong-dimension) camera offset and gives the source world origin.
            Vec3 sourceOrigin = snapshot.cameraRelativeOrigin().add(viewCamera);
            Vec3 destOrigin = portal.transformPoint(sourceOrigin).subtract(viewCamera);
            Quaternionf orientation = new Quaternionf(portalRotation).mul(snapshot.orientation());
            Vector3f scale = new Vector3f(snapshot.scale()).mul(portalScale);
            terrain.add(new PlotSectionMesh.Snapshot(
                snapshot.mesh(), destOrigin, orientation, scale,
                snapshot.lighting(), snapshot.skyLightScale(), snapshot.extensions()
            ));
        }
    }

    /**
     * In the destination dimension's main view, draw the engaged part of each straddling source
     * sub-level at its mapped pose. Geometry is clipped in the portal frame (two lateral planes,
     * two height planes and the portal plane), so nothing outside the opening or in front of the
     * plane can show up.
     */
    private static void addDestinationMainViewTerrain(
        ClientLevel viewLevel, Camera camera, float partialTick, List<PlotSectionMesh.Snapshot> terrain
    ) {
        ResourceKey<Level> viewDim = viewLevel.dimension();
        for (ClientLevel sourceLevel : ClientWorldLoader.getClientWorlds()) {
            if (sourceLevel == null || sourceLevel == viewLevel) {
                continue;
            }
            ClientSubLevelContainer container = SubLevelContainer.getContainer(sourceLevel);
            if (container == null || container.getAllSubLevels().isEmpty()) {
                continue;
            }
            for (ClientSubLevel sub : new ArrayList<>(container.getAllSubLevels())) {
                if (sub == null || sub.isRemoved()) {
                    continue;
                }
                AABB sourceHull = IPSableBridge.worldAabb(sub);
                Vec3 center = sourceHull.getCenter();
                double range = Math.max(32.0, sourceHull.getSize() + 16.0);
                String shipId = String.valueOf(sub.getUniqueId());

                // Forward portals live in the source level. Reverse portals live in the destination
                // level and map back to the source; they are the usual client-side entity there.
                List<Portal> candidates = new ArrayList<>();
                for (Portal p : McHelper.getEntitiesNearby(sourceLevel, center, Portal.class, range)) {
                    if (validPortal(p) && p.getDestDim() == viewDim && p.level() == sourceLevel) {
                        candidates.add(p);
                    }
                }
                for (Portal p : McHelper.getEntitiesNearby(viewLevel, center, Portal.class, range)) {
                    if (validPortal(p) && p.getDestDim() == sourceLevel.dimension()
                        && p.level() == viewLevel) {
                        candidates.add(p);
                    }
                }
                for (Portal portal : candidates) {
                    PortalFrame frame = new PortalFrame(portal, portal.level() == viewLevel);
                    if (!frame.crosses(sourceHull)) {
                        continue;
                    }
                    List<PlotSectionMesh.Snapshot> sourceSnapshots =
                        SubLevelRenderDispatcher.get().extractTerrain(List.of(sub), camera, partialTick);
                    for (PlotSectionMesh.Snapshot snapshot : sourceSnapshots) {
                        PlotSectionMesh.Snapshot clipped = clipSnapshotToPortal(
                            snapshot, frame, camera, sub.getUniqueId()
                        );
                        if (clipped != null) {
                            terrain.add(clipped);
                        }
                    }
                }
            }
        }
    }

    private static boolean validPortal(Portal portal) {
        return portal != null && !portal.isRemoved() && portal.isPortalValid()
            && !(portal instanceof Mirror);
    }

    /**
     * Maps points between source and destination through a forward portal (in the source level) or
     * a reverse portal (in the destination level). Local clipping always uses the destination portal
     * frame: x along its width, y along its height, z <= 0 on the side the hull emerges into.
     */
    private static final class PortalFrame {
        final Portal portal;
        final boolean reverse;
        final double halfW;
        final double halfH;

        PortalFrame(Portal portal, boolean reverse) {
            this.portal = portal;
            this.reverse = reverse;
            this.halfW = portal.getWidth() * 0.5;
            this.halfH = portal.getHeight() * 0.5;
        }

        /** Source world point -> destination portal local coordinates (x,y in opening, z <= 0 emerging). */
        Vec3 sourceToLocal(Vec3 sourceWorld) {
            if (!reverse) {
                return portal.transformFromWorldToPortalLocal(sourceWorld);
            }
            Vec3 destWorld = portal.inverseTransformPoint(sourceWorld);
            return portal.transformFromWorldToPortalLocal(destWorld);
        }

        /** Destination portal local point -> destination world coordinates. */
        Vec3 localToDest(Vec3 local) {
            if (!reverse) {
                return portal.transformPoint(portal.transformFromPortalLocalToWorld(local));
            }
            return portal.transformFromPortalLocalToWorld(local);
        }

        /** Source world direction -> destination world direction (unit vectors only). */
        Vec3 sourceVecToDest(Vec3 sourceVec) {
            if (!reverse) {
                return portal.transformLocalVecNonScale(sourceVec);
            }
            return portal.inverseTransformLocalVecNonScale(sourceVec);
        }

        boolean crosses(AABB sourceHull) {
            boolean anyBehind = false;
            boolean overlapsOpening = false;
            for (int i = 0; i < 8; i++) {
                Vec3 corner = new Vec3(
                    (i & 1) == 0 ? sourceHull.minX : sourceHull.maxX,
                    (i & 2) == 0 ? sourceHull.minY : sourceHull.maxY,
                    (i & 4) == 0 ? sourceHull.minZ : sourceHull.maxZ
                );
                Vec3 local = sourceToLocal(corner);
                if (local.z < -0.001) {
                    anyBehind = true;
                }
                if (Math.abs(local.x) <= halfW + 2.0 && Math.abs(local.y) <= halfH + 2.0) {
                    overlapsOpening = true;
                }
            }
            return anyBehind && overlapsOpening;
        }

    }

    /**
     * Clips every quad of the snapshot against the portal window in portal-local coordinates,
     * maps the remaining triangles through the portal to destination camera-relative positions,
     * and returns a snapshot whose vertices are already in the destination view frame.
     */
    private static PlotSectionMesh.Snapshot clipSnapshotToPortal(
        PlotSectionMesh.Snapshot snapshot, PortalFrame frame, Camera camera, UUID shipId
    ) {
        Vec3 sourceOrigin = snapshot.cameraRelativeOrigin().add(camera.position());
        Quaternionf snapOrientation = new Quaternionf(snapshot.orientation());
        Vector3f snapScale = new Vector3f(snapshot.scale());
        Portal portal = frame.portal;
        DQuaternion portalRotation = portal.getRotation();
        Quaternionf rotation = portalRotation == null ? new Quaternionf() : portalRotation.toMcQuaternion();
        if (frame.reverse) {
            rotation = rotation.conjugate();
        }
        double halfW = frame.halfW;
        double halfH = frame.halfH;

        Map<ChunkSectionLayer, List<PlotSectionMesh.Vertex>> outLayers = new LinkedHashMap<>();
        int clippedTris = 0;
        for (Map.Entry<ChunkSectionLayer, List<PlotSectionMesh.Vertex>> entry
            : snapshot.mesh().layers().entrySet()) {
            List<PlotSectionMesh.Vertex> inVerts = entry.getValue();
            if (inVerts == null || inVerts.size() < 4) {
                continue;
            }
            List<PlotSectionMesh.Vertex> outVerts = new ArrayList<>();
            int quadCount = inVerts.size() / 4;
            for (int q = 0; q < quadCount; q++) {
                List<ClipVertex> poly = new ArrayList<>(4);
                for (int i = 0; i < 4; i++) {
                    PlotSectionMesh.Vertex v = inVerts.get(q * 4 + i);
                    poly.add(makeClipVertex(
                        v, snapshot, sourceOrigin, snapScale, snapOrientation, frame
                    ));
                }
                poly = clipPlane(poly, -1, 0, 0, -halfW);
                poly = clipPlane(poly, 1, 0, 0, -halfW);
                poly = clipPlane(poly, 0, -1, 0, -halfH);
                poly = clipPlane(poly, 0, 1, 0, -halfH);
                poly = clipPlane(poly, 0, 0, 1, 0.0);
                if (poly.size() < 3) {
                    continue;
                }
                List<PlotSectionMesh.Vertex> mapped = new ArrayList<>(poly.size());
                for (ClipVertex cv : poly) {
                    mapped.add(mapToDestination(cv, frame, rotation, camera));
                }
                for (int i = 1; i < mapped.size() - 1; i++) {
                    PlotSectionMesh.Vertex a = mapped.get(0);
                    PlotSectionMesh.Vertex b = mapped.get(i);
                    PlotSectionMesh.Vertex c = mapped.get(i + 1);
                    // QUADS topology: duplicate the last vertex to emit one real triangle + one degenerate one.
                    outVerts.add(a);
                    outVerts.add(b);
                    outVerts.add(c);
                    outVerts.add(c);
                    clippedTris++;
                }
            }
            if (!outVerts.isEmpty()) {
                outLayers.put(entry.getKey(), outVerts);
            }
        }
        if (outLayers.isEmpty()) {
            return null;
        }
        if (MAIN_LOGGED.putIfAbsent(shipId, Boolean.TRUE) == null) {
            LOGGER.info(
                "[IPShipPortal] dest-view mapped hull for ship {} via portal {}{}: {} layers, {} clipped triangles",
                shipId, portal.getUUID(), frame.reverse ? " (reverse)" : "", outLayers.size(), clippedTris
            );
        }
        PlotSectionMesh mesh = new PlotSectionMesh(SectionPos.of(0, 0, 0), outLayers, false);
        // Vertices are already in destination camera-relative coordinates with final light/color.
        return new PlotSectionMesh.Snapshot(
            mesh, Vec3.ZERO, new Quaternionf(), new Vector3f(1.0f, 1.0f, 1.0f),
            snapshot.lighting(), 15
        );
    }

    private static ClipVertex makeClipVertex(
        PlotSectionMesh.Vertex v, PlotSectionMesh.Snapshot snapshot, Vec3 sourceOrigin,
        Vector3f snapScale, Quaternionf snapOrientation, PortalFrame frame
    ) {
        Vector3f p = new Vector3f(v.x(), v.y(), v.z()).mul(snapScale).rotate(snapOrientation);
        Vec3 sourceWorld = new Vec3(sourceOrigin.x + p.x, sourceOrigin.y + p.y, sourceOrigin.z + p.z);
        Vec3 local = frame.sourceToLocal(sourceWorld);

        Vector3f n = new Vector3f(v.nx(), v.ny(), v.nz());
        if (snapScale.x != 0 && snapScale.y != 0 && snapScale.z != 0) {
            n.div(snapScale);
        }
        if (n.lengthSquared() > 1.0e-12) {
            n.normalize();
        }
        n.rotate(snapOrientation);
        Vec3 destNormal = frame.sourceVecToDest(new Vec3(n.x, n.y, n.z));
        if (destNormal.lengthSqr() > 1.0e-12) {
            destNormal = destNormal.normalize();
        }

        int color = v.color();
        if (v.directional()) {
            float brightness = PlotSectionMesh.directionalBrightness(snapshot.lighting(), n);
            color = PlotSectionMesh.shadeColor(color, brightness);
        }
        int sky = (v.light() >>> 20) & 0xFFF;
        int scaledSky = (int) (sky * (snapshot.skyLightScale() / 15.0f));
        int light = (v.light() & 1048575) | (scaledSky << 20);

        ClipVertex cv = new ClipVertex();
        cv.x = local.x;
        cv.y = local.y;
        cv.z = local.z;
        cv.a = (color >>> 24) & 0xFF;
        cv.r = (color >>> 16) & 0xFF;
        cv.g = (color >>> 8) & 0xFF;
        cv.b = color & 0xFF;
        cv.u = v.u();
        cv.vv = v.v();
        cv.blockLight = v.light() & 1048575;
        cv.skyLight = scaledSky;
        cv.overlay = v.overlay();
        cv.nx = (float) destNormal.x;
        cv.ny = (float) destNormal.y;
        cv.nz = (float) destNormal.z;
        return cv;
    }

    private static List<ClipVertex> clipPlane(List<ClipVertex> poly, double nx, double ny, double nz, double c) {
        if (poly.isEmpty()) {
            return poly;
        }
        List<ClipVertex> out = new ArrayList<>(poly.size() + 1);
        int size = poly.size();
        for (int i = 0; i < size; i++) {
            ClipVertex a = poly.get(i);
            ClipVertex b = poly.get((i + 1) % size);
            double da = nx * a.x + ny * a.y + nz * a.z + c;
            double db = nx * b.x + ny * b.y + nz * b.z + c;
            boolean inA = da <= 0.0;
            boolean inB = db <= 0.0;
            if (inA) {
                out.add(a);
            }
            if (inA != inB) {
                double t = da / (da - db);
                out.add(ClipVertex.lerp(a, b, t));
            }
        }
        return out;
    }

    private static PlotSectionMesh.Vertex mapToDestination(
        ClipVertex cv, PortalFrame frame, Quaternionf rotation, Camera camera
    ) {
        Vec3 local = new Vec3(cv.x, cv.y, cv.z);
        Vec3 destWorld = frame.localToDest(local);
        Vec3 rel = destWorld.subtract(camera.position());
        Vector3f normal = new Vector3f(cv.nx, cv.ny, cv.nz);
        if (rotation != null) {
            normal.rotate(rotation);
        }
        if (normal.lengthSquared() > 1.0e-12) {
            normal.normalize();
        }
        int a = clampByte(Math.round(cv.a));
        int r = clampByte(Math.round(cv.r));
        int g = clampByte(Math.round(cv.g));
        int b = clampByte(Math.round(cv.b));
        int color = (a << 24) | (r << 16) | (g << 8) | b;
        int block = Math.max(0, Math.min(1048575, Math.round(cv.blockLight)));
        int sky = Math.max(0, Math.min(4095, Math.round(cv.skyLight)));
        int light = block | (sky << 20);
        return new PlotSectionMesh.Vertex(
            (float) rel.x, (float) rel.y, (float) rel.z,
            color, cv.u, cv.vv, light, cv.overlay,
            normal.x, normal.y, normal.z, false
        );
    }

    private static int clampByte(int v) {
        return Math.max(0, Math.min(255, v));
    }

    /**
     * True when the sub-level hull is near the portal opening and some of it is behind the portal
     * plane (the destination side of the portal).
     */
    private static boolean crossesPortalPlane(Portal portal, ClientSubLevel sub) {
        AABB hull = IPSableBridge.worldAabb(sub);
        if (!hull.intersects(portal.getBoundingBox().inflate(1.0))) {
            return false;
        }
        double minDistance = Double.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            Vec3 corner = new Vec3(
                (i & 1) == 0 ? hull.minX : hull.maxX,
                (i & 2) == 0 ? hull.minY : hull.maxY,
                (i & 4) == 0 ? hull.minZ : hull.maxZ
            );
            minDistance = Math.min(minDistance, portal.getDistanceToPlane(corner));
        }
        return minDistance < 0.0;
    }

    private static final class ClipVertex {
        double x, y, z;
        float r, g, b, a;
        float u, vv;
        float blockLight, skyLight;
        int overlay;
        float nx, ny, nz;

        static ClipVertex lerp(ClipVertex p, ClipVertex q, double t) {
            ClipVertex r = new ClipVertex();
            r.x = p.x + (q.x - p.x) * t;
            r.y = p.y + (q.y - p.y) * t;
            r.z = p.z + (q.z - p.z) * t;
            r.r = (float) (p.r + (q.r - p.r) * t);
            r.g = (float) (p.g + (q.g - p.g) * t);
            r.b = (float) (p.b + (q.b - p.b) * t);
            r.a = (float) (p.a + (q.a - p.a) * t);
            r.u = (float) (p.u + (q.u - p.u) * t);
            r.vv = (float) (p.vv + (q.vv - p.vv) * t);
            r.blockLight = (float) (p.blockLight + (q.blockLight - p.blockLight) * t);
            r.skyLight = (float) (p.skyLight + (q.skyLight - p.skyLight) * t);
            r.overlay = p.overlay;
            r.nx = (float) (p.nx + (q.nx - p.nx) * t);
            r.ny = (float) (p.ny + (q.ny - p.ny) * t);
            r.nz = (float) (p.nz + (q.nz - p.nz) * t);
            return r;
        }
    }
}
