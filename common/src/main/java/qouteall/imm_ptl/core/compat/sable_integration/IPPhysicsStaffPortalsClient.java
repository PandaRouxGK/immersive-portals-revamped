/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 *
 * Fabric 26.4.1 port: physics staff pick/drag rendering is stubbed for now (Simulated's physics
 * staff render classes and IPStraddlePick are not ported yet). pickAlong returns the vanilla hit
 * with no picked ship, which keeps handle code compiling and off across portals.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.compat.sable_straddle.IPPortalSimilarity;
import qouteall.imm_ptl.core.portal.Portal;

public final class IPPhysicsStaffPortalsClient {
    private IPPhysicsStaffPortalsClient() {
    }

    public record Picked(ClientSubLevel ship, BlockHitResult hit, IPPortalSimilarity frame, CompoundTag chain) {
    }

    public record PickResult(HitResult hit, @Nullable Picked picked) {
    }

    /** Stub: no cross-portal pick on 26.4.1 yet; returns the vanilla hit. */
    public static PickResult pickAlong(final LocalPlayer player, final Vec3 eye, final Vec3 end, final HitResult own, final float partialTick) {
        return new PickResult(own, null);
    }

    public static void onPlayerTeleported(final Portal portal) {
    }
}
