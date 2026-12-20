/*
 * Immersive Portals Revamped - Create compatibility (M2).
 * Server-side contraption crossing and Create train portal-track registration for IP Nether portals.
 */
package qouteall.imm_ptl.core.compat.create_integration;

import com.mojang.logging.LogUtils;
import com.simibubi.create.api.contraption.train.PortalTrackProvider;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.trains.track.AllPortalTracks;
import com.simibubi.create.content.trains.track.TrackPortalAccess;
import com.simibubi.create.content.trains.track.UnloadedTrackException;
import net.createmod.catnip.math.BlockFace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.compat.IPPortalLookup;
import qouteall.imm_ptl.core.ducks.IEEntity;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalPlaceholderBlock;
import qouteall.imm_ptl.core.teleportation.ServerTeleportationManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class IPCreateCompat {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double STILL_EPSILON = 0.05;

    private static final Map<UUID, Vec3> LAST_CONT_CENTER = new HashMap<>();
    private static final Map<UUID, String> LAST_TRAIN_STATE = new HashMap<>();
    private static final Map<UUID, Double> LAST_TRAIN_Z = new HashMap<>();
    private static final Set<UUID> CONT_SUPPRESSED_UNTIL_CLEAR = new HashSet<>();
    private static final Map<UUID, Long> CONT_LAST_MOVE_TICK = new HashMap<>();

    private IPCreateCompat() {
    }

    public static void init() {
        try {
            AllPortalTracks.tryRegisterIntegration(
                McHelper.newResourceLocation("immersive_portals", "nether_portal_block"),
                new TrainPortalTrackProvider()
            );
            LOGGER.info("[IPCreate] Registered Create train track provider for immersive_portals:nether_portal_block");
        } catch (Throwable e) {
            LOGGER.warn("[IPCreate] Could not register Create train track provider: {}", e.toString());
        }
    }

    public static void tick(MinecraftServer server) {
        tickCreateContraptions(server);
    }

    private static void tickCreateContraptions(MinecraftServer server) {
        long tick = server.getTickCount();
        for (ServerLevel level : server.getAllLevels()) {
            List<Entity> entities = new ArrayList<>();
            for (Entity e : level.getAllEntities()) {
                entities.add(e);
            }
            for (Entity entity : entities) {
                if (!(entity instanceof AbstractContraptionEntity contraption) || contraption.isRemoved()) {
                    continue;
                }
                // Create trains cross through their track graph portal edge and own their
                // dimensional carriage entities/passengers; teleporting the carriage entity
                // here would move it off the graph and interrupt navigation.
                if (contraption instanceof com.simibubi.create.content.trains.entity.CarriageContraptionEntity carriage) {
                    logTrainPassengerState(level, carriage);
                    continue;
                }
                if (contraption.getVehicle() instanceof AbstractContraptionEntity) {
                    continue;
                }
                UUID uuid = contraption.getUUID();
                Entity top = contraption;
                while (top.getVehicle() != null) {
                    top = top.getVehicle();
                }
                LinkedHashSet<Entity> cluster = new LinkedHashSet<>();
                collectCluster(top, cluster);
                AABB hull = null;
                for (Entity e : cluster) {
                    AABB box = e.getBoundingBox();
                    hull = hull == null ? box : hull.minmax(box);
                }
                if (hull == null) {
                    continue;
                }
                hull = hull.inflate(0.5);
                Vec3 center = hull.getCenter();
                Vec3 previousCenter = LAST_CONT_CENTER.put(uuid, center);
                List<Portal> candidates = overlappingPortals(level, hull);
                if (candidates.isEmpty()) {
                    CONT_SUPPRESSED_UNTIL_CLEAR.remove(uuid);
                    continue;
                }
                if (CONT_SUPPRESSED_UNTIL_CLEAR.contains(uuid) || previousCenter == null) {
                    continue;
                }
                Portal portal = enteredPortal(candidates, previousCenter, center);
                if (portal == null) {
                    continue;
                }
                Long lastMove = CONT_LAST_MOVE_TICK.get(uuid);
                if (lastMove != null && tick - lastMove < 40) {
                    continue;
                }
                ServerLevel destLevel = server.getLevel(portal.getDestDim());
                if (destLevel == null) {
                    continue;
                }
                CONT_LAST_MOVE_TICK.put(uuid, tick);
                CONT_SUPPRESSED_UNTIL_CLEAR.add(uuid);
                LAST_CONT_CENTER.remove(uuid);
                moveCreateContraption(level, destLevel, portal, contraption, cluster);
            }
        }
    }

    private static void logTrainPassengerState(ServerLevel level, com.simibubi.create.content.trains.entity.CarriageContraptionEntity carriage) {
        double z = carriage.getZ();
        double lastZ = LAST_TRAIN_Z.getOrDefault(carriage.getUUID(), z);
        boolean moving = Math.abs(z - lastZ) > 0.02;
        LAST_TRAIN_Z.put(carriage.getUUID(), z);
        List<String> passengers = new ArrayList<>();
        if (carriage.getContraption() != null) {
            for (Entity passenger : carriage.getPassengers()) {
                Integer seat = carriage.getContraption().getSeatMapping().get(passenger.getUUID());
                passengers.add(passenger.getName().getString() + "@" + seat);
            }
        }
        passengers.sort(String::compareTo);
        String state = level.dimension().identifier() + "|" + passengers + "|" + (moving ? "move" : "stop");
        String previous = LAST_TRAIN_STATE.put(carriage.getUUID(), state);
        if (!state.equals(previous)) {
            LOGGER.info("[IPTrain] dim={} pos=({}, {}, {}) moving={} passengers={}",
                level.dimension().identifier(),
                Math.round(carriage.getX() * 100.0) / 100.0,
                Math.round(carriage.getY() * 100.0) / 100.0,
                Math.round(z * 100.0) / 100.0,
                moving, passengers);
        }
    }

    private static void collectCluster(Entity entity, LinkedHashSet<Entity> out) {
        if (!out.add(entity)) {
            return;
        }
        for (Entity passenger : entity.getPassengers()) {
            collectCluster(passenger, out);
        }
    }

    private static void moveCreateContraption(
        ServerLevel level, ServerLevel destLevel, Portal portal,
        AbstractContraptionEntity contraption, LinkedHashSet<Entity> cluster
    ) {
        IdentityHashMap<Entity, Entity> vehicleLinks = new IdentityHashMap<>();
        for (Entity e : cluster) {
            if (e.getVehicle() != null && cluster.contains(e.getVehicle())) {
                vehicleLinks.put(e, e.getVehicle());
            }
        }
        IdentityHashMap<Entity, Vec3> velocities = new IdentityHashMap<>();
        for (Entity e : cluster) {
            velocities.put(e, e.getDeltaMovement());
        }
        List<Integer> seatIndexes = new ArrayList<>();
        List<Entity> seatChildren = new ArrayList<>();
        if (contraption.getContraption() != null) {
            for (Entity p : cluster) {
                if (p.getVehicle() == contraption) {
                    Integer seat = contraption.getContraption().getSeatMapping().get(p.getUUID());
                    if (seat != null) {
                        seatChildren.add(p);
                        seatIndexes.add(seat);
                    }
                }
            }
        }
        for (Entity e : cluster) {
            if (e.getVehicle() != null) {
                ((IEEntity) e).ip_removeVehicleSilently();
            }
        }
        ServerTeleportationManager manager = ServerTeleportationManager.of(level.getServer());
        IdentityHashMap<Entity, Entity> after = new IdentityHashMap<>();
        for (Entity e : cluster) {
            Vec3 destEye = portal.transformPoint(e.getEyePosition());
            try {
                if (e instanceof ServerPlayer sp) {
                    manager.teleportPlayer(sp, destLevel.dimension(), destEye, true);
                    after.put(e, sp);
                } else {
                    Entity moved = manager.changeEntityDimension(e, destLevel.dimension(), destEye, true);
                    after.put(e, moved != null ? moved : e);
                }
            } catch (Throwable ex) {
                LOGGER.warn("[IPCreate] contraption entity {} teleport failed: {}", e.getType(), ex.toString());
            }
        }
        for (var link : vehicleLinks.entrySet()) {
            Entity child = after.get(link.getKey());
            Entity vehicle = after.get(link.getValue());
            if (child != null && vehicle != null && !child.isRemoved() && !vehicle.isRemoved()
                && child.level() == destLevel && vehicle.level() == destLevel) {
                child.startRiding(vehicle, true, true);
            }
        }
        Entity newContraption = after.get(contraption);
        for (int i = 0; i < seatChildren.size(); i++) {
            Entity newChild = after.get(seatChildren.get(i));
            if (newContraption instanceof AbstractContraptionEntity ce && newChild != null
                && !newChild.isRemoved() && newChild.level() == destLevel && !newChild.isPassenger()) {
                try {
                    ce.addSittingPassenger(newChild, seatIndexes.get(i));
                } catch (Throwable ex) {
                    LOGGER.warn("[IPCreate] contraption passenger remount failed: {}", ex.toString());
                }
            }
        }
        for (var entry : after.entrySet()) {
            Entity moved = entry.getValue();
            if (moved != null && !moved.isRemoved()) {
                Vec3 v = velocities.get(entry.getKey());
                if (v != null) {
                    moved.setDeltaMovement(v);
                }
            }
        }
        LOGGER.info("[IPCreate] Create contraption {} crossed portal to {} ({} entities)",
            contraption.getType(), destLevel.dimension().identifier(), cluster.size());
    }

    private static List<Portal> overlappingPortals(ServerLevel level, AABB hull) {
        List<Portal> result = new ArrayList<>();
        for (Portal portal : IPPortalLookup.touching(level, hull, p -> true)) {
            if (!portal.isPortalValid() || portal.isRemoved()) {
                continue;
            }
            if (!portal.getBoundingBox().intersects(hull)) {
                continue;
            }
            if (Math.abs(portal.getScale() - 1.0) > 1.0E-4) {
                continue;
            }
            result.add(portal);
        }
        return result;
    }

    private static @Nullable Portal enteredPortal(List<Portal> candidates, Vec3 previousCenter, Vec3 center) {
        Vec3 step = center.subtract(previousCenter);
        if (step.length() < STILL_EPSILON) {
            return null;
        }
        Portal best = null;
        double bestDot = 0.0;
        for (Portal portal : candidates) {
            Vec3 into = portal.transformPoint(center).subtract(portal.getDestPos())
                .subtract(center.subtract(portal.getOriginPos())).normalize();
            double dot = step.normalize().dot(into);
            if (dot > 0.1 && dot > bestDot) {
                bestDot = dot;
                best = portal;
            }
        }
        if (best == null) {
            for (Portal portal : candidates) {
                double side = portal.getNormal().scale(-1.0).dot(step);
                if (side > 0.0) {
                    return portal;
                }
            }
        }
        return best;
    }

    private static final class TrainPortalTrackProvider implements PortalTrackProvider {
        @Override
        public @Nullable Exit findExit(ServerLevel source, BlockFace inbound) {
            if (!inbound.getFace().getAxis().isHorizontal()) {
                return null;
            }
            BlockPos sourcePortalPos = inbound.getConnectedPos();
            BlockState sourceState = TrackPortalAccess.state(source, sourcePortalPos);
            if (!(sourceState.getBlock() instanceof PortalPlaceholderBlock)) {
                return null;
            }
            Portal portal = findPortalForBlock(source, sourcePortalPos);
            if (portal == null) {
                LOGGER.info("[IPCreate] No IP portal entity at placeholder {}", sourcePortalPos);
                return null;
            }
            ServerLevel target = source.getServer().getLevel(portal.getDestDim());
            if (target == null || !source.isAllowedToEnterPortal(target)) {
                return null;
            }
            Vec3 sourceCenter = Vec3.atCenterOf(sourcePortalPos);
            Vec3 mapped = portal.transformPoint(sourceCenter);
            BlockPos mappedPos = BlockPos.containing(mapped);
            BlockPos targetPortalPos = findPlaceholderNear(target, mappedPos);
            if (targetPortalPos == null) {
                LOGGER.info("[IPCreate] No target placeholder near {} in {}", mappedPos, target.dimension().identifier());
                return null;
            }
            Direction sourceDir = inbound.getFace();
            Vec3 mappedDir = portal.transformPoint(sourceCenter.add(Vec3.atLowerCornerOf(sourceDir.getUnitVec3i())))
                .subtract(mapped);
            Direction exitDir = Direction.getNearest((int) Math.round(mappedDir.x), 0, (int) Math.round(mappedDir.z), null);
            if (exitDir.getAxis().isVertical()) {
                return null;
            }
            if (exitDir.getAxis() != sourceState.getValue(PortalPlaceholderBlock.AXIS)) {
                exitDir = exitDir.getClockWise();
            }
            BlockPos targetTrackPos = targetPortalPos.relative(exitDir);
            LOGGER.info("[IPCreate] Train track portal exit {} -> {} at {} dir {}",
                sourcePortalPos, target.dimension().identifier(), targetTrackPos, exitDir);
            return new Exit(target, new BlockFace(targetTrackPos, exitDir.getOpposite()));
        }

        private static @Nullable Portal findPortalForBlock(ServerLevel level, BlockPos pos) {
            Vec3 center = Vec3.atCenterOf(pos);
            Portal best = null;
            double bestDist = Double.MAX_VALUE;
            for (Portal portal : IPPortalLookup.touching(level, new AABB(pos), p -> true)) {
                if (portal.isRemoved() || !portal.isPortalValid() || Math.abs(portal.getScale() - 1.0) > 1.0E-4) {
                    continue;
                }
                if (!portal.getBoundingBox().inflate(0.6).contains(center)) {
                    continue;
                }
                double dist = center.distanceToSqr(portal.getOriginPos());
                if (dist < bestDist) {
                    bestDist = dist;
                    best = portal;
                }
            }
            return best;
        }

        private static @Nullable BlockPos findPlaceholderNear(ServerLevel target, BlockPos center) {
            List<BlockPos> candidates = new ArrayList<>();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        candidates.add(center.offset(dx, dy, dz));
                    }
                }
            }
            candidates.sort((a, b) -> Double.compare(
                a.distSqr(center), b.distSqr(center)));
            boolean unloaded = false;
            BlockPos unloadedPos = null;
            for (BlockPos pos : candidates) {
                try {
                    BlockState state = TrackPortalAccess.state(target, pos);
                    if (state.getBlock() instanceof PortalPlaceholderBlock) {
                        return pos;
                    }
                } catch (UnloadedTrackException e) {
                    unloaded = true;
                    unloadedPos = pos;
                }
            }
            if (unloaded && unloadedPos != null) {
                throw new UnloadedTrackException(target.dimension(), List.of(unloadedPos));
            }
            return null;
        }
    }
}
