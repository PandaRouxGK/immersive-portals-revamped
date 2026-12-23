/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Minimal placeholder: through-portal entity sync is not ported to 26.4.1 yet.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

import java.util.UUID;

public final class IPShipThroughPortalSync {
    private IPShipThroughPortalSync() {
    }

    /** @return true when the player keeps seeing {@code sub} through a portal; stub: stock Sable removal. */
    public static boolean adoptFromSable(ServerPlayer player, ServerLevel level, ServerSubLevel sub) {
        return false;
    }

    /** @return true when Sable must not send {@code sub} again (already in the portal view); stub: stock Sable send. */
    public static boolean handOverToSable(ServerPlayer player, ServerLevel level, ServerSubLevel sub) {
        return false;
    }

    public static void reset() {
    }

    public static void tick(MinecraftServer server, long tick) {
    }

    public static void onShipLeftDimension(MinecraftServer server, UUID shipId, ResourceKey<Level> dimension) {
    }

    /** Stub until the full entity sync port: no redirected resend on hand-off. */
    public static void resendLastPose(ServerLevel level, ServerSubLevel sub) {
    }

    /** Stub until the full entity sync port: stock Sable tracking after a hand-off. */
    public static void onShipArrived(ServerLevel level, ServerSubLevel sub) {
    }
}
