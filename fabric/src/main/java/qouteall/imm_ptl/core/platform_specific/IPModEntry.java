package qouteall.imm_ptl.core.platform_specific;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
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

        IPModMain.registerTicketTypes(
            (id, ticketType) -> Registry.register(BuiltInRegistries.TICKET_TYPE, id, ticketType)
        );
        IPModMain.registerBlocks((id, obj) -> Registry.register(BuiltInRegistries.BLOCK, id, obj));
        IPModMain.registerEntityTypes(
            (id, entityType) -> Registry.register(BuiltInRegistries.ENTITY_TYPE, id, entityType)
        );

        IPModMain.init();
        RequiemCompat.init();

        // IPR M1: one-step Sable ship crossing through portals (Sable optional).
        boolean sablePresent = FabricLoader.getInstance().isModLoaded("sable");
        qouteall.imm_ptl.core.compat.sable_integration.IPSablePortalSync.setSablePresent(sablePresent);
        if (sablePresent) {
            qouteall.imm_ptl.core.compat.sable_integration.IPShipPortalTraversal.init(true);
            ServerTickEvents.END_SERVER_TICK.register(server ->
                qouteall.imm_ptl.core.compat.sable_integration.IPShipPortalTraversal.tick(server));
        }

        // IPR M2: Create contraption crossing and train portal-track provider (Create optional).
        if (FabricLoader.getInstance().isModLoaded("create")) {
            qouteall.imm_ptl.core.compat.create_integration.IPCreateCompat.init();
            ServerTickEvents.END_SERVER_TICK.register(
                qouteall.imm_ptl.core.compat.create_integration.IPCreateCompat::tick);
        }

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
