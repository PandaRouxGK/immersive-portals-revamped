/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Minimal placeholder: ship-mounted portals are not ported to 26.4.1 yet.
 */
package qouteall.imm_ptl.core.compat.ship_portals;

import net.minecraft.server.MinecraftServer;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.UUID;

public final class IPShipPortalAnchors {
    private IPShipPortalAnchors() {
    }

    public static void clearState() {
    }

    public static void tick(MinecraftServer server) {
    }

    public static boolean isShipMounted(Portal portal) {
        return false;
    }

    public static void shatterCarriedPortals(UUID shipId, String reason) {
    }
}
