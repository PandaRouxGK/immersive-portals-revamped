package qouteall.imm_ptl.core.network;

import net.minecraft.client.Minecraft;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.thread.BlockableEventLoop;
import net.minecraft.world.level.Level;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.mixin.client.sync.MixinMinecraft_RedirectedPacket;
import qouteall.q_misc_util.dimension.DimensionIntId;
import qouteall.q_misc_util.my_util.LimitedLogger;

public class PacketRedirectionClient {
    
    private static final LimitedLogger limitedLogger = new LimitedLogger(100);
    
    /**
     * This ensures that when it calls client.execute(...)
     * the task will be executed with redirected dimension.
     * {@link MixinMinecraft_RedirectedPacket}
     * This is also used in networking threads.
     */
    public static final ThreadLocal<ResourceKey<Level>> clientTaskRedirection =
        ThreadLocal.withInitial(() -> null);
    
    public static boolean getIsProcessingRedirectedMessage() {
        return clientTaskRedirection.get() != null;
    }
    
    /**
     * This is intended to be called in networking thread.
     * The dimension id is passed as integer,
     * because the dimension id map is only stable in client thread
     * (reading dimension id map in networking thread is not guaranteed to work).
     * <p>
     * Since 26.x vanilla packets are queued in {@link Minecraft#packetProcessor()}, which runs before the client task
     * queue. The redirected packet is queued there too (as its wrapping payload packet), so that it is handled in order
     * with the non-redirected packets (ordering fix from the 26.3 port, CaseBacon/Kurokekkon).
     * Errors are logged instead of disconnecting, as before.
     */
    public static void handleRedirectedPacket(
        int dimensionIntId,
        Packet<ClientGamePacketListener> packet,
        ClientGamePacketListener handler,
        ClientboundCustomPayloadPacket wrapper
    ) {
        // IPR M1: Sable ship packets for a portal-side world are applied directly to that client world.
        Packet<?> rawPacket = packet;
        if (rawPacket instanceof ClientboundCustomPayloadPacket custom
            && qouteall.imm_ptl.core.compat.sable_integration.IPSablePortalSync.handleClientRedirected(dimensionIntId, custom)
        ) {
            return;
        }
        // Sable plot chunks are vanilla chunk packets: route them to the Sable plot container of the
        // portal-side world instead of the portal-side chunk map.
        if (rawPacket instanceof net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket
            && qouteall.imm_ptl.core.compat.sable_integration.IPSablePortalSync.handleClientPlotChunk(dimensionIntId, rawPacket)
        ) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.packetProcessor().isSameThread()) {
            ResourceKey<Level> dimension = DimensionIntId.getClientMap()
                .fromIntegerId(dimensionIntId);
            
            ResourceKey<Level> oldTaskRedirection = clientTaskRedirection.get();
            clientTaskRedirection.set(dimension);
            
            try {
                ClientWorldLoader.withSwitchedWorldFailSoft(
                    dimension,
                    () -> {
                        packet.handle(handler);
                    }
                );
            }
            catch (Exception e) {
                limitedLogger.lErr(
                    com.mojang.logging.LogUtils.getLogger(),
                    "Failed to handle redirected packet {} in {}", packet, dimension, e
                );
            }
            finally {
                clientTaskRedirection.set(oldTaskRedirection);
            }
        }
        else {
            try {
                minecraft.packetProcessor().scheduleIfPossible(handler, wrapper);
            }
            catch (java.util.concurrent.RejectedExecutionException e) {
                // the client is shutting down
            }
        }
    }
    
    /**
     * For vanilla packets, in {@link PacketUtils#ensureRunningOnSameThread(Packet, PacketListener, BlockableEventLoop)}
     * it will resubmit the task,
     * and the task will be redirected in {@link MixinMinecraft_RedirectedPacket},
     * except for the bundle packet {@link net.minecraft.client.multiplayer.ClientPacketListener#handleBundlePacket(ClientboundBundlePacket)}.
     * <p>
     * For mod packets ({@link ClientboundCustomPayloadPacket}),
     * the mod will also handle the packet using {@link Minecraft#execute(Runnable)} (If not, that mod has the bug)
     */
    @Deprecated
    public static void old_handleRedirectedPacket(
        ResourceKey<Level> dimension,
        Packet<ClientGamePacketListener> packet,
        ClientGamePacketListener handler
    ) {
        ResourceKey<Level> oldTaskRedirection = clientTaskRedirection.get();
        clientTaskRedirection.set(dimension);
        
        try {
            if (Minecraft.getInstance().isSameThread()) {
                // typically for the invocation inside bundle packet handling
                ClientWorldLoader.withSwitchedWorldFailSoft(
                    dimension,
                    () -> {
                        packet.handle(handler);
                    }
                );
            }
            else {
                // normal packet handling
                packet.handle(handler);
            }
        }
        finally {
            clientTaskRedirection.set(oldTaskRedirection);
        }
    }
}
