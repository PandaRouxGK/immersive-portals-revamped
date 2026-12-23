package qouteall.q_misc_util;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import qouteall.q_misc_util.dimension.DimensionIntId;

public class MiscUtilModEntry implements ModInitializer {
    @Override
    public void onInitialize() {
        PayloadTypeRegistry.serverboundPlay().register(
            ImplRemoteProcedureCall.C2SRPCPayload.TYPE, ImplRemoteProcedureCall.C2SRPCPayload.CODEC
        );
        PayloadTypeRegistry.clientboundPlay().register(
            ImplRemoteProcedureCall.S2CRPCPayload.TYPE, ImplRemoteProcedureCall.S2CRPCPayload.CODEC
        );
        ServerPlayNetworking.registerGlobalReceiver(
            ImplRemoteProcedureCall.C2SRPCPayload.TYPE,
            (packet, c) -> packet.handle(c.player())
        );

        PayloadTypeRegistry.clientboundPlay().register(
            MiscNetworking.DimIdSyncPacket.TYPE, MiscNetworking.DimIdSyncPacket.CODEC
        );

        ImplRemoteProcedureCall.init();
        MiscNetworking.init();
        DimensionIntId.init();
    }
}
