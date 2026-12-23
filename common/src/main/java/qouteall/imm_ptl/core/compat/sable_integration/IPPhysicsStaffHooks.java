/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Minimal placeholder: the Create physics staff is not ported to 26.4.1 yet.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import net.minecraft.server.level.ServerLevel;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.UUID;

public final class IPPhysicsStaffHooks {
    private IPPhysicsStaffHooks() {
    }

    public static void clearState() {
    }

    public static void onShipMoved(ServerLevel src, ServerLevel dst, UUID ship, Portal portal, IPSableBridge.Moved moved) {
    }
}
