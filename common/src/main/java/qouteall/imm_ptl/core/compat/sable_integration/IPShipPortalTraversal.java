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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.compat.IPPortalLookup;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.q_misc_util.my_util.DQuaternion;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    }

    public static void tick(MinecraftServer server) {
        if (!sablePresent) {
            return;
        }
        if (SubLevelPhysicsSystem.IN_PHYSICS_STEP) {
            return;
        }
        long tick = server.getTickCount();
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

        List<Portal> candidates = overlappingPortals(level, hull);
        if (candidates.isEmpty()) {
            SUPPRESSED_UNTIL_CLEAR.remove(shipId);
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
        IPSableBridge.Moved moved = IPSableBridge.moveThroughPortal(sub, level, destLevel, destPos, rotation);
        if (moved == null) {
            LOGGER.warn("[IPShipPortal] move failed for ship {}", shipId);
        } else {
            LOGGER.info("[IPShipPortal] ship {} arrived in {} at {} (plot-space shift {})",
                shipId, destLevel.dimension().identifier(), toVec3(moved.sub()), moved.shift());
        }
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
