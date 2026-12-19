package qouteall.q_misc_util;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class MiscUtilModEntryClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(
            ImplRemoteProcedureCall.S2CRPCPayload.TYPE,
            (packet, c) -> packet.handle()
        );
        ClientPlayNetworking.registerGlobalReceiver(
            MiscNetworking.DimIdSyncPacket.TYPE,
            (packet, c) -> packet.handle()
        );

        ImplRemoteProcedureCall.initClient();
        MiscNetworking.initClient();
    }
}
