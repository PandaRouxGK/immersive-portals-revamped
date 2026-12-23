/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Minimal Fabric shim for Create's CatnipServices. The Create 26.4.1 port does not ship the Catnip
 * networking class; this placeholder compiles the Create integration until its packets are wired to
 * Fabric networking. Sends are no-ops.
 */
package net.createmod.catnip.platform;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

public final class CatnipServices {
    public static final Network NETWORK = new Network();

    private CatnipServices() {
    }

    public static final class Network {
        private Network() {
        }

        public void sendToServer(final CustomPacketPayload payload) {
            // placeholder until the Create integration packets use Fabric networking
        }

        public void sendToClient(final ServerPlayer player, final CustomPacketPayload payload) {
            // placeholder until the Create integration packets use Fabric networking
        }

        public void sendToClientsTrackingEntity(final net.minecraft.world.entity.Entity entity, final CustomPacketPayload payload) {
            // placeholder until the Create integration packets use Fabric networking
        }
    }
}
