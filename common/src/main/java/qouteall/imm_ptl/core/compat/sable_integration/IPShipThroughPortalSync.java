/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Minimal placeholder: through-portal entity sync is not ported to 26.4.1 yet.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

import java.util.UUID;

public final class IPShipThroughPortalSync {
    private IPShipThroughPortalSync() {
    }

    public static void reset() {
    }

    public static void tick(MinecraftServer server, long tick) {
    }

    public static void onShipLeftDimension(MinecraftServer server, UUID shipId, ResourceKey<Level> dimension) {
    }
}
