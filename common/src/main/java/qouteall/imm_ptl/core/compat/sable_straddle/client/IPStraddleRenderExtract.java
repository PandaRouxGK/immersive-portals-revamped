/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1: extracts far-half block entities of straddling ships in the destination level's
 * LevelRenderState, with Sable's PlotTransform mapped through the portal.
 */
package qouteall.imm_ptl.core.compat.sable_straddle.client;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.BlockEntityRenderStateExtension;
import dev.ryanhcode.sable.mixinterface.BlockEntityRenderStateExtension.PlotTransform;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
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
                final Pose3dc mappedPose = session.map().mapPose(ship.renderPose(partialTick));
                final IPStraddleRender.KeepPlane plane = new IPStraddleRender.KeepPlane(
                    session.destOrigin(), session.destNormal(), session.map().scale());
                final BlockEntityRenderDispatcher dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
                for (final PlotChunkHolder holder : ship.getPlot().getLoadedChunks()) {
                    for (final BlockEntity be : holder.getChunk().getBlockEntities().values()) {
                        if (be.isRemoved()) {
                            continue;
                        }
                        final BlockPos pos = be.getBlockPos();
                        final Vec3 centre = mappedPose.transformPosition(Vec3.atCenterOf(pos));
                        if (plane.distance(centre) < plane.reach()) {
                            continue;
                        }
                        final BlockEntityRenderer renderer = dispatcher.getRenderer(be);
                        if (renderer == null) {
                            continue;
                        }
                        final BlockEntityRenderState state = dispatcher.tryExtractRenderState(
                            be, partialTick, null, renderer.shouldRenderOffScreen());
                        if (state == null) {
                            continue;
                        }
                        final Quaternionf orientation = new Quaternionf(mappedPose.orientation());
                        final Vec3 origin = mappedPose.transformPosition(Vec3.atLowerCornerOf(pos));
                        if (state instanceof BlockEntityRenderStateExtension extension) {
                            extension.sable$setPlotTransform(new PlotTransform(orientation, origin));
                        }
                        state.lightCoords = lightAt(level, ship, session, mappedPose, centre);
                        levelState.blockEntityRenderStates.add(state);
                    }
                }
            }
        } catch (Throwable t) {
            LOGGER.error("[IPStraddle] Far-half block entity extraction failed", t);
        }
    }

    private static int lightAt(ClientLevel level, ClientSubLevel ship, IPStraddleClientSessions.Session session,
                               Pose3dc mappedPose, Vec3 mappedCentre) {
        final int sky = IPStraddleTerrainSnapshots.skyLightAtPublic(level, ship, mappedPose, session);
        final int blockLight = level.getBrightness(LightLayer.BLOCK, BlockPos.containing(mappedCentre));
        return (sky << 20) | (blockLight << 4);
    }
}
