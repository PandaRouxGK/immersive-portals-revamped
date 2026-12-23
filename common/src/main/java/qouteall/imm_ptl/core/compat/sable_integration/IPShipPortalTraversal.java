/*
 * Immersive Portals Revamped - modified file.
 * Original: Immersive Aeronautics 1.1.4 by ItsSoBread (Apache License 2.0), a derivative of
 * Immersive Portals for NeoForge (iPortalTeam; Apache License 2.0). Modified for Immersive
 * Portals Revamped, 2026. This project's changes are licensed under the PolyForm Shield
 * License 1.0.0; the original code stays under the Apache License 2.0. See NOTICE.
 *
 * Port to our Fabric 26.4.1 base of the Immersive Portals Revamped 1.21.1 straddle model:
 * the sub-level stays in the plot of its source dimension while it straddles a portal and the
 * hand-off to the destination happens only once the whole hull has crossed the plane, carrying
 * pose and velocity mapped through the portal (crash journal, saved sessions and load hold).
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.compat.IPPortalLookup;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.teleportation.ServerTeleportationManager;
import qouteall.q_misc_util.my_util.DQuaternion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Server-side portal driver for Sable sub-levels (Sable classes only referenced here).
 * <ul>
 *     <li>While the hull straddles a portal plane, a session (ship, portal) is open and saved; the
 *     sub-level keeps its physics, its plot and its motion in the source dimension and the client
 *     renders the part behind the plane through the portal view.</li>
 *     <li>Once the whole hull has crossed the plane (all corners behind), the ship is handed off:
 *     serialized, removed from the source, reloaded in the destination with its pose and velocity
 *     mapped through the portal, with a crash journal entry around the move.</li>
 *     <li>A ship reloaded while straddling is held at its saved pose until the destination is ready
 *     and reopens its saved session.</li>
 * </ul>
 */
public final class IPShipPortalTraversal {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int COOLDOWN_TICKS = 100;
    private static final double MAX_SUBLEVEL_VOLUME = 2000000.0;
    private static final int HOLD_MAX_TICKS = 100;
    /** A portal whose plane is horizontal (normal mostly vertical), e.g. a floor portal. */
    private static final double FLOOR_PORTAL_MIN_NORMAL_Y = 0.7;
    /** Distance at which a hull counts as touching a floor portal plane. */
    private static final double FLOOR_CONTACT_EPS = 0.06;
    /** A ship that just arrived on a floor portal stays untouched while it rests this close to it. */
    private static final double ARRIVAL_GUARD_RADIUS = 5.0;

    private static final Map<UUID, Long> LAST_MOVE_TICK = new HashMap<>();
    private static final Set<UUID> SUPPRESSED_UNTIL_CLEAR = new HashSet<>();
    private static final Map<UUID, AABB> LAST_HULL = new HashMap<>();
    /** Last carrier position per straddling ship, used to carry seated/passive entities continuously. */
    private static final Map<UUID, Vector3d> STRADDLE_CARRY_POS = new HashMap<>();
    /** Entities currently carried by a straddling ship, so the portal entity does not teleport them mid-straddle. */
    private static final Map<UUID, Set<UUID>> CARRIED_BY_SHIP = new HashMap<>();
    /** Short client-visible memory of carried entities (integrated server shares statics) so the portal does not mirror-teleport them. */
    private static final Map<UUID, Long> CARRIED_RECENT = new HashMap<>();
    private record CameraCheck(net.minecraft.server.level.ServerPlayer player, long startTick) {}
    private static final List<CameraCheck> CAMERA_CHECKS = new ArrayList<>();
    private static final Map<UUID, Hold> HOLDING = new HashMap<>();
    /** Where a ship arrived through a floor portal, so landing back on that portal does not send it back. */
    private record ArrivalGuard(String dimension, Vec3 pos) {}
    private static final Map<UUID, ArrivalGuard> ARRIVAL_GUARD = new HashMap<>();
    private static final Set<UUID> HOLD_DONE = new HashSet<>();
    private static final Set<MinecraftServer> JOURNAL_SCANNED =
        Collections.newSetFromMap(new IdentityHashMap<>());
    private static MinecraftServer pauseServer = null;
    private static boolean sablePresent = false;

    private record Hold(Pose3d pose, long startTick) {
    }

    private IPShipPortalTraversal() {
    }

    /** True when Sable is loaded. Checked once. */
    public static boolean isSablePresent() {
        return sablePresent;
    }

    public static void init(boolean present) {
        sablePresent = present;
        if (present) {
            LOGGER.info("[IPShipPortal] Sable present: straddle sessions and continuous hand-off enabled");
        }
    }

    public static void clearState() {
        LAST_MOVE_TICK.clear();
        SUPPRESSED_UNTIL_CLEAR.clear();
        LAST_HULL.clear();
        HOLDING.clear();
        HOLD_DONE.clear();
        ARRIVAL_GUARD.clear();
        STRADDLE_CARRY_POS.clear();
        CARRIED_BY_SHIP.clear();
        CARRIED_RECENT.clear();
        JOURNAL_SCANNED.clear();
        pauseServer = null;
        IPSableStraddleImages.clearState();
        IPStraddleSeatProxies.clearState();
        IPShipPortalSync.reset();
    }

    public static void tick(MinecraftServer server) {
        if (!sablePresent) {
            return;
        }
        long tick = server.getTickCount();
        if (!CAMERA_CHECKS.isEmpty()) {
            for (CameraCheck cc : new ArrayList<>(CAMERA_CHECKS)) {
                long age = tick - cc.startTick();
                if (age < 1) {
                    continue;
                }
                if (cc.player().isRemoved()) {
                    CAMERA_CHECKS.remove(cc);
                    continue;
                }
                LOGGER.info("[IPShipPortal] server camera check +{} ticks: player {} pos {} yRot {} xRot {} dim {}",
                    age, cc.player().getType(), cc.player().position(), cc.player().getYRot(), cc.player().getXRot(),
                    cc.player().level().dimension().identifier());
                if (age >= 3) {
                    CAMERA_CHECKS.remove(cc);
                }
            }
        }
        try {
            IPShipPortalSync.tick(server, tick);
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] ship view sync failed: {}", e.toString());
        }
        if (SubLevelPhysicsSystem.IN_PHYSICS_STEP) {
            return;
        }
        if (JOURNAL_SCANNED.add(server)) {
            try {
                IPShipPortalJournal.replayPending(server);
            } catch (Throwable e) {
                LOGGER.warn("[IPShipPortal] journal replay failed: {}", e.toString());
            }
        }
        try {
            syncPauseState(server);
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] pause state sync failed: {}", e.toString());
        }
        HashSet<UUID> seen = new HashSet<>();
        for (ServerLevel level : server.getAllLevels()) {
            try {
                scanLevel(server, level, tick, seen);
            } catch (Throwable e) {
                LOGGER.warn("[IPShipPortal] scan failed in {}: {}", level.dimension().identifier(), e.toString());
            }
        }
        LAST_HULL.keySet().retainAll(seen);
        STRADDLE_CARRY_POS.keySet().retainAll(seen);
        CARRIED_BY_SHIP.keySet().retainAll(seen);
        HOLD_DONE.retainAll(seen);
        HOLDING.keySet().retainAll(seen);
        try {
            IPSableStraddleImages.retainShips(seen);
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] pruning straddle images failed: {}", e.toString());
        }
        try {
            IPStraddleSeatProxies.retainShips(seen);
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] pruning seat proxies failed: {}", e.toString());
        }
    }

    /**
     * Persists Sable's per-level physics pause flag in the world data and restores it on load.
     * The first tick after a server start applies the saved value, later ticks record command changes.
     */
    private static void syncPauseState(MinecraftServer server) {
        IPSablePhysicsPauseStorage storage = IPSablePhysicsPauseStorage.of(server);
        boolean first = pauseServer != server;
        if (first) {
            pauseServer = server;
            for (ServerLevel level : server.getAllLevels()) {
                ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
                if (container == null) {
                    continue;
                }
                Boolean saved = storage.get(level.dimension().identifier().toString());
                if (saved != null && saved) {
                    container.physicsSystem().setPaused(true);
                    LOGGER.info("[IPShipPortal] restored Sable physics pause in {}", level.dimension().identifier());
                }
            }
        }
        for (ServerLevel level : server.getAllLevels()) {
            ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container == null) {
                continue;
            }
            String dim = level.dimension().identifier().toString();
            boolean current = container.physicsSystem().getPaused();
            Boolean stored = storage.get(dim);
            if (first) {
                if (stored == null) {
                    storage.set(dim, current);
                }
            } else if (stored == null || stored != current) {
                storage.set(dim, current);
                LOGGER.info("[IPShipPortal] Sable physics pause in {} is now {}", dim, current);
            }
        }
    }

    private static void scanLevel(MinecraftServer server, ServerLevel level, long tick, Set<UUID> seen) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        List<ServerSubLevel> subLevels = container.getAllSubLevels();
        if (subLevels.isEmpty()) {
            return;
        }
        for (ServerSubLevel sub : List.copyOf(subLevels)) {
            if (sub.isRemoved()) {
                continue;
            }
            seen.add(sub.getUniqueId());
            try {
                considerShip(server, level, container, sub, tick);
            } catch (Throwable e) {
                LOGGER.warn("[IPShipPortal] ship {} failed: {}", sub.getUniqueId(), e.toString());
            }
        }
    }

    private static void considerShip(
        MinecraftServer server, ServerLevel level, ServerSubLevelContainer container, ServerSubLevel sub, long tick
    ) {
        UUID shipId = sub.getUniqueId();
        AABB tightHull = IPSableBridge.worldAabb(sub);
        double volume = tightHull.getXsize() * tightHull.getYsize() * tightHull.getZsize();
        if (volume > MAX_SUBLEVEL_VOLUME) {
            return;
        }
        IPStraddleSavedSessions saved = IPStraddleSavedSessions.of(server);

        Hold hold = HOLDING.get(shipId);
        if (hold != null) {
            updateHold(server, level, container, sub, hold, tick, saved);
            return;
        }
        if (!HOLD_DONE.contains(shipId)) {
            List<UUID> savedPortals = saved.portalsOf(shipId);
            if (!savedPortals.isEmpty()) {
                Hold newHold = new Hold(new Pose3d(sub.logicalPose()), tick);
                HOLDING.put(shipId, newHold);
                HOLD_DONE.add(shipId);
                LOGGER.info("[IPShipPortal] ship {} loaded while straddling {} portal(s): holding at {} until the destination is ready",
                    shipId, savedPortals.size(), toVec3(sub));
                updateHold(server, level, container, sub, newHold, tick, saved);
                return;
            }
            HOLD_DONE.add(shipId);
        }

        ArrivalGuard guard = ARRIVAL_GUARD.get(shipId);
        if (guard != null) {
            if (guard.dimension().equals(level.dimension().identifier().toString())
                && toVec3(sub).distanceTo(guard.pos()) < ARRIVAL_GUARD_RADIUS) {
                return;
            }
            ARRIVAL_GUARD.remove(shipId);
        }

        AABB inflated = tightHull.inflate(1.0);
        AABB prevHull = LAST_HULL.put(shipId, tightHull);
        List<Portal> portals = overlappingPortals(level, inflated);
        List<Portal> tightPortals = overlappingPortals(level, tightHull);
        if (tightPortals.isEmpty()) {
            SUPPRESSED_UNTIL_CLEAR.remove(shipId);
        }

        // Forget saved sessions whose portal is no longer near the ship.
        for (UUID savedPortal : saved.portalsOf(shipId)) {
            boolean near = false;
            for (Portal portal : portals) {
                if (portal.getUUID().equals(savedPortal)) {
                    near = true;
                    break;
                }
            }
            if (!near) {
                saved.remove(shipId, savedPortal);
            }
        }

        if (portals.isEmpty() || SUPPRESSED_UNTIL_CLEAR.contains(shipId)) {
            IPSableStraddleImages.update(level, container, sub, List.of(), tick);
            return;
        }

        Portal handoffPortal = null;
        List<Portal> straddlingPortals = new java.util.ArrayList<>();
        for (Portal portal : portals) {
            double[] range = cornerDistanceRange(portal, tightHull);
            double minDist = range[0];
            double maxDist = range[1];
            boolean straddling = minDist < 0.0 && maxDist > 0.0;
            boolean crossing = false;
            if (maxDist < 0.0 && prevHull != null) {
                double prevMax = cornerDistanceRange(portal, prevHull)[1];
                crossing = prevMax >= 0.0;
            }
            // A floor portal has solid ground right behind its plane (or the hull rests on the plane),
            // so the whole hull can never get behind the plane: hand off as soon as the hull touches it.
            boolean floorContact = false;
            if (isFloorPortal(portal) && hullOverPortalOpening(portal, tightHull)
                && minDist <= FLOOR_CONTACT_EPS && maxDist >= -FLOOR_CONTACT_EPS) {
                double centreDist = portal.getDistanceToPlane(tightHull.getCenter());
                // Ignore a hull that slipped entirely behind the plane; it is leaving the portal.
                floorContact = maxDist > FLOOR_CONTACT_EPS || centreDist > -0.5;
                if (floorContact) {
                    LOGGER.info(
                        "[IPShipPortal] floor portal contact for ship {} via portal {}: minDist={} maxDist={} centreDist={}",
                        shipId, portal.getUUID(), String.format("%.3f", minDist),
                        String.format("%.3f", maxDist), String.format("%.3f", centreDist)
                    );
                }
            }
            boolean handoff = crossing || floorContact;
            if (straddling && !floorContact) {
                saved.add(shipId, portal.getUUID());
                straddlingPortals.add(portal);
            } else if (!handoff) {
                saved.remove(shipId, portal.getUUID());
            }
            if (handoff && handoffPortal == null) {
                handoffPortal = portal;
            }
        }
        try {
            IPSableStraddleImages.update(level, container, sub, straddlingPortals, tick);
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] straddle image update failed for ship {}: {}", shipId, e.toString());
        }
        try {
            IPStraddleSeatProxies.update(level, sub, straddlingPortals, tick);
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] updating seat proxies failed for ship {}: {}", shipId, e.toString());
        }
        if (!straddlingPortals.isEmpty()) {
            try {
                carryStraddlingEntities(level, sub);
            } catch (Throwable e) {
                LOGGER.warn("[IPShipPortal] carrying straddle entities failed for ship {}: {}", shipId, e.toString());
            }
        } else {
            STRADDLE_CARRY_POS.remove(shipId);
            CARRIED_BY_SHIP.remove(shipId);
        }
        if (handoffPortal == null) {
            return;
        }
        Long lastMove = LAST_MOVE_TICK.get(shipId);
        if (lastMove != null && tick - lastMove < COOLDOWN_TICKS) {
            return;
        }
        ServerLevel destLevel = server.getLevel(handoffPortal.getDestDim());
        if (destLevel == null) {
            return;
        }
        handOff(level, destLevel, container, sub, handoffPortal, saved, tick);
    }

    /**
     * Holds a reloaded straddling ship at its saved pose (zero velocity, body pinned) until every
     * saved portal's destination has loaded the chunk under the mapped ship position, or a timeout.
     */
    private static void updateHold(
        MinecraftServer server, ServerLevel level, ServerSubLevelContainer container, ServerSubLevel sub,
        Hold hold, long tick, IPStraddleSavedSessions saved
    ) {
        UUID shipId = sub.getUniqueId();
        AABB pinHull = hullAt(hold.pose());
        List<Portal> portals = overlappingPortals(level, pinHull.inflate(1.0));
        boolean anySavedPortalNear = false;
        boolean ready = true;
        for (UUID portalId : saved.portalsOf(shipId)) {
            Portal found = null;
            for (Portal portal : portals) {
                if (portal.getUUID().equals(portalId)) {
                    found = portal;
                    break;
                }
            }
            if (found == null) {
                continue;
            }
            anySavedPortalNear = true;
            ServerLevel dest = server.getLevel(found.getDestDim());
            Vec3 pinPos = new Vec3(hold.pose().position().x(), hold.pose().position().y(), hold.pose().position().z());
            Vec3 mapped = found.transformPoint(pinPos);
            if (dest == null || !dest.isLoaded(BlockPos.containing(mapped.x, mapped.y, mapped.z))) {
                ready = false;
                break;
            }
        }
        boolean timeout = tick - hold.startTick() > HOLD_MAX_TICKS;
        if (!anySavedPortalNear || ready || timeout) {
            HOLDING.remove(shipId);
            if (!anySavedPortalNear) {
                for (UUID portalId : saved.portalsOf(shipId)) {
                    saved.remove(shipId, portalId);
                }
            }
            LOGGER.info("[IPShipPortal] ship {} released from straddle load hold ({}), resuming at {}",
                shipId, timeout && !ready ? "timeout" : "destination ready", toVec3(sub));
            return;
        }
        try {
            sub.logicalPose().set(hold.pose());
            sub.updateLastPose();
            PhysicsPipeline pipeline = container.physicsSystem().getPipeline();
            pipeline.teleport(sub, hold.pose().position(), hold.pose().orientation());
            pipeline.resetVelocity(sub);
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] holding ship {} failed: {}", shipId, e.toString());
        }
    }

    private static AABB hullAt(Pose3d pose) {
        // The held pose is inside the portal opening; a small box around its position is enough to find nearby portals.
        double x = pose.position().x();
        double y = pose.position().y();
        double z = pose.position().z();
        return new AABB(x - 2.0, y - 2.0, z - 2.0, x + 2.0, y + 2.0, z + 2.0);
    }

    /**
     * Carries entities that sit or ride on a straddling ship but are not moved by Sable itself
     * (for example a passenger of a vehicle on the deck) by the ship's per-tick displacement.
     * Sable-tracked entities already follow the sub-level and are skipped.
     */
    private static void carryStraddlingEntities(ServerLevel level, ServerSubLevel sub) {
        UUID shipId = sub.getUniqueId();
        Vector3d current = new Vector3d(sub.logicalPose().position());
        Vector3d previous = STRADDLE_CARRY_POS.put(shipId, current);
        double dx = previous == null ? 0.0 : current.x - previous.x;
        double dy = previous == null ? 0.0 : current.y - previous.y;
        double dz = previous == null ? 0.0 : current.z - previous.z;
        boolean moved = Math.abs(dx) + Math.abs(dy) + Math.abs(dz) >= 1.0e-5;
        Set<UUID> carriedNow = new HashSet<>();
        CARRIED_BY_SHIP.put(shipId, carriedNow);
        AABB hull = IPSableBridge.worldAabb(sub).inflate(1.5);
        for (Entity e : level.getAllEntities()) {
            if (e.isRemoved() || e instanceof Portal) {
                continue;
            }
            if (!hull.contains(e.position().add(0, 0.1, 0))) {
                continue;
            }
            // Skip entities Sable already moves with the sub-level (or whose root vehicle is tracked).
            boolean tracked = false;
            try {
                Entity root = e;
                while (root.getVehicle() != null) {
                    root = root.getVehicle();
                }
                dev.ryanhcode.sable.sublevel.SubLevel ts = dev.ryanhcode.sable.Sable.HELPER.getTrackingSubLevel(root);
                if (ts != null && shipId.equals(ts.getUniqueId())) {
                    tracked = true;
                }
                dev.ryanhcode.sable.sublevel.SubLevel vs = dev.ryanhcode.sable.Sable.HELPER.getVehicleSubLevel(root);
                if (vs != null && shipId.equals(vs.getUniqueId())) {
                    tracked = true;
                }
            } catch (Throwable ignored) {
            }
            carriedNow.add(e.getUUID());
            CARRIED_RECENT.put(e.getUUID(), System.currentTimeMillis() + 1500L);
            if (tracked || !moved) {
                continue;
            }
            double nx = e.getX() + dx;
            double ny = e.getY() + dy;
            double nz = e.getZ() + dz;
            if (e instanceof net.minecraft.server.level.ServerPlayer sp) {
                sp.connection.teleport(nx, ny, nz, sp.getYRot(), sp.getXRot());
            } else {
                e.setPos(nx, ny, nz);
                e.syncPosition = true;
                e.needsSync = true;
            }
        }
    }

    public static boolean isCarriedByStraddle(Entity entity) {
        if (CARRIED_BY_SHIP.isEmpty() && CARRIED_RECENT.isEmpty()) {
            return false;
        }
        UUID id = entity.getUUID();
        for (Set<UUID> set : CARRIED_BY_SHIP.values()) {
            if (set.contains(id)) {
                return true;
            }
        }
        Long until = CARRIED_RECENT.get(id);
        if (until != null) {
            if (until > System.currentTimeMillis()) {
                return true;
            }
            CARRIED_RECENT.remove(id);
        }
        return false;
    }

    private static void handOff(
        ServerLevel level, ServerLevel destLevel, ServerSubLevelContainer container, ServerSubLevel sub,
        Portal portal, IPStraddleSavedSessions saved, long tick
    ) {
        UUID shipId = sub.getUniqueId();
        Vec3 shipPos = toVec3(sub);
        Vec3 destPos = portal.transformPoint(shipPos);
        AABB sourceHull = IPSableBridge.worldAabb(sub);
        Quaterniond rotation = portalRotation(portal);

        // Find room for the hull next to the destination portal (as IP Revamped does): a ship that
        // arrives inside terrain or another ship sinks through the world and Sable deletes it.
        Vec3 clearPos = findClearArrival(destLevel, shipId, sourceHull, destPos, portal);
        if (clearPos == null) {
            LOGGER.info("[IPShipPortal] no room for ship {} on the far side of portal {} in {}; crossing refused",
                shipId, portal.getUUID(), destLevel.dimension().identifier());
            LAST_MOVE_TICK.put(shipId, tick);
            pushBackOutOfPortal(sub, portal);
            return;
        }
        if (!clearPos.equals(destPos)) {
            LOGGER.info("[IPShipPortal] arrival clearance moved ship {} from {} to {}", shipId, destPos, clearPos);
        }
        destPos = clearPos;

        Vector3d linear = new Vector3d();
        Vector3d angular = new Vector3d();
        try {
            RigidBodyHandle handle = RigidBodyHandle.of(sub);
            if (handle != null) {
                handle.getLinearVelocity(linear);
                handle.getAngularVelocity(angular);
            }
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] could not read ship {} velocity: {}", shipId, e.toString());
        }
        if (rotation != null) {
            rotation.transform(linear);
            rotation.transform(angular);
        }
        IPSableBridge.Velocity carried = new IPSableBridge.Velocity(linear, angular);
        LOGGER.info(
            "[IPShipPortal] ship {} crossed portal plane in {} -> {} at {} (hand-off, velocity {})",
            shipId, level.dimension().identifier(), destLevel.dimension().identifier(), destPos, linear
        );
        IPSableStraddleImages.removeShip(shipId);
        IPStraddleSeatProxies.removeShip(shipId);

        AttachedEntities attached = null;
        try {
            attached = collectAttachedEntities(level, sub);
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] collecting entities with ship {} failed: {}", shipId, e.toString());
        }
        if (attached != null) {
            // Sable kicks plot entities during removeSubLevel; a player still riding one is
            // dismounted with a teleport that sends an obsolete source-dimension position packet.
            // Detach the ride links first, the remount happens after the dimension change.
            for (Entity e : attached.toMove()) {
                if (e instanceof net.minecraft.server.level.ServerPlayer sp && sp.getVehicle() != null) {
                    ((qouteall.imm_ptl.core.ducks.IEEntity) sp).ip_removeVehicleSilently();
                }
            }
        }
        IPSableBridge.Moved moved = IPSableBridge.moveThroughPortal(sub, level, destLevel, destPos, rotation, carried);
        if (moved == null) {
            LOGGER.warn("[IPShipPortal] hand-off failed for ship {}; it stays in {} and is pushed back", shipId, level.dimension().identifier());
            LAST_MOVE_TICK.put(shipId, tick);
            pushBackOutOfPortal(sub, portal);
            return;
        }
        LAST_MOVE_TICK.put(shipId, tick);
        SUPPRESSED_UNTIL_CLEAR.add(shipId);
        LAST_HULL.remove(shipId);
        STRADDLE_CARRY_POS.remove(shipId);
        CARRIED_BY_SHIP.remove(shipId);
        for (UUID portalId : saved.portalsOf(shipId)) {
            saved.remove(shipId, portalId);
        }
        Vector3d arrivedVelocity = new Vector3d();
        try {
            RigidBodyHandle handle = RigidBodyHandle.of(moved.sub());
            if (handle != null) {
                handle.getLinearVelocity(arrivedVelocity);
            }
        } catch (Throwable ignored) {
        }
        LOGGER.info("[IPShipPortal] ship {} arrived in {} at {} with velocity {} (plot-space shift {})",
            shipId, destLevel.dimension().identifier(), toVec3(moved.sub()), arrivedVelocity, moved.shift());
        if (attached != null) {
            try {
                moveAttachedEntities(level, destLevel, portal, attached, moved.shift());
            } catch (Throwable e) {
                LOGGER.warn("[IPShipPortal] moving entities with ship {} failed: {}", shipId, e.toString());
            }
        }
        ARRIVAL_GUARD.put(shipId, new ArrivalGuard(destLevel.dimension().identifier().toString(), destPos));
        try {
            IPShipPortalSync.onShipArrived(destLevel, moved.sub());
        } catch (Throwable ignored) {
        }
    }

    /** True when the portal plane is horizontal (floor/ceiling portal). */
    private static boolean isFloorPortal(Portal portal) {
        return Math.abs(portal.getNormal().y) > FLOOR_PORTAL_MIN_NORMAL_Y;
    }

    /** True when the hull centre projects onto the portal opening (small margin). */
    private static boolean hullOverPortalOpening(Portal portal, AABB hull) {
        Vec3 local = hull.getCenter().subtract(portal.getOriginPos());
        double w = local.dot(portal.getAxisW());
        double h = local.dot(portal.getAxisH());
        return Math.abs(w) <= portal.getWidth() * 0.5 + 1.0 && Math.abs(h) <= portal.getHeight() * 0.5 + 1.0;
    }

    /**
     * Finds room for the hull next to the destination portal, following IP Revamped's arrival clearance:
     * the mapped hull must overlap no terrain, no portal and no other ship. Positions are searched outwards from
     * the portal, up, sideways and a little down (never back towards the portal), preferring the cheapest offset.
     * Returns null when nothing in reach is clear; the caller then refuses the crossing.
     */
    private static Vec3 findClearArrival(
        ServerLevel destLevel, UUID shipId, AABB srcHull, Vec3 destPos, Portal portal
    ) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            Vec3 corner = new Vec3(
                (i & 1) == 0 ? srcHull.minX : srcHull.maxX,
                (i & 2) == 0 ? srcHull.minY : srcHull.maxY,
                (i & 4) == 0 ? srcHull.minZ : srcHull.maxZ
            );
            Vec3 mapped = portal.transformPoint(corner);
            minX = Math.min(minX, mapped.x); maxX = Math.max(maxX, mapped.x);
            minY = Math.min(minY, mapped.y); maxY = Math.max(maxY, mapped.y);
            minZ = Math.min(minZ, mapped.z); maxZ = Math.max(maxZ, mapped.z);
        }
        AABB box = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        if (!isArrivalBlocked(destLevel, box, shipId)) {
            return destPos;
        }
        Vec3 outDir = portal.getContentDirection();
        double outLength = outDir.length();
        if (outLength > 1.0e-6) {
            outDir = outDir.scale(1.0 / outLength);
        } else {
            outDir = Vec3.ZERO;
        }
        final int reachSideways = 12;
        final int reachUp = 24;
        final int reachDown = 8;
        Vec3 best = null;
        double bestCost = Double.POSITIVE_INFINITY;
        for (int dy = -reachDown; dy <= reachUp; dy++) {
            for (int dx = -reachSideways; dx <= reachSideways; dx++) {
                for (int dz = -reachSideways; dz <= reachSideways; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) {
                        continue;
                    }
                    double along = dx * outDir.x + dy * outDir.y + dz * outDir.z;
                    if (along < -1.0) {
                        continue;
                    }
                    double horizontal = Math.sqrt(dx * dx + dz * dz);
                    double cost = (dy >= 0 ? dy : -2.0 * dy)
                        + 1.5 * horizontal
                        + Math.max(0.0, -along);
                    if (cost >= bestCost) {
                        continue;
                    }
                    AABB moved = box.move(dx, dy, dz);
                    if (isArrivalBlocked(destLevel, moved, shipId)) {
                        continue;
                    }
                    best = destPos.add(dx, dy, dz);
                    bestCost = cost;
                }
            }
        }
        return best;
    }

    /** True when the mapped hull at {@code box} overlaps terrain, a portal or another ship in the destination. */
    private static boolean isArrivalBlocked(ServerLevel destLevel, AABB box, UUID shipId) {
        AABB probe = box.deflate(0.05);
        if (!destLevel.noCollision(probe)) {
            return true;
        }
        AABB grown = box.inflate(1.0);
        ServerSubLevelContainer container = SubLevelContainer.getContainer(destLevel);
        if (container != null) {
            for (ServerSubLevel other : container.getAllSubLevels()) {
                if (other.isRemoved() || shipId.equals(other.getUniqueId())) {
                    continue;
                }
                if (IPSableBridge.worldAabb(other).intersects(grown)) {
                    return true;
                }
            }
        }
        for (Portal other : IPPortalLookup.touching(destLevel, grown, p -> true)) {
            if (other.isRemoved() || !other.isPortalValid()) {
                continue;
            }
            if (other.getBoundingBox().intersects(box)) {
                return true;
            }
        }
        return false;
    }

    /** Refused or failed crossing: removes the ship's velocity into the portal and pushes it back out. */
    private static void pushBackOutOfPortal(ServerSubLevel sub, Portal portal) {
        try {
            RigidBodyHandle body = RigidBodyHandle.of(sub);
            if (body == null) {
                return;
            }
            Vec3 normal = portal.getNormal().normalize();
            Vector3d linear = body.getLinearVelocity(new Vector3d());
            double into = linear.x * normal.x + linear.y * normal.y + linear.z * normal.z;
            double change = Math.max(0.0, -into) + 1.0;
            Vector3d angular = body.getAngularVelocity(new Vector3d());
            body.addLinearAndAngularVelocity(
                new Vector3d(normal.x * change, normal.y * change, normal.z * change), angular.negate(new Vector3d())
            );
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] could not push ship {} back out of the portal: {}", sub.getUniqueId(), e.toString());
        }
    }

    /** Minimum and maximum portal-plane distance over the eight corners of the hull. */
    private static double[] cornerDistanceRange(Portal portal, AABB hull) {
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            Vec3 corner = new Vec3(
                (i & 1) == 0 ? hull.minX : hull.maxX,
                (i & 2) == 0 ? hull.minY : hull.maxY,
                (i & 4) == 0 ? hull.minZ : hull.maxZ
            );
            double d = portal.getDistanceToPlane(corner);
            min = Math.min(min, d);
            max = Math.max(max, d);
        }
        return new double[]{min, max};
    }

    private record AttachedEntities(
        LinkedHashSet<Entity> toMove,
        IdentityHashMap<Entity, Entity> vehicleLinks,
        IdentityHashMap<Entity, Boolean> plotResident,
        IdentityHashMap<Entity, Vec3> plotPositions
    ) {
    }

    /**
     * Collects entities standing on the ship (tracked sub-level), riding a vehicle on the ship,
     * inside the hull box, or living in the ship's plot (e.g. Create SeatEntity on the deck),
     * plus their vehicles and passengers. Called before the ship moves.
     */
    private static AttachedEntities collectAttachedEntities(ServerLevel level, ServerSubLevel sub) {
        UUID shipId = sub.getUniqueId();
        AABB hull = IPSableBridge.worldAabb(sub).inflate(0.5);
        LinkedHashSet<Entity> toMove = new LinkedHashSet<>();
        IdentityHashMap<Entity, Boolean> plotResident = new IdentityHashMap<>();
        for (Entity e : level.getAllEntities()) {
            if (e.isRemoved() || e instanceof Portal) {
                continue;
            }
            boolean onShip = hull.contains(e.position().add(0, 0.1, 0));
            boolean inPlot = false;
            try {
                dev.ryanhcode.sable.sublevel.SubLevel tracking = dev.ryanhcode.sable.Sable.HELPER.getTrackingSubLevel(e);
                if (tracking != null && shipId.equals(tracking.getUniqueId())) {
                    onShip = true;
                }
                dev.ryanhcode.sable.sublevel.SubLevel vehicleSub = dev.ryanhcode.sable.Sable.HELPER.getVehicleSubLevel(e);
                if (vehicleSub != null && shipId.equals(vehicleSub.getUniqueId())) {
                    onShip = true;
                }
                dev.ryanhcode.sable.sublevel.SubLevel containing = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, e.position());
                if (containing != null && shipId.equals(containing.getUniqueId())) {
                    onShip = true;
                    inPlot = true;
                }
            } catch (Throwable ignored) {
            }
            if (!onShip) {
                continue;
            }
            toMove.add(e);
            if (inPlot) {
                plotResident.put(e, true);
            }
            Entity v = e.getVehicle();
            while (v != null) {
                toMove.add(v);
                v = v.getVehicle();
            }
        }
        if (toMove.isEmpty()) {
            return new AttachedEntities(toMove, new IdentityHashMap<>(), plotResident, new IdentityHashMap<>());
        }
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Entity e : new ArrayList<>(toMove)) {
                if (e.isRemoved()) {
                    continue;
                }
                for (Entity p : e.getPassengers()) {
                    if (toMove.add(p)) {
                        changed = true;
                    }
                }
            }
        }
        // also mark plot-resident vehicles added through the vehicle chain
        for (Entity e : toMove) {
            if (plotResident.containsKey(e)) {
                continue;
            }
            try {
                dev.ryanhcode.sable.sublevel.SubLevel containing = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, e.position());
                if (containing != null && shipId.equals(containing.getUniqueId())) {
                    plotResident.put(e, true);
                }
            } catch (Throwable ignored) {
            }
        }
        IdentityHashMap<Entity, Vec3> plotPositions = new IdentityHashMap<>();
        for (Entity e : toMove) {
            if (Boolean.TRUE.equals(plotResident.get(e))) {
                plotPositions.put(e, e.position());
            }
        }
        IdentityHashMap<Entity, Entity> vehicleLinks = new IdentityHashMap<>();
        for (Entity e : toMove) {
            Entity v = e.getVehicle();
            if (v != null && toMove.contains(v)) {
                vehicleLinks.put(e, v);
            }
        }
        return new AttachedEntities(toMove, vehicleLinks, plotResident, plotPositions);
    }

    private static void moveAttachedEntities(
        ServerLevel level, ServerLevel destLevel, Portal portal,
        AttachedEntities attached, net.minecraft.core.BlockPos plotShift
    ) {
        LinkedHashSet<Entity> toMove = attached.toMove();
        IdentityHashMap<Entity, Entity> vehicleLinks = attached.vehicleLinks();
        IdentityHashMap<Entity, Boolean> plotResident = attached.plotResident();
        IdentityHashMap<Entity, Vec3> plotPositions = attached.plotPositions();
        Set<Entity> vehiclesToSync = new java.util.HashSet<>(vehicleLinks.values());
        for (Entity e : new ArrayList<>(toMove)) {
            if (e.getVehicle() != null) {
                vehiclesToSync.add(e.getVehicle());
                if (e instanceof net.minecraft.server.level.ServerPlayer sp) {
                    // Sable's dismount placement teleports the player and sends a source-dimension
                    // position packet that desyncs the portal crossing; detach the links only.
                    ((qouteall.imm_ptl.core.ducks.IEEntity) sp).ip_removeVehicleSilently();
                } else {
                    e.stopRiding();
                }
            }
        }
        // Tell clients the old vehicle has no passengers before any remove/add or dimension
        // packet. Otherwise the client still thinks the player rides the old copy, and its own
        // dimension change drags that copy and remounts the player on it at the stale source pose.
        for (Entity vehicle : vehiclesToSync) {
            if (!vehicle.isRemoved()) {
                net.minecraft.network.protocol.game.ClientboundSetPassengersPacket packet =
                    new net.minecraft.network.protocol.game.ClientboundSetPassengersPacket(vehicle);
                for (net.minecraft.server.level.ServerPlayer p : level.players()) {
                    p.connection.send(packet);
                }
                LOGGER.info("[IPShipPortal] sent empty passenger packet for old vehicle {} (id {})",
                    vehicle.getType(), vehicle.getId());
            }
        }
        // Drop stale Sable tracking/plot transforms so the entity packets use the destination pose.
        for (Entity e : toMove) {
            if (Boolean.TRUE.equals(plotResident.get(e))) {
                continue;
            }
            try {
                ((dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension) e)
                    .sable$setTrackingSubLevel(null);
                ((dev.ryanhcode.sable.mixinterface.entity.entities_stick_sublevels.EntityStickExtension) e)
                    .sable$setPlotPosition(null);
            } catch (Throwable ignored) {
            }
        }
        ServerTeleportationManager manager = ServerTeleportationManager.of(level.getServer());
        IdentityHashMap<Entity, Entity> after = new IdentityHashMap<>();
        // Plot-resident vehicles (e.g. Create SeatEntity) first, then world-space entities and players.
        List<Entity> ordered = new ArrayList<>(toMove);
        ordered.sort((a, b) -> {
            int plot = Boolean.compare(
                Boolean.TRUE.equals(plotResident.get(b)), Boolean.TRUE.equals(plotResident.get(a))
            );
            if (plot != 0) {
                return plot;
            }
            return Boolean.compare(a instanceof net.minecraft.server.level.ServerPlayer, b instanceof net.minecraft.server.level.ServerPlayer);
        });
        for (Entity e : ordered) {
            boolean plot = Boolean.TRUE.equals(plotResident.get(e));
            if (e.isRemoved() && !plot) {
                continue;
            }
            if (plot) {
                // Sable kicks plot entities out of the sub-level while moving it (and a Create
                // SeatEntity discards itself once it has no passenger): spawn a fresh copy in
                // the destination plot at the shifted plot position.
                Vec3 base = plotPositions.getOrDefault(e, e.position());
                Vec3 pos = base.add(plotShift.getX(), plotShift.getY(), plotShift.getZ());
                Entity fresh = e.getType().create(destLevel, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                if (fresh != null) {
                    fresh.snapTo(pos.x, pos.y, pos.z, e.getYRot(), e.getXRot());
                    fresh.setYHeadRot(e.getYHeadRot());
                    destLevel.addFreshEntity(fresh);
                    after.put(e, fresh);
                    LOGGER.info("[IPShipPortal] respawned plot entity {} at {}", e.getType(), pos);
                }
                if (!e.isRemoved()) {
                    e.remove(Entity.RemovalReason.DISCARDED);
                }
                continue;
            }
            Vec3 destEye = portal.transformPoint(e.getEyePosition());
            try {
                if (e instanceof net.minecraft.server.level.ServerPlayer sp) {
                    manager.teleportPlayer(sp, destLevel.dimension(), destEye, true);
                    after.put(e, sp);
                } else {
                    Entity moved = manager.changeEntityDimension(e, destLevel.dimension(), destEye, true);
                    after.put(e, moved != null ? moved : e);
                }
            } catch (Throwable ex) {
                LOGGER.warn("[IPShipPortal] entity {} teleport with ship failed: {}", e.getType(), ex.toString());
            }
        }
        // Remount right away so seat vehicles (Create SeatEntity discards itself without a
        // passenger) stay alive; the client re-processes a passenger packet that arrives early.
        for (java.util.Map.Entry<Entity, Entity> link : vehicleLinks.entrySet()) {
            Entity child = after.get(link.getKey());
            Entity vehicle = after.get(link.getValue());
            if (child != null && vehicle != null && !child.isRemoved() && !vehicle.isRemoved()
                && child.level() == destLevel && vehicle.level() == destLevel) {
                if (child instanceof net.minecraft.server.level.ServerPlayer sp) {
                    ((qouteall.imm_ptl.core.ducks.IEServerPlayerEntity) sp)
                        .ip_startRidingWithoutTeleportRequest(vehicle);
                    LOGGER.info("[IPShipPortal] remounted {} on {} at dest pos {} yRot {} xRot {} (vehicle at {})",
                        child.getType(), vehicle.getType(), sp.position(), sp.getYRot(), sp.getXRot(), vehicle.position());
                    CAMERA_CHECKS.add(new CameraCheck(sp, level.getServer().getTickCount()));
                } else {
                    child.startRiding(vehicle, true, false);
                    LOGGER.info("[IPShipPortal] remounted {} on {} at {}", child.getType(), vehicle.getType(), vehicle.position());
                }
            }
        }
        LOGGER.info("[IPShipPortal] moved {} entities with ship ({})",
            toMove.size(), plotResident.size() + " plot-resident");
    }

    private static List<Portal> overlappingPortals(ServerLevel level, AABB hull) {
        List<Portal> result = new ArrayList<>();
        for (Portal portal : IPPortalLookup.touching(level, hull, p -> true)) {
            if (!portal.isPortalValid()) {
                continue;
            }
            if (portal.isRemoved()) {
                continue;
            }
            if (!portal.getBoundingBox().intersects(hull)) {
                continue;
            }
            if (Math.abs(portal.getScale() - 1.0) > 1.0E-4) {
                continue;
            }
            if (!portal.getTeleportable() || portal.getDestDim() == null) {
                continue;
            }
            if (portal instanceof qouteall.imm_ptl.core.portal.Mirror) {
                continue;
            }
            if (portal instanceof qouteall.imm_ptl.core.portal.nether_portal.BreakablePortalEntity breakable
                && !breakable.isIntactNow()) {
                LOGGER.info("[IPShipPortal] ignoring and breaking {}: its portal blocks are no longer in place", portal);
                breakable.breakPortalNow();
                continue;
            }
            result.add(portal);
        }
        return result;
    }

    private static Quaterniond portalRotation(Portal portal) {
        try {
            DQuaternion r = portal.getRotation();
            return r == null ? null : new Quaterniond(r.getX(), r.getY(), r.getZ(), r.getW());
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] heading transform failed, keeping orientation: {}", e.toString());
            return null;
        }
    }

    private static Vec3 toVec3(ServerSubLevel sub) {
        var pos = sub.logicalPose().position();
        return new Vec3(pos.x(), pos.y(), pos.z());
    }
}
