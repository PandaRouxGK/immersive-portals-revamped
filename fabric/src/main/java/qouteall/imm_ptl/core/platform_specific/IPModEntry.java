package qouteall.imm_ptl.core.platform_specific;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import qouteall.imm_ptl.core.IPModMain;
import qouteall.imm_ptl.core.compat.GravityChangerInterface;
import qouteall.imm_ptl.core.network.ImmPtlNetworkConfig;
import qouteall.imm_ptl.core.network.ImmPtlNetworking;
import qouteall.imm_ptl.core.network.PacketRedirection;
import qouteall.q_misc_util.Helper;

public class IPModEntry implements ModInitializer {


    @Override
    public void onInitialize() {
        registerFabricNetworking();

        // Catnip networking shim used by the Create integration: route Create's payloads over Fabric networking
        net.createmod.catnip.platform.CatnipServices.setNetwork(new net.createmod.catnip.platform.CatnipServices.Sender() {
            @Override
            public void sendToServer(final net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(payload);
            }

            @Override
            public void sendToClient(final net.minecraft.server.level.ServerPlayer player,
                                     final net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
                net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, payload);
            }

            @Override
            public void sendToClientsTrackingEntity(final net.minecraft.world.entity.Entity entity,
                                                    final net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
                if (entity.level().getServer() == null) {
                    return;
                }
                for (final net.minecraft.server.level.ServerPlayer player : entity.level().getServer().getPlayerList().getPlayers()) {
                    net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, payload);
                }
            }
        });

        // Immersive Portals Revamped: keep the per-level portal index in step with loaded portals (IPPortalIndex)
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) ->
            qouteall.imm_ptl.core.collision.IPPortalIndex.onEntityJoinLevel(level, entity));
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) ->
            qouteall.imm_ptl.core.collision.IPPortalIndex.onEntityLeaveLevel(level, entity));
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (qouteall.imm_ptl.core.platform_specific.EarlyPlatformCheck.isModLoaded("sable")) {
                if (entity instanceof qouteall.imm_ptl.core.portal.Portal) {
                    qouteall.imm_ptl.core.compat.ship_portals.IPShipPortalAnchors.onEntityJoinLevel(level, entity);
                }
                qouteall.imm_ptl.core.compat.sable_straddle.IPStraddleSeats.onEntityLoad(level, entity);
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (qouteall.imm_ptl.core.platform_specific.EarlyPlatformCheck.isModLoaded("sable")
                && entity instanceof qouteall.imm_ptl.core.portal.Portal) {
                qouteall.imm_ptl.core.compat.ship_portals.IPShipPortalAnchors.onEntityLeaveLevel(level, entity);
            }
        });
        ServerLevelEvents.UNLOAD.register((server, level) ->
            qouteall.imm_ptl.core.collision.IPPortalIndex.onLevelUnload(level));

        IPModMain.registerTicketTypes(
            (id, ticketType) -> Registry.register(BuiltInRegistries.TICKET_TYPE, id, ticketType)
        );
        IPModMain.registerBlocks((id, obj) -> Registry.register(BuiltInRegistries.BLOCK, id, obj));
        IPModMain.registerEntityTypes(
            (id, entityType) -> Registry.register(BuiltInRegistries.ENTITY_TYPE, id, entityType)
        );

        IPModMain.init();
        FabricIPPlatform.registerShipTraversalEvents();
        RequiemCompat.init();

        if (FabricLoader.getInstance().isModLoaded("dimthread")) {
            O_O.isDimensionalThreadingPresent = true;
            Helper.log("Dimensional Threading is present");
        }
        else {
            Helper.log("Dimensional Threading is not present");
        }

        if (FabricLoader.getInstance().isModLoaded("gravity_changer_q")) {
            GravityChangerInterface.invoker = new GravityChangerInterface.OnGravityChangerPresent();
            Helper.log("Gravity API is present");
        }
        else {
            Helper.log("Gravity API is not present");
        }
    }

    private static void registerFabricNetworking() {
        PayloadTypeRegistry.serverboundPlay().register(
            ImmPtlNetworking.TeleportPacket.TYPE, ImmPtlNetworking.TeleportPacket.CODEC
        );
        PayloadTypeRegistry.clientboundPlay().register(
            ImmPtlNetworking.PlayerPositionDimensionPacket.TYPE, ImmPtlNetworking.PlayerPositionDimensionPacket.CODEC
        );
        PayloadTypeRegistry.clientboundPlay().register(
            ImmPtlNetworking.GlobalPortalSyncPacket.TYPE, ImmPtlNetworking.GlobalPortalSyncPacket.CODEC
        );
        PayloadTypeRegistry.clientboundPlay().register(
            ImmPtlNetworking.PortalSyncPacket.TYPE, ImmPtlNetworking.PortalSyncPacket.CODEC
        );
        PayloadTypeRegistry.clientboundPlay().register(
            PacketRedirection.Payload.TYPE, PacketRedirection.Payload.CODEC
        );

        ServerPlayNetworking.registerGlobalReceiver(
            ImmPtlNetworking.TeleportPacket.TYPE,
            (packet, c) -> packet.handle(c.player())
        );

        PayloadTypeRegistry.clientboundConfiguration().register(
            ImmPtlNetworkConfig.S2CConfigStartPacket.TYPE, ImmPtlNetworkConfig.S2CConfigStartPacket.CODEC
        );
        PayloadTypeRegistry.serverboundConfiguration().register(
            ImmPtlNetworkConfig.C2SConfigCompletePacket.TYPE, ImmPtlNetworkConfig.C2SConfigCompletePacket.CODEC
        );

        ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) ->
            ImmPtlNetworkConfig.handleServerConfigureCheck(
                handler,
                server,
                ServerConfigurationNetworking.canSend(handler, ImmPtlNetworkConfig.S2CConfigStartPacket.TYPE),
                () -> handler.addTask(new ImmPtlNetworkConfig.ImmPtlConfigurationTask())
            )
        );

        ServerConfigurationNetworking.registerGlobalReceiver(
            ImmPtlNetworkConfig.C2SConfigCompletePacket.TYPE,
            (packet, c) -> packet.handle(c.packetListener())
        );
    }
}
