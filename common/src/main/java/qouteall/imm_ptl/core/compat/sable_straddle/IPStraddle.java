/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Minimal placeholder: straddling is not ported to 26.4.1 yet; ships cross whole.
 */
package qouteall.imm_ptl.core.compat.sable_straddle;

import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.MinecraftServer;
import qouteall.imm_ptl.core.portal.Portal;

public final class IPStraddle {
    private IPStraddle() {
    }

    public static boolean straddlesScaledPortal(Portal portal) {
        return false;
    }

    public static boolean straddles(SubLevel ship) {
        return false;
    }

    public static boolean isAvailable() {
        return false;
    }

    public static void clearState() {
    }

    public static void onServerStarted() {
    }

    public static void tick(MinecraftServer server, long tick) {
    }
}
