package qouteall.imm_ptl.core.teleportation;

import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.util.profiling.Profiler;
import com.mojang.logging.LogUtils;
import qouteall.imm_ptl.core.platform_specific.IPPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.Validate;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import qouteall.dimlib.api.DimensionAPI;
import qouteall.imm_ptl.core.IPMcHelper;
import qouteall.imm_ptl.core.IPPerServerInfo;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.ScaleUtils;
import qouteall.imm_ptl.core.chunk_loading.ImmPtlChunkTracking;
import qouteall.imm_ptl.core.chunk_loading.PortalSimulationTickets;
import qouteall.imm_ptl.core.collision.PortalCollisionHandler;
import qouteall.imm_ptl.core.compat.GravityChangerInterface;
import qouteall.imm_ptl.core.ducks.IEEntity;
import qouteall.imm_ptl.core.ducks.IEServerPlayNetworkHandler;
import qouteall.imm_ptl.core.ducks.IEServerPlayerEntity;
import qouteall.imm_ptl.core.mc_utils.ServerTaskList;
import qouteall.imm_ptl.core.platform_specific.IPConfig;
import qouteall.imm_ptl.core.platform_specific.O_O;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalUtils;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;
import qouteall.q_misc_util.MiscHelper;
import qouteall.q_misc_util.my_util.LimitedLogger;
import qouteall.q_misc_util.api.McRemoteProcedureCall;
import qouteall.q_misc_util.my_util.MyTaskList;
import qouteall.q_misc_util.my_util.WithDim;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class ServerTeleportationManager {
    private static final Logger LOGGER = LogUtils.getLogger();

    // rejected requests come from clients, so a client must not be able to flood the log
    // (from the 26.3 port by CaseBacon)
    private static final LimitedLogger REJECTION_LOGGER = new LimitedLogger(100);
    
    private final Set<Entity> teleportingEntities = new HashSet<>();
    private final WeakHashMap<Entity, Long> lastTeleportGameTime = new WeakHashMap<>();
    public boolean isFiringMyChangeDimensionEvent = false;
    public final WeakHashMap<ServerPlayer, WithDim<Vec3>> lastPosition = new WeakHashMap<>();
    
    public static ServerTeleportationManager of(MinecraftServer server) {
        return IPPerServerInfo.of(server).teleportationManager;
    }
    
    public static void init() {
        IPPlatform.get().registerEndServerTick(server -> {
            of(server).tick(server);
        });
        
        Portal.SERVER_PORTAL_TICK_SIGNAL.register(
            (portal) -> {
                ServerTeleportationManager serverTeleportationManager = of(portal.level().getServer());
                getEntitiesToTeleport(portal).forEach(entity -> {
                    serverTeleportationManager.startTeleportingRegularEntity(portal, entity);
                });
            }
        );
        
        DimensionAPI.SERVER_PRE_REMOVE_DIMENSION_EVENT.register(
            world -> of(world.getServer()).evacuatePlayersFromDimension(world)
        );
    }
    
    public ServerTeleportationManager() {
    
    }
    
    private void tick(MinecraftServer server) {
        teleportingEntities.clear();
        qouteall.imm_ptl.core.compat.sable_integration.IPShipPortalTraversal.tick(server);
        
        manageGlobalPortalTeleportation();
    }
    
    public static boolean shouldEntityTeleport(Portal portal, Entity entity) {
        if (entity.level() != portal.level()) {return false;}
        if (!portal.canTeleportEntity(entity)) {return false;}
        Vec3 lastEyePos = entity.getEyePosition(0);
        Vec3 nextEyePos = entity.getEyePosition(1);
        
        if (entity instanceof Projectile) {
            nextEyePos = nextEyePos.add(McHelper.getWorldVelocity(entity));
        }
        
        boolean movedThroughPortal = portal.isMovedThroughPortal(lastEyePos, nextEyePos);
        return movedThroughPortal;
    }
    
    public void startTeleportingRegularEntity(Portal portal, Entity entity) {
        if (!canStartTeleportingRegularEntity(portal, entity)) {
            return;
        }
        ServerTaskList.of(portal.level().getServer()).addTask(() -> {
            try {
                teleportRegularEntity(entity, portal);
            }
            catch (Throwable e) {
                LOGGER.error("", e);
            }
            return true;
        });
    }
    
    private boolean canStartTeleportingRegularEntity(Portal portal, Entity entity) {
        // entities riding or standing on a Sable ship cross with the ship (captured and replayed by it),
        // except the crew of a ship crossing a portal mounted on that same ship
        if (qouteall.imm_ptl.core.compat.sable_integration.IPSableCompatHelper.isOnSableShip(entity)
            && !isOnPortalCarrierShip(entity, portal)) {
            return false;
        }
        if (entity instanceof ServerPlayer) {
            return false;
        }
        if (entity instanceof Portal) {
            return false;
        }
        if (entity.getVehicle() != null || doesEntityClusterContainPlayer(entity)) {
            return false;
        }
        if (entity.isRemoved()) {
            return false;
        }
        if (!entity.canTeleport(entity.level(), portal.getDestinationWorld())) {
            return false;
        }
        if (isJustTeleported(entity, 1)) {
            return false;
        }
        //a new born entity may have last tick pos 0 0 0
        if (entity.xo == 0 && entity.yo == 0 && entity.zo == 0) {
            LOGGER.warn("Trying to teleport a fresh new entity {}", entity);
            return false;
        }
        
        // up to 60 blocks a tick, the same limit as the portal-aware collision of a move
        double motion = McHelper.lastTickPosOf(entity).distanceToSqr(entity.position());
        return motion <= 60 * 60;
    }
    
    /**
     * Immersive Portals Revamped: a move that meets a portal (IPMovePortals) also asks for the teleport at the end of
     * the tick. The per-portal scan around the portal box misses a fast entity that jumped from before the portal to
     * more than the scan margin past it in one tick (over 4.47 blocks a tick were refused by the old speed guard).
     */
    public static void onEntityMovePortals(Entity entity, List<Portal> portals) {
        if (entity.level().isClientSide() || portals.isEmpty()) {
            return;
        }
        if (entity instanceof ServerPlayer || entity instanceof Portal) {
            return;
        }
        MinecraftServer server = entity.level().getServer();
        if (server == null) {
            return;
        }
        ServerTeleportationManager manager = of(server);
        for (Portal portal : portals) {
            if (portal.level() == entity.level() && portal.canTeleportEntity(entity)) {
                manager.queueTeleportFromMove(portal, entity);
            }
        }
    }
    
    /**
     * Immersive Portals Revamped: arrows, throwables and fireballs move by setting their position directly and do not
     * call {@code Entity.move} (so they never meet a portal in collision and the portal's scan around its box misses
     * one that jumps far past it in a tick). They ask for the teleport from the block hit test along their move.
     */
    public static void onProjectileMove(Entity entity, Level level, Vec3 from, Vec3 to) {
        if (level.isClientSide() || entity.isRemoved() || to.distanceToSqr(from) < 1.0e-8) {
            return;
        }
        if (entity instanceof ServerPlayer || entity instanceof Portal) {
            return;
        }
        MinecraftServer server = level.getServer();
        if (server == null) {
            return;
        }
        PortalUtils.raytracePortals(
            level, from, to, true,
            portal -> portal.level() == level
                && portal.canCollideWithEntity(entity) && portal.canTeleportEntity(entity)
        ).ifPresent(hit -> of(server).queueTeleportFromMove(hit.getFirst(), entity));
    }
    
    private void queueTeleportFromMove(Portal portal, Entity entity) {
        if (!canStartTeleportingRegularEntity(portal, entity)) {
            return;
        }
        ServerTaskList.of(portal.level().getServer()).addTask(() -> {
            try {
                if (entity.level() == portal.level() && !entity.isRemoved()) {
                    // after the tick the entity has made the move that met the portal
                    Vec3 lastEye = McHelper.getLastTickEyePos(entity);
                    Vec3 thisEye = McHelper.getEyePos(entity);
                    if (portal.isMovedThroughPortal(lastEye, thisEye)) {
                        teleportRegularEntity(entity, portal);
                    }
                }
            }
            catch (Throwable e) {
                LOGGER.error("", e);
            }
            return true;
        });
    }
    
    private static Stream<Entity> getEntitiesToTeleport(Portal portal) {
        return portal.level().getEntitiesOfClass(
            Entity.class,
            portal.getBoundingBox().inflate(2),
            e -> true
        ).stream().filter(
            e -> !(e instanceof Portal)
        ).filter(
            entity -> shouldEntityTeleport(portal, entity)
        );
    }
    
    /**
     * Handles a client portal teleport request.
     * @return null if the player was teleported, otherwise the reason for rejecting the request
     */
    public @Nullable String onPlayerTeleportedInClient(
        ServerPlayer player,
        ResourceKey<Level> dimensionBefore,
        Vec3 eyePosBeforeTeleportation,
        UUID portalId
    ) {
        if (player.getRemovalReason() != null) {
            LOGGER.error("Trying to teleport a removed player {}", player);
            return "player is removed";
        }

        Portal portal = findPortal(player.level().getServer(), dimensionBefore, portalId);

        if (portal == null) {
            REJECTION_LOGGER.lErr(
                LOGGER, "Unable to find portal {} in {} to teleport {}",
                portalId, dimensionBefore.identifier(), player
            );
            // the client has already moved itself, so send it back to the server-side position
            resyncRejectedPlayer(player);
            return "portal not found";
        }
        
        lastTeleportGameTime.put(player, McHelper.getServerGameTime());
        
        Vec3 oldFeetPos = eyePosBeforeTeleportation.subtract(McHelper.getEyeOffset(player));
        
        String failReason = validatePlayerTeleportationAndGetReason(
            player, dimensionBefore, oldFeetPos, portal
        );
        if (failReason == null) {
            if (isTeleporting(player)) {
                LOGGER.info("{} is teleporting frequently", player);
            }
            
            notifyChasersForPlayer(player, portal);
            
            ResourceKey<Level> dimensionTo = portal.getDestDim();
            Vec3 newEyePos = portal.transformPoint(eyePosBeforeTeleportation);
            
            recordLastPosition(player, dimensionBefore, oldFeetPos);
            
            teleportPlayer(player, dimensionTo, newEyePos);
            
            portal.onEntityTeleportedOnServer(player);
            qouteall.imm_ptl.core.compat.sable_integration.IPPhysicsStaffHooks.onServerPlayerTeleported(
                player, dimensionBefore, portal
            );
            
            ScaleUtils.onServerEntityTeleported(player, portal);
            
            if (portal.getTeleportChangesGravity()) {
                Direction oldGravityDir = GravityChangerInterface.invoker.getGravityDirection(player);
                GravityChangerInterface.invoker.setBaseGravityDirectionServer(
                    player, portal.getTransformedGravityDirection(oldGravityDir)
                );
            }
            
        }
        else {
            REJECTION_LOGGER.lErr(
                LOGGER, "Player {} {} {} cannot teleport through portal {}\nReason: {}",
                player, player.level().dimension().identifier(), player.position(),
                portal, failReason
            );
            resyncRejectedPlayer(player);
        }
        return failReason;
    }

    /**
     * Called for a teleport request with an unknown dimension id.
     */
    public void onInvalidTeleportRequest(ServerPlayer player, String reason) {
        REJECTION_LOGGER.lErr(LOGGER, "Rejected teleport request of {}: {}", player, reason);
        if (player.getRemovalReason() == null) {
            resyncRejectedPlayer(player);
        }
    }

    private static void resyncRejectedPlayer(ServerPlayer player) {
        teleportEntityGeneral(player, player.position(), ((ServerLevel) player.level()));
        ScaleUtils.setBaseScale(player, ScaleUtils.getBaseScale(player));
        GravityChangerInterface.invoker.setBaseGravityDirectionServer(
            player, GravityChangerInterface.invoker.getGravityDirection(player)
        );
    }
    
    private @Nullable Portal findPortal(
        MinecraftServer server,
        ResourceKey<Level> dimensionBefore, UUID portalId
    ) {
        ServerLevel originalWorld = server.getLevel(dimensionBefore);
        
        if (originalWorld == null) {
            LOGGER.error("Missing world {} when finding portal", dimensionBefore.identifier());
            return null;
        }
        
        Entity portalEntity = originalWorld.getEntity(portalId);
        if (portalEntity == null) {
            portalEntity = GlobalPortalStorage.get(originalWorld).data
                .stream().filter(
                    p -> p.getUUID().equals(portalId)
                ).findFirst().orElse(null);
        }
        if (portalEntity == null) {
            return null;
        }
        if (portalEntity instanceof Portal) {
            return ((Portal) portalEntity);
        }
        return null;
    }
    
    public void recordLastPosition(ServerPlayer player, ResourceKey<Level> dim, Vec3 pos) {
        lastPosition.put(
            player, new WithDim<>(dim, pos)
        );
    }
    
    /**
     * True when {@code portal} is mounted on the Sable ship that {@code entity} stands or rides on: the ship does not
     * carry its crew through its own mounted portal, so IP teleports them through it instead.
     */
    private static boolean isOnPortalCarrierShip(Entity entity, Portal portal) {
        final UUID carrier = qouteall.imm_ptl.core.compat.ship_portals.IPShipPortals.ownSideCarrier(portal);
        return carrier != null
            && qouteall.imm_ptl.core.compat.sable_integration.IPSableCompatHelper.isOnShip(entity, carrier);
    }

    /**
     * @return null if valid. if invalid, it's the reason
     */
    private @Nullable String validatePlayerTeleportationAndGetReason(
        ServerPlayer player,
        ResourceKey<Level> dimensionBefore,
        Vec3 posBefore,
        Portal portal
    ) {
        // Mounted players are validated like everyone else. Upstream skipped every check for a player
        // with a vehicle, which let a client teleport through any portal from anywhere
        // (fix from the 26.3 port by CaseBacon, rules in TeleportRequestCheck).
        // Only a player riding a Sable ship (a seat or a plot-space vehicle) is left to the ship traversal: the
        // ship carries its riders (IPStraddleSeats, IPShipRiderCarry) and IP's own teleport would pull the seat out
        // of the ship. A player merely standing on a ship's hull crosses through the portal like anyone else: a
        // straddling ship leaves standing players to walk through on their own (IPShipRiderCarry.capture), and a
        // ship parked at a portal carries nobody; a one-step ship crossing still captures whoever is in its hull
        // when it crosses. A ship's crew still crosses a portal mounted on its own ship through IP.
        if (qouteall.imm_ptl.core.compat.sable_integration.IPSableCompatHelper.isRidingOnShip(player)
            && !isOnPortalCarrierShip(player, portal)) {
            return "on a Sable ship (the ship carries its riders and deck through portals)";
        }
        boolean posFinite = Double.isFinite(posBefore.x) && Double.isFinite(posBefore.y) && Double.isFinite(posBefore.z);
        return TeleportRequestCheck.getRejectReason(new TeleportRequestCheck.Facts(
            posFinite,
            ((IEServerPlayNetworkHandler) player.connection).ip_hasAwaitingTeleport(),
            player.level().dimension() == dimensionBefore,
            portal.canTeleportEntity(player),
            player.getVehicle() != null,
            posFinite ? player.position().distanceTo(posBefore) : Double.NaN,
            posFinite ? portal.getDistanceToNearestPointInPortal(posBefore) : Double.NaN
        ));
    }
    
    public static boolean canPlayerReachPos(
        ServerPlayer player,
        ResourceKey<Level> dimension,
        Vec3 pos
    ) {
        Vec3 playerPos = player.position();
        if (player.level().dimension() == dimension) {
            if (playerPos.distanceToSqr(pos) < 256) {
                return true;
            }
        }
        return IPMcHelper.getNearbyPortals(player, 20)
            .filter(portal -> portal.getDestDim() == dimension)
            .filter(portal -> portal.canTeleportEntity(player))
            .map(portal -> portal.transformPoint(playerPos))
            .anyMatch(mappedPos -> mappedPos.distanceToSqr(pos) < 256);
    }
    
    public static boolean canPlayerReachBlockEntity(
        ServerPlayer player, BlockEntity blockEntity
    ) {
        Level world = blockEntity.getLevel();
        if (world == null) {
            return false;
        }
        return canPlayerReachPos(
            player, world.dimension(),
            Vec3.atCenterOf(blockEntity.getBlockPos())
        );
    }
    
    public void teleportPlayer(
        ServerPlayer player,
        ResourceKey<Level> dimensionTo,
        Vec3 newEyePos
    ) {
        MinecraftServer server = player.level().getServer();
        Profiler.get().push("portal_teleport");
        
        ServerLevel fromWorld = (ServerLevel) player.level();
        ServerLevel toWorld = server.getLevel(dimensionTo);
        
        if (player.level().dimension() == dimensionTo) {
            McHelper.setEyePos(player, newEyePos, newEyePos);
            McHelper.updateBoundingBox(player);
        }
        else {
            changePlayerDimension(player, fromWorld, toWorld, newEyePos);
        }
        
        McHelper.adjustVehicle(player);
        
        // reset the "authentic" player position as the current position
        player.connection.resetPosition();
        
        PortalCollisionHandler.updateCollidingPortalAfterTeleportation(
            player, newEyePos, newEyePos, 1
        );
        
        Profiler.get().pop();
    }
    
    public void forceTeleportPlayer(
        ServerPlayer player, ResourceKey<Level> dimensionTo, Vec3 newPos
    ) {
        forceTeleportPlayer(
            player, dimensionTo, newPos, true
        );
    }
    
    public void forceTeleportPlayer(
        ServerPlayer player, ResourceKey<Level> dimensionTo, Vec3 newPos,
        boolean sendPacket
    ) {
        if (IPConfig.getConfig().serverTeleportLogging) {
            LOGGER.info(
                "Force teleporting {} to {} {}",
                player, dimensionTo.identifier(), newPos
            );
        }
        
        ServerLevel fromWorld = (ServerLevel) player.level();
        ServerLevel toWorld = player.level().getServer().getLevel(dimensionTo);
        
        if (toWorld == null) {
            LOGGER.error(
                "Cannot teleport player {} to non-existing dimension {}",
                player, dimensionTo.identifier()
            );
            return;
        }
        
        if (player.level().dimension() == dimensionTo) {
            player.setPos(newPos.x, newPos.y, newPos.z);
        }
        else {
            changePlayerDimension(player, fromWorld, toWorld, newPos.add(McHelper.getEyeOffset(player)));
        }
        
        if (sendPacket) {
            player.connection.teleport(
                newPos.x,
                newPos.y,
                newPos.z,
                player.getYRot(),
                player.getXRot()
            );
        }
        
        // reset the "authentic" player position as the current position
        player.connection.resetPosition();
        
        Vec3 newEyePos = McHelper.getEyePos(player);
        PortalCollisionHandler.updateCollidingPortalAfterTeleportation(
            player, newEyePos, newEyePos, 1
        );
        
        ImmPtlChunkTracking.immediatelyUpdateForPlayer(player);
    }
    
    /**
     * {@link ServerPlayer#changeDimension}
     */
    private void changePlayerDimension(
        ServerPlayer player,
        ServerLevel fromWorld,
        ServerLevel toWorld,
        Vec3 newEyePos
    ) {
        // avoid the player from untracking all entities when removing from the old world
        // see MixinChunkMap_E
        teleportingEntities.add(player);
        
        Entity vehicle = player.getVehicle();
        if (vehicle != null) {
            ((IEServerPlayerEntity) player).ip_stopRidingWithoutTeleportRequest();
        }
        
        Vec3 oldPos = player.position();
        
        fromWorld.removePlayerImmediately(player, Entity.RemovalReason.CHANGED_DIMENSION);
        ((IEEntity) player).ip_unsetRemoved();
        
        McHelper.setEyePos(player, newEyePos, newEyePos);
        McHelper.updateBoundingBox(player);
        
        player.setServerLevel(toWorld);
        
        // adds the player
        toWorld.addDuringTeleport(player);
        
        if (vehicle != null) {
            Vec3 offset = McHelper.getVehicleOffsetFromPassenger(vehicle, player);
            Vec3 vehiclePos = player.position().add(offset);
            vehicle = teleportVehicleAcrossDimensions(
                vehicle,
                toWorld.dimension(),
                vehiclePos.add(McHelper.getEyeOffset(vehicle))
            );
            McHelper.setPosAndLastTickPos(
                vehicle,
                player.position().add(offset),
                McHelper.lastTickPosOf(player).add(offset)
            );
            ((IEServerPlayerEntity) player).ip_startRidingWithoutTeleportRequest(vehicle);
            McHelper.adjustVehicle(player);
        }
        
        if (IPConfig.getConfig().serverTeleportLogging) {
            LOGGER.info(
                "{} :: ({} {} {} {})->({} {} {} {})",
                player.getName().getContents(),
                fromWorld.dimension().identifier(),
                oldPos.x(), oldPos.y(), oldPos.z(),
                toWorld.dimension().identifier(),
                (int) player.getX(), (int) player.getY(), (int) player.getZ()
            );
        }
        
        O_O.onPlayerTravelOnServer(
            player,
            fromWorld,
            toWorld
        );
        
        //update advancements
        ((IEServerPlayerEntity) player).portal_worldChanged(fromWorld, oldPos);
    }
    
    private void manageGlobalPortalTeleportation() {
        for (ServerLevel world : MiscHelper.getServer().getAllLevels()) {
            for (Entity entity : world.getAllEntities()) {
                if (!(entity instanceof ServerPlayer)) {
                    Portal collidingPortal = ((IEEntity) entity).ip_getCollidingPortal();
                    
                    if (collidingPortal != null && collidingPortal.getIsGlobal()) {
                        if (shouldEntityTeleport(collidingPortal, entity)) {
                            startTeleportingRegularEntity(collidingPortal, entity);
                        }
                    }
                }
            }
        }
    }
    
    public boolean isTeleporting(Entity entity) {
        return teleportingEntities.contains(entity);
    }
    
    private void teleportRegularEntity(Entity entity, Portal portal) {
        Validate.isTrue(!(entity instanceof ServerPlayer));
        if (entity.getRemovalReason() != null) {
            LOGGER.error(
                "Trying to teleport an entity that is already removed {} {}",
                entity, portal
            );
            return;
        }
        
        if (entity.level() != portal.level()) {
            LOGGER.error("Cannot teleport {} from {} through {}", entity, entity.level().dimension(), portal);
            return;
        }
        
        Vec3 newEyePos = getRegularEntityTeleportedEyePos(entity, portal);
        if (newEyePos == null) {
            LOGGER.error("Entity is too far to teleport {} {}", entity, portal);
            return;
        }
        
        long currGameTime = McHelper.getServerGameTime();
        Long lastTeleportGameTime = this.lastTeleportGameTime.getOrDefault(entity, 0L);
        if (currGameTime - lastTeleportGameTime <= 0) {
            return;
        }
        this.lastTeleportGameTime.put(entity, currGameTime);
        
        if (entity.isPassenger() || doesEntityClusterContainPlayer(entity)) {
            return;
        }
        
        Vec3 velocity = entity.getDeltaMovement();
        Vec3 oldPos = entity.position();
        
        List<Entity> passengerList = entity.getPassengers();
        
        TeleportationUtil.transformEntityVelocity(
            portal, entity, TeleportationUtil.PortalPointVelocity.ZERO, oldPos
        );

        // rotate the facing too (velocity is already rotated), copied into the recreated entity by restoreFrom
        transformRegularEntityRotation(entity, portal);

        if (portal.getDestDim() != entity.level().dimension()) {
            entity = changeEntityDimension(entity, portal.getDestDim(), newEyePos, true);
            
            Entity newEntity = entity;
            
            passengerList.stream().map(
                e -> changeEntityDimension(e, portal.getDestDim(), newEyePos, true)
            ).collect(Collectors.toList()).forEach(e -> {
                e.startRiding(newEntity, true, false);
            });
        }
        
        McHelper.setEyePos(entity, newEyePos, newEyePos);
        McHelper.updateBoundingBox(entity);
        
        // living entities do position interpolation
        // it may interpolate into unloaded chunks and stuck
        // avoid position interpolation
        McHelper.sendToTrackers(
            entity,
            McRemoteProcedureCall.createPacketToSendToClient(
                "qouteall.imm_ptl.core.teleportation.ClientTeleportationManager.RemoteCallables.updateEntityPos",
                entity.level().dimension(),
                entity.getId(),
                entity.position()
            )
        );
        
        portal.onEntityTeleportedOnServer(entity);

        ScaleUtils.onServerEntityTeleported(entity, portal);

        // keep the arrival area simulated for a while, even when no player is in that dimension
        // (otherwise the entity freezes until a player enters, see PortalSimulationTickets)
        PortalSimulationTickets.onEntityTeleported(entity, portal);

        // a new entity may be created
        this.lastTeleportGameTime.put(entity, currGameTime);
    }

    private static void transformRegularEntityRotation(Entity entity, Portal portal) {
        if (portal.getRotation() == null) {
            return;
        }
        // projectiles derive their rotation from the (already transformed) velocity, with their own yaw convention
        if (entity instanceof Projectile) {
            return;
        }
        float oldYaw = entity.getYRot();
        Vec3 newLook = portal.transformLocalVecNonScale(Vec3.directionFromRotation(entity.getXRot(), oldYaw));
        float newYaw = (float) (Math.atan2(-newLook.x, newLook.z) * (180.0 / Math.PI));
        float newPitch = (float) (Math.asin(Math.max(-1, Math.min(1, -newLook.y))) * (180.0 / Math.PI));
        float yawDelta = newYaw - oldYaw;
        entity.setYRot(newYaw);
        entity.setXRot(newPitch);
        entity.yRotO = newYaw;
        entity.xRotO = newPitch;
        entity.setYHeadRot(entity.getYHeadRot() + yawDelta);
        if (entity instanceof net.minecraft.world.entity.LivingEntity living) {
            living.yBodyRot += yawDelta;
            living.yBodyRotO = living.yBodyRot;
        }
    }
    
    /**
     * @return the eye position on the other side, or null when the entity is too far from the portal
     */
    private static @Nullable Vec3 getRegularEntityTeleportedEyePos(Entity entity, Portal portal) {
        // the teleportation is delayed by 1 tick
        // the entity may be behind the portal or in front of the portal at this time
        
        Vec3 eyePosThisTick = McHelper.getEyePos(entity);
        Vec3 eyePosLastTick = McHelper.getLastTickEyePos(entity);
        
        Vec3 deltaMovement = eyePosThisTick.subtract(eyePosLastTick);
        Vec3 deltaMovementDirection = deltaMovement.lengthSqr() > 1.0e-12 ? deltaMovement.normalize() : Vec3.ZERO;
        
        Vec3 collidingPoint = null;
        if (deltaMovementDirection.lengthSqr() > 0) {
            // the whole move of the tick: a fast entity can cross the portal and move far past it in one tick
            collidingPoint = portal.rayTrace(
                eyePosLastTick,
                eyePosThisTick.add(deltaMovementDirection.scale(0.05))
            );
        }
        
        if (collidingPoint == null) {
            collidingPoint = portal.rayTrace(
                eyePosThisTick.subtract(deltaMovementDirection.scale(5)),
                eyePosThisTick.add(deltaMovementDirection)
            );
        }
        
        if (collidingPoint == null && portal.getDistanceToNearestPointInPortal(eyePosThisTick) > 5) {
            return null;
        }
        
        if (collidingPoint == null) {
            collidingPoint = eyePosLastTick;
        }
        
        return portal.transformPoint(collidingPoint)
            .add(deltaMovementDirection.scale(0.05));
    }
    
    /**
     * {@link Entity#changeDimension}
     * Sometimes resuing the same entity object is problematic
     * because entity's AI related things may have world reference inside
     */
    @SuppressWarnings({"resource", "UnnecessaryLocalVariable"})
    public Entity changeEntityDimension(
        Entity entity,
        ResourceKey<Level> toDimension,
        Vec3 newEyePos,
        boolean recreateEntity
    ) {
        if (entity.getRemovalReason() != null) {
            LOGGER.error("Trying to teleport a removed entity {}", entity, new Throwable());
            return entity;
        }
        
        MinecraftServer server = entity.level().getServer();
        Validate.notNull(server, "server is null");
        
        ServerLevel fromWorld = (ServerLevel) entity.level();
        ServerLevel toWorld = server.getLevel(toDimension);
        
        if (toWorld == null) {
            LOGGER.error(
                "Invalid dest dimension {} to teleport entity {} to",
                toDimension.identifier(), entity
            );
            return entity;
        }
        
        entity.unRide();
        
        if (recreateEntity) {
            Entity oldEntity = entity;
            Entity newEntity;
            newEntity = entity.getType().create(toWorld, EntitySpawnReason.LOAD);
            if (newEntity == null) {
                return oldEntity;
            }
            
            newEntity.restoreFrom(oldEntity);
            newEntity.setId(oldEntity.getId());
            McHelper.setEyePos(newEntity, newEyePos, newEyePos);
            McHelper.updateBoundingBox(newEntity);
            newEntity.setYHeadRot(oldEntity.getYHeadRot());
            
            // TODO check minecart item duplication
            oldEntity.remove(Entity.RemovalReason.CHANGED_DIMENSION);
            
            toWorld.addDuringTeleport(newEntity);
            
            return newEntity;
        }
        else {
            entity.remove(Entity.RemovalReason.CHANGED_DIMENSION);
            ((IEEntity) entity).ip_unsetRemoved();
            
            McHelper.setEyePos(entity, newEyePos, newEyePos);
            McHelper.updateBoundingBox(entity);
            
            ((IEEntity) entity).ip_setWorld(toWorld);
            
            toWorld.addDuringTeleport(entity);
            
            Validate.isTrue(!entity.isRemoved());
            
            return entity;
        }
    }
    
    public Entity teleportVehicleAcrossDimensions(
        Entity entity,
        ResourceKey<Level> toDimension,
        Vec3 newEyePos
    ) {
        // avoid sending the remove entity packet
        teleportingEntities.add(entity);
        
        ServerLevel fromWorld = (ServerLevel) entity.level();
        ServerLevel toWorld = MiscHelper.getServer().getLevel(toDimension);
        
        Entity oldEntity = entity;
        Entity newEntity;
        newEntity = entity.getType().create(toWorld, EntitySpawnReason.LOAD);
        Validate.isTrue(newEntity != null);
        
        newEntity.restoreFrom(oldEntity);
        newEntity.setId(oldEntity.getId());
        McHelper.setEyePos(newEntity, newEyePos, newEyePos);
        McHelper.updateBoundingBox(newEntity);
        newEntity.setYHeadRot(oldEntity.getYHeadRot());
        
        oldEntity.remove(Entity.RemovalReason.CHANGED_DIMENSION);
        ((IEEntity) oldEntity).ip_unsetRemoved();
        
        toWorld.addDuringTeleport(newEntity);
        
        return newEntity;
    }
    
    private boolean doesEntityClusterContainPlayer(Entity entity) {
        if (entity instanceof Player) {
            return true;
        }
        List<Entity> passengerList = entity.getPassengers();
        if (passengerList.isEmpty()) {
            return false;
        }
        return passengerList.stream().anyMatch(this::doesEntityClusterContainPlayer);
    }
    
    public boolean isJustTeleported(Entity entity, long valveTickTime) {
        long currGameTime = McHelper.getServerGameTime();
        Long lastTeleportGameTime = this.lastTeleportGameTime.getOrDefault(entity, -100000L);
        return currGameTime - lastTeleportGameTime < valveTickTime;
    }
    
    public static Entity teleportEntityGeneral(Entity entity, Vec3 targetPos, ServerLevel targetWorld) {
        if (entity instanceof ServerPlayer serverPlayer) {
            of(serverPlayer.level().getServer()).forceTeleportPlayer(
                serverPlayer, targetWorld.dimension(), targetPos
            );
            return entity;
        }
        else {
            return teleportRegularEntityTo(entity, targetWorld.dimension(), targetPos);
        }
    }
    
    @SuppressWarnings("unchecked")
    public static <E extends Entity> E teleportRegularEntityTo(
        E entity, ResourceKey<Level> targetDim, Vec3 targetPos
    ) {
        if (entity.level().dimension() == targetDim) {
            entity.snapTo(
                targetPos.x,
                targetPos.y,
                targetPos.z,
                entity.getYRot(),
                entity.getXRot()
            );
            entity.setYHeadRot(entity.getYRot());
            return entity;
        }
        
        return (E) of(entity.level().getServer()).changeEntityDimension(
            entity,
            targetDim,
            targetPos.add(McHelper.getEyeOffset(entity)),
            true
        );
    }
    
    // make the mobs chase the player through portal
    // (only works in simple cases)
    private static void notifyChasersForPlayer(
        ServerPlayer player,
        Portal portal
    ) {
        List<Mob> chasers = McHelper.findEntitiesRough(
            Mob.class,
            player.level(),
            player.position(),
            1,
            e -> e.getTarget() == player
        );
        
        for (Mob chaser : chasers) {
            chaser.setTarget(null);
            notifyChaser(player, portal, chaser);
        }
    }
    
    private static void notifyChaser(
        ServerPlayer player,
        Portal portal,
        Mob chaser
    ) {
        Vec3 targetPos = player.position().add(portal.getNormal().scale(-0.1));
        
        UUID chaserId = chaser.getUUID();
        ServerLevel destWorld = ((ServerLevel) portal.getDestinationWorld());
        
        ServerTaskList.of(player.level().getServer()).addTask(MyTaskList.withRetryNumberLimit(
            140,
            () -> {
                if (chaser.isRemoved()) {
                    // the chaser teleported
                    Entity newChaser = destWorld.getEntity(chaserId);
                    if (newChaser instanceof Mob) {
                        ((Mob) newChaser).setTarget(player);
                        return true;
                    }
                    else {
                        return false;
                    }
                }
                
                if (chaser.position().distanceTo(targetPos) < 2) {
                    chaser.getMoveControl().setWantedPosition(
                        targetPos.x, targetPos.y, targetPos.z, 1
                    );
                }
                else {
                    @Nullable
                    Path path = chaser.getNavigation().createPath(
                        BlockPos.containing(targetPos), 0
                    );
                    chaser.getNavigation().moveTo(path, 1);
                }
                return false;
            },
            () -> {}
        ));
    }
    
    private void evacuatePlayersFromDimension(ServerLevel world) {
        // teleportation modifies the player list
        List<ServerPlayer> players = new ArrayList<>(
            MiscHelper.getServer().getPlayerList().getPlayers()
        );
        for (ServerPlayer player : players) {
            if (player.level().dimension() == world.dimension()) {
                ServerLevel overWorld = McHelper.getOverWorldOnServer();
                BlockPos spawnPos = overWorld.getRespawnData().pos();
                
                forceTeleportPlayer(
                    player, Level.OVERWORLD, Vec3.atCenterOf(spawnPos)
                );
                
                player.sendSystemMessage(Component.literal(
                    "Teleported to spawn pos because dimension %s had been removed".formatted(world.dimension().identifier())
                ));
            }
        }
    }
}
