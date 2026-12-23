/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric shim for Create's CatnipServices. The Create 26.4.1 port has no Catnip networking class;
 * the platform module installs a Fabric networking sender through setNetwork, with no-op defaults
 * before it is set (data packs / dedicated init order).
 */
package net.createmod.catnip.platform;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

public final class CatnipServices {
    public static final Network NETWORK = new Network();

    private CatnipServices() {
    }

    /** Fabric implementation installed by IPModEntry. */
    public interface Sender {
        void sendToServer(CustomPacketPayload payload);

        void sendToClient(ServerPlayer player, CustomPacketPayload payload);

        void sendToClientsTrackingEntity(Entity entity, CustomPacketPayload payload);
    }

    private static volatile Sender sender;

    public static void setNetwork(final Sender implementation) {
        sender = implementation;
    }

    public static final class Network {
        private Network() {
        }

        public void sendToServer(final CustomPacketPayload payload) {
            final Sender s = sender;
            if (s != null) {
                s.sendToServer(payload);
            }
        }

        public void sendToClient(final ServerPlayer player, final CustomPacketPayload payload) {
            final Sender s = sender;
            if (s != null) {
                s.sendToClient(player, payload);
            }
        }

        public void sendToClientsTrackingEntity(final Entity entity, final CustomPacketPayload payload) {
            final Sender s = sender;
            if (s != null) {
                s.sendToClientsTrackingEntity(entity, payload);
            }
        }
    }
}
