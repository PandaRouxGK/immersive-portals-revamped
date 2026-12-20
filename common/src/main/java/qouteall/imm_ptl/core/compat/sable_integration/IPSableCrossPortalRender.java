/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Draws the part of a Sable sub-level that straddles a portal in the portal view of the
 * destination dimension, so the sub-level is visible on both sides of the portal plane.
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
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.portal.Mirror;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.portalview.PortalViewRenderer;
import qouteall.q_misc_util.my_util.DQuaternion;

import java.util.ArrayList;
import java.util.List;

/**
 * Registers a {@link SablePlotTerrainHooks.Hook}: while a portal view extracts the destination
 * level, every Sable sub-level of the portal's source level that reaches behind the portal plane
 * is added to the view, with its section mesh origin and orientation transformed through the
 * portal. The portal view's own clipping plane then cuts it at the portal plane, so the part that
 * went through is drawn inside the destination view, while the main view keeps drawing the part
 * that is still in front of the plane.
 */
public final class IPSableCrossPortalRender {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean registered = false;
    private static boolean errorLogged = false;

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
            Portal portal = PortalViewRenderer.getExtractingPortal();
            if (portal == null || portal.isRemoved() || !portal.isPortalValid() || portal instanceof Mirror) {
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
        } catch (Throwable e) {
            if (!errorLogged) {
                errorLogged = true;
                LOGGER.warn("[IPShipPortal] cross-portal sub-level render failed: {}", e.toString());
            }
        }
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
}
