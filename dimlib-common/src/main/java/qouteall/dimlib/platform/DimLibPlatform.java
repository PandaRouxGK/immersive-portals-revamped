package qouteall.dimlib.platform;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientCommonPacketListener;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.nio.file.Path;
import java.util.ServiceLoader;

public interface DimLibPlatform {
    DimLibPlatform INSTANCE = load();

    static DimLibPlatform get() {
        return INSTANCE;
    }

    private static DimLibPlatform load() {
        return ServiceLoader.load(DimLibPlatform.class)
            .findFirst()
            .orElseGet(FallbackDimLibPlatform::new);
    }

    Path getConfigDir();

    default Packet<ClientCommonPacketListener> createClientboundPacket(CustomPacketPayload payload) {
        return new ClientboundCustomPayloadPacket(payload);
    }

    default void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        player.connection.send(createClientboundPacket(payload));
    }

    default void onDynamicDimensionLoad(ServerLevel level) {
    }

    default void onDynamicDimensionUnload(ServerLevel level) {
    }

    final class FallbackDimLibPlatform implements DimLibPlatform {
        @Override
        public Path getConfigDir() {
            return Path.of("config");
        }
    }
}
