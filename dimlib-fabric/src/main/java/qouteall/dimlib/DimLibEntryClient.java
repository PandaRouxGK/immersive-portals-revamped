package qouteall.dimlib;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class DimLibEntryClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(
            DimLibNetworking.DimSyncPacket.TYPE,
            (p, c) -> p.handle(c.client().getConnection())
        );
    }
}
