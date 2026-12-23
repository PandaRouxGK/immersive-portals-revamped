/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric port for Create 6.0.10-port.1: adapted from the original IPCreateTrainControls
 * (driver contexts) to the native ControlsServerHandler sessions.
 */
package qouteall.imm_ptl.core.compat.create_integration;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.contraptions.actors.trainControls.ControlsSessionPacket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.IdentityHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.IPMcHelper;
import qouteall.imm_ptl.core.compat.mixin_create.IPCarriageAccessor;
import qouteall.imm_ptl.core.compat.mixin_create.IPControlsServerHandlerAccessor;
import qouteall.imm_ptl.core.compat.mixin_create.IPControlsSessionAccessor;
import qouteall.imm_ptl.core.compat.portal_pieces.IPPortalFrame;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * Server: a player driving a train keeps the controls while the train goes through a portal, whether they ride it or
 * stand by and drive it within reach.
 * <p>
 * In Create 6.0.10-port.1 the driver authority is a private {@code ControlsServerHandler.Session} stored per level in a
 * private static map. This port mutates the session in place through {@link IPControlsSessionAccessor} and moves it to
 * the driver's level, rebinding it to the best live copy of the carriage ({@link #bestCopy}) and moving the copy's
 * {@code activeDriver}/{@code activeControls} with it. Removing a copy while another one lives does not stop the
 * driver ({@link #stopsDriverOnRemoval}).
 */
public final class IPCreateTrainControls {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG = "[IPTrainControls] ";

    /** Sessions whose client was just told about a new owner entity; the packet is retried until input arrives. */
    private static final class PendingRefresh {
        final CarriageContraptionEntity target;
        final UUID playerId;
        final long deadline;
        long nextSend;

        PendingRefresh(final CarriageContraptionEntity target, final UUID playerId, final long deadline) {
            this.target = target;
            this.playerId = playerId;
            this.deadline = deadline;
        }
    }

    private static final Map<Object, PendingRefresh> PENDING_REFRESH = new IdentityHashMap<>();

    private IPCreateTrainControls() {
    }

    /**
     * {@code ControlsServerHandler.tick}, head: moves each driver's session to the driver's level and rebinds it to the
     * best live copy of the carriage.
     */
    public static void beforeTick(final LevelAccessor world) {
        beforeTick(world, IPControlsServerHandlerAccessor.ip_getSessions());
    }

    public static void beforeTick(final LevelAccessor world, final @Nullable Map<ServerLevel, Map<UUID, Object>> sessions) {
        if (!(world instanceof final ServerLevel level) || sessions == null) {
            return;
        }
        retryPendingRefreshes(level, sessions);
        for (final Map.Entry<ServerLevel, Map<UUID, Object>> levelEntry : List.copyOf(sessions.entrySet())) {
            final ServerLevel sessionLevel = levelEntry.getKey();
            final Map<UUID, Object> contexts = levelEntry.getValue();
            for (final Map.Entry<UUID, Object> entry : List.copyOf(contexts.entrySet())) {
                if (!(entry.getValue() instanceof IPControlsSessionAccessor ctx)) {
                    continue;
                }
                final CarriageContraptionEntity from = ctx.ip_getOwner();
                if (from == null) {
                    continue;
                }
                final ServerPlayer player = level.getServer().getPlayerList().getPlayer(entry.getKey());
                if (player == null) {
                    continue;
                }
                final CarriageContraptionEntity to = bestCopy(from, player);
                if (to == null || (to == from && player.level() == sessionLevel)) {
                    continue;
                }
                followCopy(entry.getKey(), sessionLevel, contexts, entry.getValue(), ctx, from, to, player, sessions);
            }
        }
    }

    private static void sendSessionRefresh(final ServerPlayer player, final CarriageContraptionEntity target,
                                            final IPControlsSessionAccessor ctx) {
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(
            player,
            new ControlsSessionPacket(target.getId(), target.getUUID(), ctx.ip_getControls(), ctx.ip_getId(), true)
        );
    }

    private static void retryPendingRefreshes(final ServerLevel level,
                                              final Map<ServerLevel, Map<UUID, Object>> sessions) {
        if (PENDING_REFRESH.isEmpty()) {
            return;
        }
        final long now = level.getGameTime();
        final java.util.Iterator<Map.Entry<Object, PendingRefresh>> it = PENDING_REFRESH.entrySet().iterator();
        while (it.hasNext()) {
            final Map.Entry<Object, PendingRefresh> entry = it.next();
            final Object session = entry.getKey();
            final PendingRefresh pending = entry.getValue();
            if (!(session instanceof IPControlsSessionAccessor ctx) || ctx.ip_getOwner() != pending.target
                || ctx.ip_getSequence() >= 0L || now > pending.deadline) {
                it.remove();
                continue;
            }
            final ServerPlayer player = level.getServer().getPlayerList().getPlayer(pending.playerId);
            if (player == null) {
                it.remove();
                continue;
            }
            if (now < pending.nextSend) {
                continue;
            }
            pending.nextSend = now + 5L;
            ctx.ip_setSequence(-1L);
            ctx.ip_setReceived(now);
            sendSessionRefresh(player, pending.target, ctx);
        }
    }

    private static void followCopy(
        final UUID driver,
        final ServerLevel sessionLevel,
        final Map<UUID, Object> oldMap,
        final Object session,
        final IPControlsSessionAccessor ctx,
        final CarriageContraptionEntity from,
        final CarriageContraptionEntity to,
        final @Nullable ServerPlayer player,
        final Map<ServerLevel, Map<UUID, Object>> sessions
    ) {
        if (player != null && player.level() != sessionLevel && player.level() instanceof ServerLevel targetLevel) {
            oldMap.remove(driver, session);
            final Map<UUID, Object> target = sessions.computeIfAbsent(targetLevel, ignored -> new java.util.LinkedHashMap<>());
            final Object existing = target.get(driver);
            if (existing == null || existing == session
                || !(existing instanceof IPControlsSessionAccessor existingCtx)
                || existingCtx.ip_getOwner() != to) {
                target.put(driver, session);
            }
        }
        final boolean ownerChanged = from != to;
        ctx.ip_setOwner(to);
        moveControllingPlayer(from, to, driver, ctx.ip_getControls(), player);
        if (ownerChanged && player != null) {
            // The client ControlsHandler binds its packets to the old entity id and restarts at
            // sequence 0; refresh the session and reset the sequence. Retry until input arrives,
            // because a dimension change keeps the client on a loading screen for a few ticks and
            // ControlsHandler.accept ignores packets while a screen is open.
            ctx.ip_setSequence(-1L);
            ctx.ip_setReceived(player.level().getGameTime());
            sendSessionRefresh(player, to, ctx);
            final long now = player.level().getGameTime();
            PENDING_REFRESH.put(session, new PendingRefresh(to, driver, now + 100L));
            LOGGER.info(TAG + "client controls session refreshed for {}: entity {} -> {}",
                player.getScoreboardName(), from.getId(), to.getId());
        }
        LOGGER.info(TAG + "{} keeps the controls of carriage {}: entity {} in {}{} -> {} in {} (player in {})",
            player == null ? driver.toString() : player.getScoreboardName(), carriageId(from),
            from.getId(), from.level().dimension().identifier(),
            from.isRemoved() ? ", removed" : "", to.getId(), to.level().dimension().identifier(),
            player == null ? "offline" : player.level().dimension().identifier());
    }

    /**
     * {@code ControlsServerHandler.stopOwner}, head (called from {@code ControlsMovementBehaviour.stopMoving}): whether
     * the copy's driver is stopped. Not while another copy of the carriage lives.
     */
    public static boolean stopsDriverOnRemoval(final AbstractContraptionEntity entity) {
        if (!(entity instanceof final CarriageContraptionEntity removed) || entity.level().isClientSide()) {
            return true;
        }
        final Optional<UUID> driver = removed.getControllingPlayer();
        if (driver.isEmpty()) {
            return true;
        }
        final ServerPlayer player = ((ServerLevel) entity.level()).getServer()
            .getPlayerList().getPlayer(driver.get());
        final CarriageContraptionEntity other = otherLiveCopy(removed, player == null ? null : player.level());
        if (other == null) {
            return true;
        }
        final Map<ServerLevel, Map<UUID, Object>> sessions = IPControlsServerHandlerAccessor.ip_getSessions();
        final ServerLevel removedLevel = (ServerLevel) removed.level();
        final Map<UUID, Object> map = sessions.get(removedLevel);
        final Object session = map == null ? null : map.get(driver.get());
        if (session instanceof IPControlsSessionAccessor ctx && ctx.ip_getOwner() == removed) {
            followCopy(driver.get(), removedLevel, map, session, ctx, removed, other, player, sessions);
        } else {
            moveControllingPlayer(removed, other, driver.get(), findControlsPos(removed), player);
            LOGGER.info(TAG + "carriage {}: copy {} in {} removed, its driver {} stays on copy {} in {}",
                carriageId(removed), removed.getId(), removed.level().dimension().identifier(),
                player == null ? driver.get() : player.getScoreboardName(), other.getId(),
                other.level().dimension().identifier());
        }
        return false;
    }

    private static @Nullable BlockPos findControlsPos(final CarriageContraptionEntity entity) {
        for (final Map<UUID, Object> map : IPControlsServerHandlerAccessor.ip_getSessions().values()) {
            for (final Object session : map.values()) {
                if (session instanceof IPControlsSessionAccessor ctx && ctx.ip_getOwner() == entity) {
                    return ctx.ip_getControls();
                }
            }
        }
        return null;
    }

    /**
     * Reach to a carriage copy in another dimension, or past a portal within the driver's level, measured through a
     * portal next to the driver.
     */
    public static boolean canReach(final AbstractContraptionEntity entity, final Player player, final Vec3 localPos,
                                   final double distance) {
        if (player == null || !(entity instanceof final CarriageContraptionEntity carriage)
            || !carriage.isAlive() || carriage.getCarriage() == null
            || carriage.getCarriage().train.isRestoring() || !carriage.hasOwnedStructure()
            || player.isSpectator()) {
            return false;
        }
        final Vec3 target = worldPosition(carriage, carriage.toGlobalVector(localPos, 1.0f));
        final AABB block = new AABB(BlockPos.containing(target));
        final Vec3 eye = player.getEyePosition();
        if (block.distanceToSqr(eye) < distance * distance) {
            return true;
        }
        for (final Portal portal : IPMcHelper.getNearbyPortalList(player.level(), eye, distance,
            candidate -> candidate.getDestDim().equals(carriage.level().dimension()) && candidate.isTeleportable())) {
            final Vec3 center = portal.inverseTransformPoint(block.getCenter());
            final AABB mapped = block.move(center.subtract(block.getCenter()));
            if (mapped.distanceToSqr(eye) < distance * distance) {
                return true;
            }
        }
        return false;
    }

    /** The contraption a driver's input names, in any level. */
    public static @Nullable Entity findControlledEntity(final ServerPlayer player, final int id) {
        for (final ServerLevel level : ((ServerLevel) player.level()).getServer().getAllLevels()) {
            final Entity entity = level.getEntity(id);
            if (entity instanceof CarriageContraptionEntity) {
                return entity;
            }
        }
        return null;
    }

    /** {@code CarriageContraptionEntity.stopControlling}, head: diagnostic log only. */
    public static void onStop(final CarriageContraptionEntity entity, final BlockPos controlsPos) {
        final Optional<UUID> driver = entity.getControllingPlayer();
        if (driver.isEmpty() || !(entity.level() instanceof final ServerLevel level)) {
            return;
        }
        final ServerPlayer player = level.getServer().getPlayerList().getPlayer(driver.get());
        LOGGER.info(TAG + "carriage {} (entity {} in {}{}) stops being controlled by {} (player in {})",
            carriageId(entity), entity.getId(), level.dimension().identifier(),
            entity.isRemoved() ? ", removed" : "",
            player == null ? driver.get() : player.getScoreboardName(),
            player == null ? "offline" : player.level().dimension().identifier());
    }

    /**
     * The copy of {@code entity}'s carriage a driver should steer: the one they ride; else {@code entity} while it
     * lives in the driver's level; else the copy in that level nearest the driver; else any live copy.
     */
    public static @Nullable CarriageContraptionEntity bestCopy(final CarriageContraptionEntity entity, final Player driver) {
        if (driver.getVehicle() instanceof final CarriageContraptionEntity ridden && !ridden.isRemoved()
            && ridden.getCarriage() != null && ridden.getCarriage() == entity.getCarriage()) {
            return ridden;
        }
        if (!entity.isRemoved() && entity.level() == driver.level()) {
            return entity;
        }
        final CarriageContraptionEntity own = copyIn(entity, driver);
        if (own != null) {
            return own;
        }
        if (!entity.isRemoved() && entity.getCarriage() != null) {
            return entity;
        }
        return otherLiveCopy(entity, driver.level());
    }

    private static @Nullable CarriageContraptionEntity copyIn(final CarriageContraptionEntity entity, final Player driver) {
        final Carriage carriage = entity.getCarriage();
        if (carriage == null) {
            return null;
        }
        CarriageContraptionEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (final Carriage.DimensionalCarriageEntity dce : ((IPCarriageAccessor) carriage).ip_getEntities().values()) {
            final CarriageContraptionEntity copy = dce == null ? null : dce.entity.get();
            if (copy == null || copy.isRemoved() || copy.level() != driver.level()) {
                continue;
            }
            final double distance = worldPosition(copy, copy.position()).distanceToSqr(driver.position());
            if (distance < bestDistance) {
                best = copy;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static @Nullable CarriageContraptionEntity otherLiveCopy(final CarriageContraptionEntity entity,
                                                                    final @Nullable Level preferred) {
        final Carriage carriage = entity.getCarriage();
        if (carriage == null) {
            return null;
        }
        CarriageContraptionEntity found = null;
        for (final Carriage.DimensionalCarriageEntity dce : ((IPCarriageAccessor) carriage).ip_getEntities().values()) {
            final CarriageContraptionEntity copy = dce == null ? null : dce.entity.get();
            if (copy == null || copy == entity || copy.isRemoved()) {
                continue;
            }
            if (copy.level() == preferred) {
                return copy;
            }
            found = copy;
        }
        return found;
    }

    private static void moveControllingPlayer(final CarriageContraptionEntity from, final CarriageContraptionEntity to,
                                              final UUID driver, final @Nullable BlockPos controls,
                                              final @Nullable ServerPlayer player) {
        if (from == to || controls == null) {
            return;
        }
        if (from.getControllingPlayer().filter(driver::equals).isPresent()) {
            from.stopControlling(controls, driver);
        }
        if (player != null && to.level() == player.level()) {
            to.startControlling(controls, player);
        } else if (player != null) {
            // Cross-dimension reach through a portal: the mixin relaxes validControlPosition.
            to.startControlling(controls, player);
        }
    }

    /** A position of a carriage copy, in the world: on a ship through its pose. */
    static Vec3 worldPosition(final AbstractContraptionEntity entity, final Vec3 position) {
        final IPPortalFrame frame = IPCreateTrainPortal.frameAt(entity.level(), position);
        return frame == null ? position : frame.toWorld(position);
    }

    static String carriageId(final CarriageContraptionEntity entity) {
        final Carriage carriage = entity.getCarriage();
        return carriage == null ? "?" : carriage.train.name.getString() + "#" + carriage.id;
    }
}
