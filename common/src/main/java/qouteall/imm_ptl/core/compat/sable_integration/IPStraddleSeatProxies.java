/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Destination-side visual proxies for seated riders on a straddling Sable ship: the rider stays
 * in the source dimension (no teleport, no falling, hand-off unchanged) while a proxy entity at
 * the mapped position exists in the destination, the way IPStraddleSeats/IPSeatProxies places
 * a seat proxy on the destination side.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.portal.Portal;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Each straddling (ship, portal) pair keeps destination-side proxy entities for seated riders
 * (players or entities riding a vehicle / carrying passengers on the deck) whose head or body
 * part passed the portal plane inside the opening. The real rider is never moved: its client
 * position and the hand-off seating stay exactly as before. The proxy is a Mannequin for a
 * player (same profile) or a copy of the entity type for a mob, tagged and discarded as soon as
 * the part leaves the opening or the ship is handed off / removed.
 */
public final class IPStraddleSeatProxies {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String TAG = "ip_straddle_seat_proxy";

    private record Key(UUID ship, UUID portal, UUID sourceEntity) {
    }

    private static final class Proxy {
        Entity entity;
        ResourceKey<Level> destDim;
        long createdTick;
    }

    private static final Map<Key, Proxy> PROXIES = new HashMap<>();
    private static final Set<Key> HIDDEN_LOGGED = new HashSet<>();
    private static final double MAPPED_VIEWER_RANGE = 96.0;

    private IPStraddleSeatProxies() {
    }

    public static void clearState() {
        for (Proxy proxy : new ArrayList<>(PROXIES.values())) {
            discardProxy(proxy);
        }
        PROXIES.clear();
        HIDDEN_LOGGED.clear();
    }

    public static void removeShip(UUID shipId) {
        PROXIES.entrySet().removeIf(entry -> {
            if (entry.getKey().ship().equals(shipId)) {
                discardProxy(entry.getValue());
                return true;
            }
            return false;
        });
        HIDDEN_LOGGED.removeIf(k -> k.ship().equals(shipId));
    }

    public static void retainShips(Set<UUID> seen) {
        PROXIES.entrySet().removeIf(entry -> {
            if (!seen.contains(entry.getKey().ship())) {
                discardProxy(entry.getValue());
                return true;
            }
            return false;
        });
    }

    /**
     * Updates the destination proxies of one ship for the portals it currently straddles.
     * Empty {@code straddling} removes all proxies of the ship.
     */
    public static void update(
        ServerLevel level, ServerSubLevel sub, List<Portal> straddling, long tick
    ) {
        UUID shipId = sub.getUniqueId();
        if (straddling.isEmpty()) {
            removeShip(shipId);
            return;
        }
        Set<Key> alive = new HashSet<>();
        AABB hull = IPSableBridge.worldAabb(sub).inflate(2.0);
        List<Entity> candidates = new ArrayList<>();
        try {
            for (Entity e : level.getAllEntities()) {
                if (e == null || e.isRemoved() || e instanceof Portal || e.entityTags().contains(TAG)) {
                    continue;
                }
                if (!e.isPassenger() && e.getPassengers().isEmpty()) {
                    continue;
                }
                if (!hull.contains(e.position())) {
                    continue;
                }
                candidates.add(e);
            }
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] scanning seat proxy candidates failed: {}", e.toString());
            return;
        }
        for (Portal portal : straddling) {
            ServerLevel destLevel = level.getServer().getLevel(portal.getDestDim());
            if (destLevel == null) {
                continue;
            }
            // When a player is in the destination near this portal, the client draws the mapped
            // hull geometry clipped to the portal window (IPSableCrossPortalRender). Hide the
            // server proxy entities so the same rider is not shown twice.
            if (hasDestinationViewer(destLevel, portal)) {
                for (Entity source : candidates) {
                    Key key = new Key(shipId, portal.getUUID(), source.getUUID());
                    Proxy existing = PROXIES.remove(key);
                    if (existing != null) {
                        discardProxy(existing);
                    }
                    if (HIDDEN_LOGGED.add(key)) {
                        LOGGER.info(
                            "[IPShipPortal] seat proxy hidden for {} on ship {} via portal {}: destination viewer in {} near mapped render",
                            source.getType().toString(), shipId, portal.getUUID(),
                            destLevel.dimension().identifier()
                        );
                    }
                }
                continue;
            }
            for (Entity source : candidates) {
                Key key = new Key(shipId, portal.getUUID(), source.getUUID());
                if (!isPartlyBehindOpening(portal, source)) {
                    continue;
                }
                alive.add(key);
                Proxy existing = PROXIES.get(key);
                if (existing != null && existing.entity != null && !existing.entity.isRemoved()
                    && existing.destDim == destLevel.dimension()) {
                    placeProxy(existing.entity, portal, source);
                    continue;
                }
                if (existing != null) {
                    discardProxy(existing);
                    PROXIES.remove(key);
                }
                Entity proxy = createProxy(destLevel, source);
                if (proxy == null) {
                    continue;
                }
                placeProxy(proxy, portal, source);
                destLevel.addFreshEntity(proxy);
                Proxy holder = new Proxy();
                holder.entity = proxy;
                holder.destDim = destLevel.dimension();
                holder.createdTick = tick;
                PROXIES.put(key, holder);
                LOGGER.info(
                    "[IPShipPortal] seat proxy created for {} on ship {} via portal {} in {} at {}",
                    source.getType().toString(), shipId, portal.getUUID(),
                    destLevel.dimension().identifier(), proxy.position()
                );
            }
        }
        PROXIES.entrySet().removeIf(entry -> {
            if (entry.getKey().ship().equals(shipId) && !alive.contains(entry.getKey())) {
                discardProxy(entry.getValue());
                return true;
            }
            return false;
        });
    }

    private static boolean hasDestinationViewer(ServerLevel destLevel, Portal portal) {
        Vec3 center = portal.getDestPos();
        double maxSq = MAPPED_VIEWER_RANGE * MAPPED_VIEWER_RANGE;
        for (ServerPlayer player : destLevel.players()) {
            if (player != null && !player.isRemoved() && player.distanceToSqr(center) <= maxSq) {
                return true;
            }
        }
        return false;
    }

    private static Entity createProxy(ServerLevel destLevel, Entity source) {
        try {
            Entity proxy;
            if (source instanceof ServerPlayer player) {
                Mannequin mannequin = EntityTypes.MANNEQUIN.create(destLevel, EntitySpawnReason.COMMAND);
                if (mannequin == null) {
                    return null;
                }
                try {
                    Field field = Mannequin.class.getDeclaredField("DATA_PROFILE");
                    field.setAccessible(true);
                    @SuppressWarnings("unchecked")
                    EntityDataAccessor<ResolvableProfile> accessor =
                        (EntityDataAccessor<ResolvableProfile>) field.get(null);
                    mannequin.getEntityData().set(
                        accessor, ResolvableProfile.createResolved(player.getGameProfile())
                    );
                } catch (Throwable ignored) {
                }
                proxy = mannequin;
            } else {
                EntityType<?> type = source.getType();
                proxy = type.create(destLevel, EntitySpawnReason.COMMAND);
            }
            if (proxy == null) {
                return null;
            }
            proxy.addTag(TAG);
            proxy.setNoGravity(true);
            proxy.noPhysics = true;
            proxy.setSilent(true);
            proxy.setPermanentlyInvulnerable(true);
            if (proxy instanceof Mob mob) {
                mob.setNoAi(true);
                mob.setPersistenceRequired();
            }
            proxy.setDeltaMovement(Vec3.ZERO);
            return proxy;
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] creating seat proxy failed: {}", e.toString());
            return null;
        }
    }

    private static void placeProxy(Entity proxy, Portal portal, Entity source) {
        try {
            Vec3 mapped = portal.transformPoint(source.position());
            Vec3 look = portal.transformLocalVec(source.getLookAngle());
            float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
            float pitch = (float) Math.toDegrees(Math.atan2(-look.y, Math.sqrt(look.x * look.x + look.z * look.z)));
            proxy.snapTo(mapped.x, mapped.y, mapped.z, yaw, pitch);
            proxy.setDeltaMovement(Vec3.ZERO);
            proxy.setNoGravity(true);
            proxy.noPhysics = true;
        } catch (Throwable ignored) {
        }
    }

    private static boolean isPartlyBehindOpening(Portal portal, Entity entity) {
        AABB box = entity.getBoundingBox();
        double halfW = portal.getWidth() * 0.5 + 0.5;
        double halfH = portal.getHeight() * 0.5 + 0.5;
        boolean behind = false;
        for (int i = 0; i < 8; i++) {
            Vec3 corner = new Vec3(
                (i & 1) == 0 ? box.minX : box.maxX,
                (i & 2) == 0 ? box.minY : box.maxY,
                (i & 4) == 0 ? box.minZ : box.maxZ
            );
            Vec3 local = portal.transformFromWorldToPortalLocal(corner);
            if (local.z < -0.005 && Math.abs(local.x) <= halfW && Math.abs(local.y) <= halfH) {
                behind = true;
                break;
            }
        }
        return behind;
    }

    private static void discardProxy(Proxy proxy) {
        if (proxy == null || proxy.entity == null) {
            return;
        }
        try {
            if (!proxy.entity.isRemoved()) {
                proxy.entity.discard();
            }
        } catch (Throwable ignored) {
        }
        proxy.entity = null;
    }
}
