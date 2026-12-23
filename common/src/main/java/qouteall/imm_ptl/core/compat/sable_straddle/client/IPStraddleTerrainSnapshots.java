/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1: Sable 2.0.6 submits ship terrain as PlotSectionMesh snapshots through
 * LevelRenderState; the straddle cut is done on the snapshot quads (CPU clip) and the far half is
 * added as mapped snapshots to the destination level's terrain list via SablePlotTerrainHooks.
 */
package qouteall.imm_ptl.core.compat.sable_straddle.client;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.render.SablePlotTerrainHooks;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.SubLevelRenderData;
import dev.ryanhcode.sable.sublevel.render.vanilla.PlotSectionMesh;
import dev.ryanhcode.sable.sublevel.render.vanilla.PlotSectionMesh.Snapshot;
import dev.ryanhcode.sable.sublevel.render.vanilla.PlotSectionMesh.Vertex;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.compat.sable_straddle.IPPortalSimilarity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Straddle terrain cut for Sable 2.0.6's snapshot renderer (26.4.1).
 * <ul>
 *     <li>Source pass: snapshots of a ship with a session are clipped to the kept side of its cut plane.</li>
 *     <li>Destination pass: snapshots of each ship straddling into the level are extracted in its own plot and added
 *     with their pose mapped through the portal, clipped past the destination plane and lit by the destination sky.</li>
 * </ul>
 */
public final class IPStraddleTerrainSnapshots {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean initialized = false;

    private IPStraddleTerrainSnapshots() {
    }

    public static void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        try {
            SablePlotTerrainHooks.register(IPStraddleTerrainSnapshots::addPlotTerrain);
        } catch (Throwable t) {
            LOGGER.error("[IPStraddle] Could not register Sable plot terrain hook", t);
        }
    }

    private static void addPlotTerrain(ClientLevel level, Camera camera, float partialTick, List<Snapshot> list) {
        if (IPStraddleClientSessions.isEmpty()) {
            return;
        }
        try {
            final Vec3 cameraPos = camera.position();
            cutSourceSnapshots(level, cameraPos, partialTick, list);
            addFarHalfSnapshots(level, cameraPos, partialTick, list);
        } catch (Throwable t) {
            LOGGER.error("[IPStraddle] Plot terrain straddle hook failed", t);
        }
    }

    /** Clips the source-side snapshots of straddling ships to the part before their portal plane. */
    private static void cutSourceSnapshots(ClientLevel level, Vec3 cameraPos, float partialTick, List<Snapshot> list) {
        if (list.isEmpty()) {
            return;
        }
        for (final IPStraddleClientSessions.Session session : IPStraddleClientSessions.renderSessions()) {
            if (!session.shipDim().equals(level.dimension())) {
                continue;
            }
            final ClientSubLevel ship = IPStraddleRender.shipOf(session);
            if (ship == null || ship.isRemoved() || !(ship.getRenderData() instanceof dev.ryanhcode.sable.sublevel.render.vanilla.VanillaChunkedSubLevelRenderData)) {
                continue;
            }
            final IPStraddleRender.KeepPlane plane = IPStraddleRender.planeFor(ship);
            if (plane == null) {
                continue;
            }
            final Pose3dc pose = ship.renderPose(partialTick);
            final Quaternionf shipOrientation = new Quaternionf(pose.orientation());
            for (int i = 0; i < list.size(); i++) {
                final Snapshot snapshot = list.get(i);
                if (!belongsTo(snapshot, pose, cameraPos, shipOrientation)) {
                    continue;
                }
                list.set(i, clipSnapshot(snapshot, cameraPos, plane));
            }
        }
    }

    private static boolean belongsTo(Snapshot snapshot, Pose3dc pose, Vec3 cameraPos, Quaternionfc orientation) {
        final Vec3 sectionWorld = pose.transformPosition(Vec3.atLowerCornerOf(snapshot.mesh().section().origin()));
        if (sectionWorld.subtract(cameraPos).distanceToSqr(snapshot.cameraRelativeOrigin()) > 1.0e-4) {
            return false;
        }
        final Quaternionf other = new Quaternionf(snapshot.orientation());
        final float dot = Math.abs(other.x() * orientation.x() + other.y() * orientation.y()
            + other.z() * orientation.z() + other.w() * orientation.w());
        if (dot < 0.999f) {
            return false;
        }
        final Vector3fc scale = snapshot.scale();
        return Math.abs(scale.x() - pose.scale().x()) < 0.01
            && Math.abs(scale.y() - pose.scale().y()) < 0.01
            && Math.abs(scale.z() - pose.scale().z()) < 0.01;
    }

    /** Adds the far halves of ships of other dimensions that straddle into this level. */
    private static void addFarHalfSnapshots(ClientLevel level, Vec3 cameraPos, float partialTick, List<Snapshot> list) {
        final List<IPStraddleClientSessions.Session> into = IPStraddleClientSessions.renderSessionsInto(level.dimension());
        if (into.isEmpty()) {
            return;
        }
        for (final IPStraddleClientSessions.Session session : into) {
            if (session.shipDim().equals(level.dimension())) {
                continue;
            }
            final ClientSubLevel ship = IPStraddleRender.shipOf(session);
            if (ship == null || ship.isRemoved()) {
                continue;
            }
            final SubLevelRenderData renderData = ship.getRenderData();
            if (renderData == null) {
                continue;
            }
            final Pose3dc shipPose = ship.renderPose(partialTick);
            final Pose3dc mappedPose = session.map().mapPose(shipPose);
            final Quaternionf mappedOrientation = new Quaternionf(mappedPose.orientation());
            final Vector3f mappedScale = new Vector3f(
                (float) mappedPose.scale().x(), (float) mappedPose.scale().y(), (float) mappedPose.scale().z());
            final IPStraddleRender.KeepPlane plane = new IPStraddleRender.KeepPlane(
                session.destOrigin(), session.destNormal(), session.map().scale());
            final int skyLight = skyLightAt(level, ship, mappedPose, session);
            if (!(renderData instanceof dev.ryanhcode.sable.sublevel.render.vanilla.VanillaChunkedSubLevelRenderData chunked)) {
                continue;
            }
            final List<Snapshot> source = chunked.extract(Vec3.ZERO, partialTick);
            for (final Snapshot snapshot : source) {
                // extract(ZERO): cameraRelativeOrigin is the section's world origin in the ship's dimension
                final Vec3 mappedSectionOrigin = session.map().mapPoint(snapshot.cameraRelativeOrigin());
                final Vec3 relativeOrigin = mappedSectionOrigin.subtract(cameraPos);
                final Snapshot mapped = new Snapshot(snapshot.mesh(), relativeOrigin, mappedOrientation, mappedScale,
                    snapshot.lighting(), skyLight, snapshot.extensions());
                list.add(clipSnapshot(mapped, cameraPos, plane));
            }
        }
    }

    /** Sable's sky light sample read in the destination level at the ship's mapped bounds. */
    public static int skyLightAtPublic(ClientLevel level, ClientSubLevel ship, Pose3dc mappedPose,
                                       IPStraddleClientSessions.Session session) {
        return skyLightAt(level, ship, mappedPose, session);
    }

    private static int skyLightAt(ClientLevel level, ClientSubLevel ship, Pose3dc mappedPose,
                                  IPStraddleClientSessions.Session session) {
        final BoundingBox3dc box = ship.boundingBox();
        if (box.volume() < 9) {
            final Vec3 at = new Vec3(mappedPose.position().x(), mappedPose.position().y(), mappedPose.position().z());
            int sky = level.getBrightness(LightLayer.SKY, BlockPos.containing(at));
            if (sky == 0) {
                sky = level.getBrightness(LightLayer.SKY, BlockPos.containing(at.add(0, 1, 0)));
            }
            if (sky == 0) {
                sky = level.getBrightness(LightLayer.SKY, BlockPos.containing(at.add(0, -1, 0)));
            }
            return sky;
        }
        final double y = (box.minY() + box.maxY()) * 0.5 + 0.1;
        final double[][] samples = {{(box.minX() + box.maxX()) * 0.5, (box.minZ() + box.maxZ()) * 0.5},
            {box.minX(), box.minZ()}, {box.maxX(), box.minZ()}, {box.minX(), box.maxZ()}, {box.maxX(), box.maxZ()}};
        int max = 0;
        final IPPortalSimilarity map = session.map();
        for (final double[] xz : samples) {
            final Vec3 mapped = map.mapPoint(new Vec3(xz[0], y, xz[1]));
            max = Math.max(max, level.getBrightness(LightLayer.SKY, BlockPos.containing(mapped)));
        }
        return max;
    }

    private static Snapshot clipSnapshot(Snapshot snapshot, Vec3 cameraPos, IPStraddleRender.KeepPlane plane) {
        final Quaternionf orientation = new Quaternionf(snapshot.orientation());
        final Vector3f localNormal = new Vector3f(
            (float) plane.normal().x, (float) plane.normal().y, (float) plane.normal().z);
        orientation.transformInverse(localNormal);
        final Vector3fc scale = snapshot.scale();
        localNormal.mul(scale.x(), scale.y(), scale.z());
        final Vec3 base = cameraPos.add(snapshot.cameraRelativeOrigin());
        // local distance = baseDistance + localNormal . local >= 0
        final float baseDistance = (float) (plane.normal().dot(base.subtract(plane.point())) - plane.reach());
        final PlotSectionMesh mesh = snapshot.mesh();
        final Map<ChunkSectionLayer, List<Vertex>> layers = new HashMap<>();
        for (final Map.Entry<ChunkSectionLayer, List<Vertex>> entry : mesh.layers().entrySet()) {
            layers.put(entry.getKey(), clipLayer(entry.getValue(), localNormal.x(), localNormal.y(), localNormal.z(), baseDistance));
        }
        final PlotSectionMesh clipped = new PlotSectionMesh(mesh.section(), layers, mesh.dynamicShading(), mesh.extensions());
        return new Snapshot(clipped, snapshot.cameraRelativeOrigin(), snapshot.orientation(), snapshot.scale(),
            snapshot.lighting(), snapshot.skyLightScale(), snapshot.extensions());
    }

    private static List<Vertex> clipLayer(List<Vertex> vertices, float nx, float ny, float nz, float baseDistance) {
        if (vertices.isEmpty()) {
            return vertices;
        }
        final List<Vertex> out = new ArrayList<>(vertices.size());
        final int quads = vertices.size() / 4;
        for (int q = 0; q < quads; q++) {
            final Vertex v0 = vertices.get(q * 4);
            final Vertex v1 = vertices.get(q * 4 + 1);
            final Vertex v2 = vertices.get(q * 4 + 2);
            final Vertex v3 = vertices.get(q * 4 + 3);
            final float d0 = distance(v0, nx, ny, nz, baseDistance);
            final float d1 = distance(v1, nx, ny, nz, baseDistance);
            final float d2 = distance(v2, nx, ny, nz, baseDistance);
            final float d3 = distance(v3, nx, ny, nz, baseDistance);
            if (d0 >= 0f && d1 >= 0f && d2 >= 0f && d3 >= 0f) {
                out.add(v0);
                out.add(v1);
                out.add(v2);
                out.add(v3);
                continue;
            }
            if (d0 < 0f && d1 < 0f && d2 < 0f && d3 < 0f) {
                continue;
            }
            final Vertex[] quad = {v0, v1, v2, v3};
            final float[] dist = {d0, d1, d2, d3};
            final List<Vertex> polygon = new ArrayList<>(5);
            for (int i = 0; i < 4; i++) {
                final int j = (i + 1) & 3;
                final boolean inA = dist[i] >= 0f;
                final boolean inB = dist[j] >= 0f;
                if (inA && inB) {
                    polygon.add(quad[j]);
                } else if (inA) {
                    polygon.add(lerp(quad[i], quad[j], dist[i] / (dist[i] - dist[j])));
                } else if (inB) {
                    polygon.add(lerp(quad[i], quad[j], dist[i] / (dist[i] - dist[j])));
                    polygon.add(quad[j]);
                }
            }
            emitPolygon(polygon, out);
        }
        // keep any trailing non-quad vertices untouched
        for (int i = quads * 4; i < vertices.size(); i++) {
            out.add(vertices.get(i));
        }
        return out;
    }

    private static void emitPolygon(List<Vertex> polygon, List<Vertex> out) {
        final int n = polygon.size();
        if (n < 3) {
            return;
        }
        if (n == 4) {
            out.addAll(polygon);
            return;
        }
        for (int i = 1; i < n - 1; i++) {
            final Vertex a = polygon.get(0);
            final Vertex b = polygon.get(i);
            final Vertex c = polygon.get(i + 1);
            out.add(a);
            out.add(b);
            out.add(c);
            out.add(c);
        }
    }

    private static float distance(Vertex v, float nx, float ny, float nz, float baseDistance) {
        return baseDistance + nx * v.x() + ny * v.y() + nz * v.z();
    }

    private static Vertex lerp(Vertex a, Vertex b, float t) {
        if (t < 0f) {
            t = 0f;
        } else if (t > 1f) {
            t = 1f;
        }
        final float x = a.x() + (b.x() - a.x()) * t;
        final float y = a.y() + (b.y() - a.y()) * t;
        final float z = a.z() + (b.z() - a.z()) * t;
        final int color = lerpColor(a.color(), b.color(), t);
        final float u = a.u() + (b.u() - a.u()) * t;
        final float v = a.v() + (b.v() - a.v()) * t;
        final int light = t < 0.5f ? a.light() : b.light();
        final int overlay = t < 0.5f ? a.overlay() : b.overlay();
        float nx = a.nx() + (b.nx() - a.nx()) * t;
        float ny = a.ny() + (b.ny() - a.ny()) * t;
        float nz = a.nz() + (b.nz() - a.nz()) * t;
        final float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len > 1.0e-5f) {
            nx /= len;
            ny /= len;
            nz /= len;
        }
        final boolean directional = t < 0.5f ? a.directional() : b.directional();
        return new Vertex(x, y, z, color, u, v, light, overlay, nx, ny, nz, directional);
    }

    private static int lerpColor(int a, int b, float t) {
        final int aa = (a >>> 24) & 0xFF, ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
        final int ba = (b >>> 24) & 0xFF, br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
        final int ca = Math.round(aa + (ba - aa) * t);
        final int cr = Math.round(ar + (br - ar) * t);
        final int cg = Math.round(ag + (bg - ag) * t);
        final int cb = Math.round(ab + (bb - ab) * t);
        return (ca << 24) | (cr << 16) | (cg << 8) | cb;
    }

    /** The client copy of the ship of {@code session}, if its dimension is loaded. */
    @Nullable
    private static ClientSubLevel shipOf(IPStraddleClientSessions.Session session) {
        return IPStraddleRender.shipOf(session);
    }
}
