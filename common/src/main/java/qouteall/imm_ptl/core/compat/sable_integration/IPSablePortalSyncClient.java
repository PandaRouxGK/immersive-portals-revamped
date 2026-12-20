/*
 * Immersive Portals Revamped - reconstructed and modified file.
 * Original: Immersive Aeronautics 1.1.4 by ItsSoBread (Apache License 2.0), a derivative of
 * Immersive Portals for NeoForge (iPortalTeam; Apache License 2.0). Rebuilt as source from the
 * binary release and modified for Immersive Portals Revamped, 2026. This project's changes are
 * licensed under the PolyForm Shield License 1.0.0; the original code stays under the Apache
 * License 2.0. See NOTICE.
 *
 * M1 port: applies redirected Sable packets to the portal-side client level and ticks its container.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.network.tcp.SableTCPPacket;
import foundry.veil.api.network.handler.ClientPacketContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import io.netty.channel.ChannelFutureListener;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.q_misc_util.dimension.DimensionIntId;

final class IPSablePortalSyncClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean appliedLogged = false;
    private static boolean tickErrorLogged = false;
    private static boolean inPortalTick = false;

    private IPSablePortalSyncClient() {
    }

    static boolean handle(int dimId, Packet<?> packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || !minecraft.isSameThread()) {
            return false;
        }
        if (!(packet instanceof ClientboundCustomPayloadPacket customPayload)) {
            return false;
        }
        CustomPacketPayload payload = customPayload.payload();
        if (!(payload instanceof SableTCPPacket sablePacket)) {
            return false;
        }
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return false;
        }
        ResourceKey<Level> dimension = DimensionIntId.getClientMap().fromIntegerIdNullable(dimId);
        if (dimension == null) {
            return false;
        }
        ClientLevel world = ClientWorldLoader.getOptionalWorld(dimension);
        if (world == null) {
            return false;
        }
        sablePacket.handle(new PortalSideContext(world, minecraft, player));
        if (!appliedLogged) {
            appliedLogged = true;
            LOGGER.info("[IPShipPortal] client applies Sable ship data to portal-side world {}", dimension.identifier());
        }
        return true;
    }

    /**
     * Sable's plot chunk interception relies on ClientChunkCache.replaceWithPacketData, but ImmPtl's
     * portal-side chunk map overrides that method, so redirected Sable plot chunks must be applied to
     * the plot container here, the same way Sable's ClientChunkCache mixin does for the main level.
     */
    static net.minecraft.world.level.chunk.LevelChunk getPlotChunk(
        net.minecraft.world.level.Level level, int x, int z
    ) {
        if (!(level instanceof ClientLevel clientLevel)) {
            return null;
        }
        ClientSubLevelContainer container = SubLevelContainer.getContainer(clientLevel);
        if (container == null || !container.inBounds(x, z)) {
            return null;
        }
        return container.getChunk(new ChunkPos(x, z));
    }

    static boolean handlePlotChunk(int dimId, Packet<?> packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || !minecraft.isSameThread()) {
            return false;
        }
        if (!(packet instanceof ClientboundLevelChunkWithLightPacket chunkPacket)) {
            return false;
        }
        ResourceKey<Level> dimension = DimensionIntId.getClientMap().fromIntegerIdNullable(dimId);
        if (dimension == null) {
            return false;
        }
        ClientLevel world = ClientWorldLoader.getOptionalWorld(dimension);
        if (world == null) {
            return false;
        }
        ClientSubLevelContainer container = SubLevelContainer.getContainer(world);
        if (container == null) {
            return false;
        }
        int x = chunkPacket.x();
        int z = chunkPacket.z();
        if (!container.inBounds(x, z) || container.getPlot(x, z) == null) {
            return false;
        }
        ChunkPos pos = new ChunkPos(x, z);
        LevelChunk chunk = container.getChunk(pos);
        if (chunk == null) {
            chunk = new LevelChunk(world, pos);
            chunk.replaceWithPacketData(x, z, chunkPacket.chunkData());
            container.newPopulatedChunk(pos, chunk);
        } else {
            chunk.replaceWithPacketData(x, z, chunkPacket.chunkData());
        }
        world.onChunkLoaded(pos);
        world.getLightEngine().setLightEnabled(pos, true);
        return true;
    }

    static void tickPortalSideWorlds() {
        if (inPortalTick) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || !minecraft.isSameThread() || minecraft.isPaused()) {
            return;
        }
        LocalPlayer player = minecraft.player;
        if (player == null || !ClientWorldLoader.getIsInitialized()) {
            return;
        }
        Level currentLevel = player.level();
        inPortalTick = true;
        try {
            for (ClientLevel world : ClientWorldLoader.getClientWorlds()) {
                if (world == null || world == currentLevel) {
                    continue;
                }
                try {
                    ClientSubLevelContainer container = SubLevelContainer.getContainer(world);
                    if (container != null && !container.getAllSubLevels().isEmpty()) {
                        container.tick();
                    }
                } catch (Throwable e) {
                    if (!tickErrorLogged) {
                        tickErrorLogged = true;
                        LOGGER.warn("[IPShipPortal] portal-side container tick failed: {}", e.toString());
                    }
                }
            }
        } finally {
            inPortalTick = false;
        }
    }

    private static final class PortalSideContext implements ClientPacketContext {
        private final Level level;
        private final Minecraft client;
        private final LocalPlayer player;

        PortalSideContext(Level level, Minecraft client, LocalPlayer player) {
            this.level = level;
            this.client = client;
            this.player = player;
        }

        @Override
        public Level level() {
            return level;
        }

        @Override
        public Minecraft client() {
            return client;
        }

        @Override
        public LocalPlayer player() {
            return player;
        }

        @Override
        public Packet<?> createPacket(CustomPacketPayload payload) {
            return new ClientboundCustomPayloadPacket(payload);
        }

        @Override
        public void sendPacket(Packet<?> packet, @Nullable ChannelFutureListener callback) {
        }

        @Override
        public void disconnect(Component disconnectReason) {
        }
    }
}
