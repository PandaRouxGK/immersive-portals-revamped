/*
 * Immersive Portals Revamped - modified file.
 * Original: Immersive Aeronautics 1.1.4 by ItsSoBread (Apache License 2.0), a derivative of
 * Immersive Portals for NeoForge (iPortalTeam; Apache License 2.0). Modified for Immersive
 * Portals Revamped, 2026. This project's changes are licensed under the PolyForm Shield
 * License 1.0.0; the original code stays under the Apache License 2.0. See NOTICE.
 *
 * M1 port to our Fabric 26.4.1 base: one-step ship crossing, no ipa_rapier, no straddle.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.compat.IPPortalLookup;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.teleportation.ServerTeleportationManager;
import qouteall.q_misc_util.my_util.DQuaternion;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.UUID;

/**
 * Server-side one-step ship-through-portal driver (Sable classes only referenced here).
 * Every 4 ticks scans every sub-level of every level; a ship whose hull intersects a scale-1
 * portal that it is moving into is moved to the destination level in one step and suppressed
 * until it is clear of portals again.
 */
public final class IPShipPortalTraversal {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SCAN_INTERVAL_TICKS = 4;
    private static final int COOLDOWN_TICKS = 100;
    private static final double MAX_SUBLEVEL_VOLUME = 2000000.0;
    private static final double STILL_EPSILON = 0.05;

    private static final Map<UUID, Long> LAST_MOVE_TICK = new HashMap<>();
    private static final Set<UUID> SUPPRESSED_UNTIL_CLEAR = new HashSet<>();
    private static final Map<UUID, Vec3> LAST_HULL_CENTER = new HashMap<>();
    private static boolean sablePresent = false;

    private IPShipPortalTraversal() {
    }

    /** True when Sable is loaded. Checked once. */
    public static boolean isSablePresent() {
        return sablePresent;
    }

    public static void init(boolean present) {
        sablePresent = present;
        if (present) {
            LOGGER.info("[IPShipPortal] Sable present: one-step ship crossing enabled (no ipa_rapier)");
        }
    }

    public static void clearState() {
        LAST_MOVE_TICK.clear();
        SUPPRESSED_UNTIL_CLEAR.clear();
        LAST_HULL_CENTER.clear();
        IPShipPortalSync.reset();
    }

    public static void tick(MinecraftServer server) {
        if (!sablePresent) {
            return;
        }
        long tick = server.getTickCount();
        try {
            IPShipPortalSync.tick(server, tick);
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] ship view sync failed: {}", e.toString());
        }
        if (SubLevelPhysicsSystem.IN_PHYSICS_STEP) {
            return;
        }
        if (tick % SCAN_INTERVAL_TICKS != 0L) {
            return;
        }
        HashSet<UUID> seen = new HashSet<>();
        for (ServerLevel level : server.getAllLevels()) {
            try {
                scanLevel(server, level, tick, seen);
            } catch (Throwable e) {
                LOGGER.warn("[IPShipPortal] scan failed in {}: {}", level.dimension().identifier(), e.toString());
            }
        }
        LAST_HULL_CENTER.keySet().retainAll(seen);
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
                considerShip(server, level, sub, tick);
            } catch (Throwable e) {
                LOGGER.warn("[IPShipPortal] ship {} failed: {}", sub.getUniqueId(), e.toString());
            }
        }
    }

    private static void considerShip(MinecraftServer server, ServerLevel level, ServerSubLevel sub, long tick) {
        UUID shipId = sub.getUniqueId();
        AABB hull = IPSableBridge.worldAabb(sub).inflate(1.0);
        double volume = hull.getXsize() * hull.getYsize() * hull.getZsize();
        if (volume > MAX_SUBLEVEL_VOLUME) {
            return;
        }
        Vec3 center = hull.getCenter();
        Vec3 previousCenter = LAST_HULL_CENTER.put(shipId, center);
        if (previousCenter == null) {
            return;
        }

        List<Portal> tight = overlappingPortals(level, IPSableBridge.worldAabb(sub));
        if (tight.isEmpty()) {
            SUPPRESSED_UNTIL_CLEAR.remove(shipId);
        }
        List<Portal> candidates = overlappingPortals(level, hull);
        if (candidates.isEmpty()) {
            return;
        }
        if (SUPPRESSED_UNTIL_CLEAR.contains(shipId)) {
            return;
        }

        Portal portal = enteredPortal(candidates, previousCenter, center);
        if (portal == null) {
            return;
        }
        Long lastMove = LAST_MOVE_TICK.get(shipId);
        if (lastMove != null && tick - lastMove < COOLDOWN_TICKS) {
            return;
        }
        ServerLevel destLevel = server.getLevel(portal.getDestDim());
        if (destLevel == null) {
            return;
        }
        moveThroughPortal(level, destLevel, sub, portal, tick);
    }

    private static void moveThroughPortal(ServerLevel level, ServerLevel destLevel, ServerSubLevel sub, Portal portal, long tick) {
        UUID shipId = sub.getUniqueId();
        Vec3 shipPos = toVec3(sub);
        Vec3 destPos = portal.transformPoint(shipPos);
        Quaterniond rotation = portalRotation(portal);
        LOGGER.info(
            "[IPShipPortal] ship {} entered portal in {} -> {} at {} (one step){}",
            shipId, level.dimension().identifier(), destLevel.dimension().identifier(), destPos,
            rotation == null ? "" : " (turned)"
        );
        LAST_MOVE_TICK.put(shipId, tick);
        SUPPRESSED_UNTIL_CLEAR.add(shipId);
        LAST_HULL_CENTER.remove(shipId);
        try {
            IPShipPortalSync.onShipLeftDimension(level.getServer(), shipId, level.dimension());
        } catch (Throwable ignored) {
        }
        try {
            moveAttachedEntities(level, destLevel, sub, portal);
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] moving entities with ship {} failed: {}", shipId, e.toString());
        }
        IPSableBridge.Moved moved = IPSableBridge.moveThroughPortal(sub, level, destLevel, destPos, rotation);
        if (moved == null) {
            LOGGER.warn("[IPShipPortal] move failed for ship {}", shipId);
        } else {
            LOGGER.info("[IPShipPortal] ship {} arrived in {} at {} (plot-space shift {})",
                shipId, destLevel.dimension().identifier(), toVec3(moved.sub()), moved.shift());
            try {
                IPShipPortalSync.onShipArrived(destLevel, moved.sub());
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * Moves entities standing on the ship (tracked sub-level) or riding a vehicle that is on the ship
     * (including riders of those entities) to the destination level with the ship, keeping vehicle links.
     */
    private static void moveAttachedEntities(ServerLevel level, ServerLevel destLevel, ServerSubLevel sub, Portal portal) {
        UUID shipId = sub.getUniqueId();
        AABB hull = IPSableBridge.worldAabb(sub).inflate(0.5);
        LinkedHashSet<Entity> toMove = new LinkedHashSet<>();
        for (Entity e : level.getAllEntities()) {
            if (e.isRemoved()) {
                continue;
            }
            boolean onShip = hull.contains(e.position().add(0, 0.1, 0));
            try {
                dev.ryanhcode.sable.sublevel.SubLevel tracking = dev.ryanhcode.sable.Sable.HELPER.getTrackingSubLevel(e);
                if (tracking != null && shipId.equals(tracking.getUniqueId())) {
                    onShip = true;
                }
                dev.ryanhcode.sable.sublevel.SubLevel vehicleSub = dev.ryanhcode.sable.Sable.HELPER.getVehicleSubLevel(e);
                if (vehicleSub != null && shipId.equals(vehicleSub.getUniqueId())) {
                    onShip = true;
                }
            } catch (Throwable ignored) {
            }
            if (!onShip) {
                continue;
            }
            toMove.add(e);
            Entity v = e.getVehicle();
            while (v != null) {
                toMove.add(v);
                v = v.getVehicle();
            }
        }
        if (toMove.isEmpty()) {
            return;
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
        java.util.IdentityHashMap<Entity, Entity> vehicleLinks = new IdentityHashMap<>();
        for (Entity e : toMove) {
            Entity v = e.getVehicle();
            if (v != null && toMove.contains(v)) {
                vehicleLinks.put(e, v);
            }
        }
        for (Entity e : new ArrayList<>(toMove)) {
            if (e.getVehicle() != null) {
                e.stopRiding();
            }
        }
        ServerTeleportationManager manager = ServerTeleportationManager.of(level.getServer());
        IdentityHashMap<Entity, Entity> after = new IdentityHashMap<>();
        for (Entity e : toMove) {
            if (e.isRemoved()) {
                continue;
            }
            Vec3 destEye = portal.transformPoint(e.getEyePosition());
            try {
                if (e instanceof net.minecraft.server.level.ServerPlayer sp) {
                    manager.teleportPlayer(sp, destLevel.dimension(), destEye);
                    after.put(e, sp);
                } else {
                    Entity moved = manager.changeEntityDimension(e, destLevel.dimension(), destEye, true);
                    after.put(e, moved != null ? moved : e);
                }
            } catch (Throwable ex) {
                LOGGER.warn("[IPShipPortal] entity {} teleport with ship failed: {}", e.getType(), ex.toString());
            }
        }
        for (java.util.Map.Entry<Entity, Entity> link : vehicleLinks.entrySet()) {
            Entity child = after.get(link.getKey());
            Entity vehicle = after.get(link.getValue());
            if (child != null && vehicle != null && !child.isRemoved() && !vehicle.isRemoved()) {
                child.startRiding(vehicle, true, false);
            }
        }
        LOGGER.info("[IPShipPortal] moved {} entities with ship {}", toMove.size(), shipId);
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
            // The portal's content direction points from the source side into the destination.
            Vec3 into = portal.transformPoint(center).subtract(portal.getDestPos())
                .subtract(center.subtract(portal.getOriginPos())).normalize();
            double dot = step.normalize().dot(into);
            if (dot > 0.1 && dot > bestDot) {
                bestDot = dot;
                best = portal;
            }
        }
        if (best == null) {
            // Moving into the portal plane: use the portal normal pointing to the source side.
            for (Portal portal : candidates) {
                double side = portal.getNormal().scale(-1.0).dot(step);
                if (side > 0.0) {
                    return portal;
                }
            }
        }
        return best;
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
