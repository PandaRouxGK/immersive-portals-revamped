/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1: extracts far-half block entities of straddling ships in the destination level's
 * LevelRenderState, with Sable's PlotTransform mapped through the portal.
 */
package qouteall.imm_ptl.core.compat.sable_straddle.client;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.entity.entity_rendering.EntityRenderStateExtension;
import dev.ryanhcode.sable.mixinhelpers.entity.entity_rendering.EntityRenderTransform;
import dev.ryanhcode.sable.mixinterface.BlockEntityRenderStateExtension;
import dev.ryanhcode.sable.mixinterface.BlockEntityRenderStateExtension.PlotTransform;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.slf4j.Logger;

/**
 * Adds the far-half block entities of ships straddling into {@code level} to its render state. Sable's own
 * BlockEntityRenderDispatcherMixin attaches the ship's real pose; it is overwritten here with the mapped pose and the
 * destination light. Near-half block entities are cancelled in MixinSableBlockEntityRenderer_StraddleCut.
 */
public final class IPStraddleRenderExtract {
    private static final Logger LOGGER = LogUtils.getLogger();

    private IPStraddleRenderExtract() {
    }

    public static void extractFarBlockEntities(ClientLevel level, LevelRenderState levelState, float partialTick) {
        if (IPStraddleClientSessions.isEmpty()) {
            return;
        }
        try {
            final Iterable<IPStraddleClientSessions.Session> into = IPStraddleClientSessions.renderSessionsInto(level.dimension());
            for (final IPStraddleClientSessions.Session session : into) {
                if (session.shipDim().equals(level.dimension())) {
                    continue;
                }
                final ClientSubLevel ship = IPStraddleRender.shipOf(session);
                if (ship == null || ship.isRemoved()) {
                    continue;
                }
                final Pose3dc shipPose = ship.renderPose(partialTick);
                final Pose3dc mappedPose = session.map().mapPose(shipPose);
                final IPStraddleRender.KeepPlane plane = new IPStraddleRender.KeepPlane(
                    session.destOrigin(), session.destNormal(), session.map().scale());
                final BlockEntityRenderDispatcher dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
                for (final PlotChunkHolder holder : ship.getPlot().getLoadedChunks()) {
                    for (final BlockEntity be : holder.getChunk().getBlockEntities().values()) {
                        if (be.isRemoved()) {
                            continue;
                        }
                        final BlockPos pos = be.getBlockPos();
                        final Vec3 localCentre = Vec3.atCenterOf(pos);
                        final Vec3 centre = mappedPose.transformPosition(localCentre);
                        if (plane.distance(centre) < plane.reach()) {
                            continue;
                        }
                        final Vec3 sourceCentre = shipPose.transformPosition(localCentre);
                        final BlockEntityRenderer renderer = dispatcher.getRenderer(be);
                        if (renderer == null) {
                            continue;
                        }
                        // Extract with the camera in the ship's plot, where the block entity stands: the dispatcher's
                        // camera is in the destination level, and its distance cull would drop every far block entity.
                        final Vec3 destCamera = levelState.cameraRenderState == null ? centre : levelState.cameraRenderState.pos;
                        final Vec3 localCamera = mappedPose.transformPositionInverse(destCamera);
                        if (!renderer.shouldRender(be, localCamera)) {
                            continue;
                        }
                        final BlockEntityRenderState state = renderer.createRenderState();
                        renderer.extractRenderState(be, state, partialTick, localCamera, null);
                        if (state == null) {
                            continue;
                        }
                        final Quaternionf orientation = new Quaternionf(mappedPose.orientation());
                        final Vec3 origin = mappedPose.transformPosition(Vec3.atLowerCornerOf(pos));
                        if (state instanceof BlockEntityRenderStateExtension extension) {
                            extension.sable$setPlotTransform(new PlotTransform(orientation, origin));
                        }
                        state.lightCoords = lightAt(level, ship, session, mappedPose, centre, sourceCentre);
                        levelState.blockEntityRenderStates.add(state);
                    }
                }
            }
        } catch (Throwable t) {
            LOGGER.error("[IPStraddle] Far-half block entity extraction failed", t);
        }
    }

    /** Adds the far-half plot entities of ships straddling into {@code level} to its render state. */
    public static void extractFarEntities(ClientLevel level, LevelRenderState levelState, float partialTick) {
        if (IPStraddleClientSessions.isEmpty()) {
            return;
        }
        try {
            final Iterable<IPStraddleClientSessions.Session> into = IPStraddleClientSessions.renderSessionsInto(level.dimension());
            final EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
            final Vec3 cameraPos = levelState.cameraRenderState == null ? Vec3.ZERO : levelState.cameraRenderState.pos;
            for (final IPStraddleClientSessions.Session session : into) {
                if (session.shipDim().equals(level.dimension())) {
                    continue;
                }
                final ClientSubLevel ship = IPStraddleRender.shipOf(session);
                if (ship == null || ship.isRemoved()) {
                    continue;
                }
                final ClientLevel sourceLevel = qouteall.imm_ptl.core.ClientWorldLoader.getOptionalWorld(session.shipDim());
                if (sourceLevel == null) {
                    continue;
                }
                final Pose3dc shipPose = ship.renderPose(partialTick);
                final Pose3dc mappedPose = session.map().mapPose(shipPose);
                final IPStraddleRender.KeepPlane plane = new IPStraddleRender.KeepPlane(
                    session.destOrigin(), session.destNormal(), session.map().scale());
                for (final Entity entity : sourceLevel.entitiesForRendering()) {
                    if (entity.isRemoved() || !(Sable.HELPER.getContaining(entity) instanceof ClientSubLevel containing) || containing != ship) {
                        continue;
                    }
                    final Vec3 plotPos = entity.getPosition(partialTick);
                    final Vec3 mapped = mappedPose.transformPosition(plotPos);
                    if (plane.distance(mapped) < plane.reach()) {
                        continue;
                    }
                    final Vec3 sourcePos = shipPose.transformPosition(plotPos);
                    final EntityRenderState state;
                    try {
                        state = dispatcher.extractEntity(entity, partialTick);
                    } catch (Throwable t) {
                        continue;
                    }
                    if (state == null) {
                        continue;
                    }
                    state.x = mapped.x;
                    state.y = mapped.y;
                    state.z = mapped.z;
                    state.distanceToCameraSq = mapped.distanceToSqr(cameraPos);
                    state.lightCoords = lightAt(level, ship, session, mappedPose, mapped, sourcePos);
                    final Quaternionf orientation = new Quaternionf(mappedPose.orientation());
                    if (state instanceof EntityRenderStateExtension extension) {
                        extension.sable$setRenderTransform(new EntityRenderTransform(orientation, null, null, Vec3.ZERO, Vec3.ZERO));
                    }
                    levelState.entityRenderStates.add(state);
                }
            }
        } catch (Throwable t) {
            LOGGER.error("[IPStraddle] Far-half entity extraction failed", t);
        }
    }

    /**
     * Destination light sample, floored by the ship's own (source) light: the far half keeps the ship's daylight
     * and lamps instead of turning black in a dark destination, so the cut stays free of a brightness step.
     */
    private static int lightAt(ClientLevel level, ClientSubLevel ship, IPStraddleClientSessions.Session session,
                               Pose3dc mappedPose, Vec3 mappedCentre, Vec3 sourceCentre) {
        int sky = IPStraddleTerrainSnapshots.skyLightAtPublic(level, ship, mappedPose, session);
        int blockLight = level.getBrightness(LightLayer.BLOCK, BlockPos.containing(mappedCentre));
        final ClientLevel sourceLevel = qouteall.imm_ptl.core.ClientWorldLoader.getOptionalWorld(session.shipDim());
        if (sourceLevel != null) {
            final BlockPos sourcePos = BlockPos.containing(sourceCentre);
            sky = Math.max(sky, sourceLevel.getBrightness(LightLayer.SKY, sourcePos));
            blockLight = Math.max(blockLight, sourceLevel.getBrightness(LightLayer.BLOCK, sourcePos));
        }
        return (sky << 20) | (blockLight << 4);
    }
}
