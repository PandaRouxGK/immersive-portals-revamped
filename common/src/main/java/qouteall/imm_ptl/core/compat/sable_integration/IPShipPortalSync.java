/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * M1 port: shows Sable ships through portals to players in another dimension.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.network.packets.ClientboundSableSnapshotDualPacket;
import dev.ryanhcode.sable.network.packets.ClientboundSableSnapshotInfoDualPacket;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundFinalizeSubLevelPacket;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundStartTrackingSubLevelPacket;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundStopTrackingSubLevelPacket;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import dev.ryanhcode.sable.sublevel.plot.SubLevelPlayerChunkSender;
import dev.ryanhcode.sable.sublevel.system.SubLevelTrackingSystem;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.portal.Portal;
import org.joml.Vector2i;
import org.joml.Vector3f;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.chunk_loading.ImmPtlChunkTracking;
import qouteall.imm_ptl.core.network.PacketRedirection;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Server half of "show Sable ships through portals". Every 10 ticks, for each sub-level, samples
 * the chunks its hull covers and asks IP's chunk tracking which players view them from another
 * dimension through a portal. A visible ship gets Sable's start/finalize/chunk packets, wrapped as
 * IP redirected packets, and then one movement snapshot each tick.
 */
public final class IPShipPortalSync {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int RESCAN_INTERVAL_TICKS = 10;
    private static final int MAX_FOOTPRINT_SAMPLES = 4;
    private static final int MAX_SHIPS_PER_PLAYER = 16;

    private static final Map<UUID, Map<UUID, Synced>> SYNCED = new HashMap<>();
    private static final Map<UUID, ResourceKey<Level>> LAST_DIM = new HashMap<>();
    private static final Map<UUID, Long> LAST_SNAPSHOT_MS = new HashMap<>();
    private static boolean activeLogged = false;

    private IPShipPortalSync() {
    }

    public static void reset() {
        SYNCED.clear();
        LAST_DIM.clear();
        LAST_SNAPSHOT_MS.clear();
    }

    public static void tick(MinecraftServer server, long tickCount) {
        if (tickCount % RESCAN_INTERVAL_TICKS == 0L) {
            try {
                rescan(server);
            } catch (Throwable e) {
                LOGGER.warn("[IPShipPortal] rescan failed: {}", e.toString());
            }
        }
        if (!SYNCED.isEmpty()) {
            try {
                sendMovement(server);
            } catch (Throwable e) {
                LOGGER.warn("[IPShipPortal] movement sync failed: {}", e.toString());
            }
        }
    }

    private static void rescan(MinecraftServer server) {
        HashMap<UUID, Map<UUID, ServerSubLevel>> visibleByPlayer = new HashMap<>();
        HashMap<UUID, ServerPlayer> players = new HashMap<>();
        HashMap<UUID, ServerLevel> shipLevels = new HashMap<>();

        for (ServerLevel level : server.getAllLevels()) {
            ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container == null) {
                continue;
            }
            for (ServerSubLevel sub : List.copyOf(container.getAllSubLevels())) {
                if (!sub.isRemoved()) {
                    collectViewers(level, sub, visibleByPlayer, players, shipLevels);
                }
            }
        }

        HashSet<UUID> playerIds = new HashSet<>(visibleByPlayer.keySet());
        playerIds.addAll(SYNCED.keySet());

        for (UUID playerId : playerIds) {
            ServerPlayer player = players.get(playerId);
            if (player == null) {
                player = server.getPlayerList().getPlayer(playerId);
            }
            if (player == null) {
                SYNCED.remove(playerId);
                LAST_DIM.remove(playerId);
                LAST_SNAPSHOT_MS.remove(playerId);
                continue;
            }
            try {
                reconcilePlayer(server, player, visibleByPlayer.getOrDefault(playerId, Map.of()), shipLevels);
            } catch (Throwable e) {
                LOGGER.warn("[IPShipPortal] reconcile failed for {}: {}", playerId, e.toString());
            }
        }
    }

    private static void reconcilePlayer(
        MinecraftServer server, ServerPlayer player,
        Map<UUID, ServerSubLevel> visible, Map<UUID, ServerLevel> shipLevels
    ) {
        UUID playerId = player.getUUID();
        Map<UUID, Synced> playerSynced = SYNCED.computeIfAbsent(playerId, id -> new HashMap<>());
        ResourceKey<Level> currentDim = player.level().dimension();
        ResourceKey<Level> previousDim = LAST_DIM.put(playerId, currentDim);
        ServerLevel ownLevel = (ServerLevel) player.level();
        if (previousDim != null && !previousDim.equals(currentDim)) {
            // Sable now tracks the arrival dimension itself. For ships that still exist, its start-tracking
            // packet replaces the portal-side copy (see the Sable start tracking dedupe mixin). For ships that
            // were removed in the meantime, send a stop packet so the former portal-side copy does not linger.
            ServerSubLevelContainer ownContainer = SubLevelContainer.getContainer(ownLevel);
            ArrayList<UUID> stale = new ArrayList<>();
            for (Map.Entry<UUID, Synced> entry : playerSynced.entrySet()) {
                if (!entry.getValue().dim.equals(currentDim)) {
                    continue;
                }
                ServerSubLevel sub = ownContainer != null ? (ServerSubLevel) ownContainer.getSubLevel(entry.getKey()) : null;
                if (sub == null || sub.isRemoved()) {
                    sendStopTracking(player, entry.getValue());
                }
                stale.add(entry.getKey());
            }
            for (UUID shipId : stale) {
                playerSynced.remove(shipId);
            }
        }

        ArrayList<UUID> gone = new ArrayList<>();
        for (Iterator<Map.Entry<UUID, Synced>> it = playerSynced.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Synced> entry = it.next();
            UUID shipId = entry.getKey();
            ServerSubLevel sub = null;
            if (entry.getValue().dim.equals(ownLevel.dimension())) {
                ServerSubLevelContainer ownContainer = SubLevelContainer.getContainer(ownLevel);
                if (ownContainer != null) {
                    for (ServerSubLevel candidate : ownContainer.getAllSubLevels()) {
                        if (candidate.getUniqueId().equals(shipId)) {
                            sub = candidate;
                            break;
                        }
                    }
                }
                if (sub != null && !sub.isRemoved() && sub.getTrackingPlayers().contains(playerId)) {
                    it.remove();
                    continue;
                }
            }
            if (visible.containsKey(shipId)) {
                continue;
            }
            if (sub != null && !sub.isRemoved() && inSableRange(player, ownLevel, sub)) {
                continue;
            }
            gone.add(shipId);
        }
        for (UUID shipId : gone) {
            Synced synced = playerSynced.remove(shipId);
            if (synced != null) {
                sendStopTracking(player, synced);
            }
        }

        int count = playerSynced.size();
        for (Map.Entry<UUID, ServerSubLevel> entry : visible.entrySet()) {
            if (playerSynced.containsKey(entry.getKey())) {
                continue;
            }
            if (count >= MAX_SHIPS_PER_PLAYER) {
                break;
            }
            ServerLevel shipLevel = shipLevels.get(entry.getKey());
            if (shipLevel == null) {
                continue;
            }
            Synced synced = sendStartTracking(player, shipLevel, entry.getValue());
            if (synced != null) {
                playerSynced.put(entry.getKey(), synced);
                count++;
            }
        }
        if (playerSynced.isEmpty()) {
            SYNCED.remove(playerId);
        }
    }

    private static void collectViewers(
        ServerLevel level, ServerSubLevel sub,
        Map<UUID, Map<UUID, ServerSubLevel>> visibleByPlayer,
        Map<UUID, ServerPlayer> players,
        Map<UUID, ServerLevel> shipLevels
    ) {
        AABB hull = IPSableBridge.worldAabb(sub);
        int minChunkX = (int) Math.floor(hull.minX) >> 4;
        int maxChunkX = (int) Math.floor(hull.maxX) >> 4;
        int minChunkZ = (int) Math.floor(hull.minZ) >> 4;
        int maxChunkZ = (int) Math.floor(hull.maxZ) >> 4;
        int chunksX = maxChunkX - minChunkX + 1;
        int chunksZ = maxChunkZ - minChunkZ + 1;
        int strideX = Math.max(1, (chunksX + MAX_FOOTPRINT_SAMPLES - 1) / MAX_FOOTPRINT_SAMPLES);
        int strideZ = Math.max(1, (chunksZ + MAX_FOOTPRINT_SAMPLES - 1) / MAX_FOOTPRINT_SAMPLES);

        for (int cx = minChunkX; cx <= maxChunkX; cx += strideX) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz += strideZ) {
                for (ServerPlayer player : ImmPtlChunkTracking.getPlayersViewingChunk(level.dimension(), cx, cz).toList()) {
                    if (player.level() != level) {
                        players.put(player.getUUID(), player);
                        visibleByPlayer.computeIfAbsent(player.getUUID(), id -> new HashMap<>()).put(sub.getUniqueId(), sub);
                        shipLevels.put(sub.getUniqueId(), level);
                    }
                }
            }
        }

        // Destination-side viewers near the portal get the ship even if chunk-tracking has not
        // registered the portal view yet (for example after a command teleport). The client
        // then draws the mapped hull clipped to the portal window in the destination main view.
        try {
            MinecraftServer server = level.getServer();
            AABB expanded = hull.inflate(1.0);
            for (Portal portal : McHelper.getEntitiesNearby(
                level, hull.getCenter(), Portal.class, Math.max(32.0, hull.getSize() + 16.0)
            )) {
                if (portal == null || portal.isRemoved() || !portal.isPortalValid()
                    || portal instanceof qouteall.imm_ptl.core.portal.Mirror
                    || portal.level() != level || !portal.getBoundingBox().intersects(expanded)) {
                    continue;
                }
                ServerLevel destLevel = server.getLevel(portal.getDestDim());
                if (destLevel == null) {
                    continue;
                }
                Vec3 destPos = portal.getDestPos();
                double maxSq = 96.0 * 96.0;
                for (ServerPlayer player : destLevel.players()) {
                    if (player == null || player.isRemoved() || player.distanceToSqr(destPos) > maxSq) {
                        continue;
                    }
                    players.put(player.getUUID(), player);
                    visibleByPlayer.computeIfAbsent(player.getUUID(), id -> new HashMap<>()).put(sub.getUniqueId(), sub);
                    shipLevels.put(sub.getUniqueId(), level);
                }
            }
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] destination viewer scan failed: {}", e.toString());
        }
    }

    private static boolean inSableRange(ServerPlayer player, ServerLevel shipLevel, ServerSubLevel sub) {
        if (player.level() != shipLevel) {
            return false;
        }
        double range = dev.ryanhcode.sable.SableConfig.SUB_LEVEL_TRACKING_RANGE.getAsDouble();
        return sub.logicalPose().position().distanceSquared(player.getX(), player.getY(), player.getZ()) < range * range;
    }

    public static void onShipArrived(ServerLevel level, ServerSubLevel sub) {
        HashMap<UUID, Map<UUID, ServerSubLevel>> visibleByPlayer = new HashMap<>();
        HashMap<UUID, ServerPlayer> players = new HashMap<>();
        HashMap<UUID, ServerLevel> shipLevels = new HashMap<>();
        collectViewers(level, sub, visibleByPlayer, players, shipLevels);
        for (ServerPlayer player : players.values()) {
            Map<UUID, Synced> playerSynced = SYNCED.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
            if (playerSynced.containsKey(sub.getUniqueId()) || playerSynced.size() >= MAX_SHIPS_PER_PLAYER) {
                continue;
            }
            Synced synced = sendStartTracking(player, level, sub);
            if (synced != null) {
                playerSynced.put(sub.getUniqueId(), synced);
            }
        }
    }

    public static void onShipLeftDimension(MinecraftServer server, UUID shipId, ResourceKey<Level> dimension) {
        for (Map.Entry<UUID, Map<UUID, Synced>> entry : SYNCED.entrySet()) {
            Synced synced = entry.getValue().get(shipId);
            if (synced == null || !synced.dim.equals(dimension)) {
                continue;
            }
            entry.getValue().remove(shipId);
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                sendStopTracking(player, synced);
            }
        }
        SYNCED.values().removeIf(Map::isEmpty);
    }

    private static long plotLong(ServerSubLevelContainer container, ServerSubLevel sub) {
        Vector2i origin = container.getOrigin();
        ChunkPos plotPos = sub.getPlot().plotPos;
        return ChunkPos.pack(plotPos.x() - origin.x, plotPos.z() - origin.y);
    }

    private static Synced sendStartTracking(ServerPlayer player, ServerLevel shipLevel, ServerSubLevel sub) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(shipLevel);
        if (container == null) {
            return null;
        }
        SubLevelTrackingSystem tracking = container.trackingSystem();
        if (tracking == null) {
            return null;
        }
        try {
            long plotLong = plotLong(container, sub);
            ServerLevelPlot plot = sub.getPlot();
            Collection<PlotChunkHolder> chunks = plot.getLoadedChunks();
            ArrayList<Packet<?>> packets = new ArrayList<>(3 + chunks.size());
            packets.add(new ClientboundCustomPayloadPacket(new ClientboundStartTrackingSubLevelPacket(
                plotLong, sub.getUniqueId(),
                new Pose3d(sub.lastPose()), new Pose3d(sub.logicalPose()),
                plot.getBoundingBox(), sub.getName(), tracking.getInterpolationTick()
            )));
            for (PlotChunkHolder holder : chunks) {
                SubLevelPlayerChunkSender.sendChunk(packets::add, plot.getLightEngine(), holder.getChunk());
            }
            packets.add(new ClientboundCustomPayloadPacket(new ClientboundFinalizeSubLevelPacket(plotLong)));

            for (Packet<?> packet : packets) {
                sendRedirected(player, shipLevel.dimension(), packet);
            }

            Synced synced = new Synced(shipLevel.dimension(), plotLong);
            for (PlotChunkHolder holder : chunks) {
                synced.sentChunks.add(holder.getPos().pack());
            }
            if (!activeLogged) {
                activeLogged = true;
                LOGGER.info("[IPShipPortal] syncing ships through portals is active");
            }
            LOGGER.info("[IPShipPortal] ship {} in {} sent to {} (viewing from {})",
                sub.getUniqueId(), shipLevel.dimension().identifier(),
                player.getUUID(), player.level().dimension().identifier());
            return synced;
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] full sync failed for ship {}: {}", sub.getUniqueId(), e.toString());
            return null;
        }
    }

    private static void sendStopTracking(ServerPlayer player, Synced synced) {
        try {
            sendRedirected(player, synced.dim, new ClientboundCustomPayloadPacket(
                new ClientboundStopTrackingSubLevelPacket(synced.plotCoordinate)
            ));
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] stop tracking failed: {}", e.toString());
        }
    }

    private static void sendMovement(MinecraftServer server) {
        long nowMs = System.currentTimeMillis();
        HashMap<ResourceKey<Level>, Map<UUID, ServerSubLevel>> indexCache = new HashMap<>();

        for (Map.Entry<UUID, Map<UUID, Synced>> playerEntry : new ArrayList<>(SYNCED.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerEntry.getKey());
            if (player == null) {
                SYNCED.remove(playerEntry.getKey());
                continue;
            }
            Long lastMs = LAST_SNAPSHOT_MS.put(playerEntry.getKey(), nowMs);
            int msSinceLast = lastMs == null ? 50 : (int) Math.max(1L, Math.min(2000L, nowMs - lastMs));
            HashMap<ResourceKey<Level>, List<ClientboundSableSnapshotDualPacket.Entry>> entriesByDim = new HashMap<>();
            HashMap<ResourceKey<Level>, Integer> tickByDim = new HashMap<>();

            for (Map.Entry<UUID, Synced> shipEntry : playerEntry.getValue().entrySet()) {
                Synced synced = shipEntry.getValue();
                ServerLevel shipLevel = server.getLevel(synced.dim);
                if (shipLevel == null) {
                    continue;
                }
                ServerSubLevel sub = indexFor(shipLevel, indexCache).get(shipEntry.getKey());
                if (sub == null || sub.isRemoved()) {
                    continue;
                }
                try {
                    ServerSubLevelContainer container = SubLevelContainer.getContainer(shipLevel);
                    if (container == null || container.trackingSystem() == null) {
                        continue;
                    }
                    tickByDim.putIfAbsent(synced.dim, container.trackingSystem().getInterpolationTick());
                    entriesByDim.computeIfAbsent(synced.dim, dim -> new ArrayList<>()).add(
                        new ClientboundSableSnapshotDualPacket.Entry(
                            plotLong(container, sub),
                            new Pose3d(sub.logicalPose()),
                            new Vector3f((float) sub.latestLinearVelocity.x, (float) sub.latestLinearVelocity.y, (float) sub.latestLinearVelocity.z),
                            new Vector3f((float) sub.latestAngularVelocity.x, (float) sub.latestAngularVelocity.y, (float) sub.latestAngularVelocity.z)
                        )
                    );
                } catch (Throwable ignored) {
                }
            }

            for (Map.Entry<ResourceKey<Level>, List<ClientboundSableSnapshotDualPacket.Entry>> dimEntry : entriesByDim.entrySet()) {
                ResourceKey<Level> dim = dimEntry.getKey();
                try {
                    int tick = tickByDim.getOrDefault(dim, 0);
                    sendRedirected(player, dim, new ClientboundCustomPayloadPacket(
                        new ClientboundSableSnapshotInfoDualPacket(msSinceLast, tick, false)
                    ));
                    sendRedirected(player, dim, new ClientboundCustomPayloadPacket(
                        new ClientboundSableSnapshotDualPacket(tick, dimEntry.getValue())
                    ));
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static Map<UUID, ServerSubLevel> indexFor(ServerLevel level, Map<ResourceKey<Level>, Map<UUID, ServerSubLevel>> cache) {
        return cache.computeIfAbsent(level.dimension(), dim -> {
            HashMap<UUID, ServerSubLevel> index = new HashMap<>();
            ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container != null) {
                for (ServerSubLevel sub : container.getAllSubLevels()) {
                    index.put(sub.getUniqueId(), sub);
                }
            }
            return index;
        });
    }

    @SuppressWarnings("unchecked")
    private static void sendRedirected(ServerPlayer player, ResourceKey<Level> dimension, Packet<?> packet) {
        player.connection.send(
            PacketRedirection.createRedirectedMessage(
                player.level().getServer(), dimension, (Packet<ClientGamePacketListener>) (Packet) packet
            )
        );
    }

    private static final class Synced {
        final ResourceKey<Level> dim;
        final long plotCoordinate;
        final Set<Long> sentChunks = new HashSet<>();

        Synced(ResourceKey<Level> dim, long plotCoordinate) {
            this.dim = dim;
            this.plotCoordinate = plotCoordinate;
        }
    }
}
