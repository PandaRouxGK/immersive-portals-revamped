/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Minimal placeholder: the client straddle session copy is not ported to 26.4.1 yet.
 * Straddling is inactive without the ipa_rapier native backend, so these stay empty and
 * IPStraddleCut and IPStraddleHandoffLatch see no client sessions.
 */
package qouteall.imm_ptl.core.compat.sable_straddle.client;

import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.compat.sable_straddle.IPPortalSimilarity;
import qouteall.imm_ptl.core.compat.sable_straddle.IPStraddleCut;

import java.util.List;
import java.util.UUID;

public final class IPStraddleClientSessions {
    private IPStraddleClientSessions() {
    }

    /** Minimal copy of the server session as sent by IPStraddleSync; filled when the client sync is ported. */
    public record Session(UUID ship, ResourceKey<Level> shipDim, UUID portal, ResourceKey<Level> destDim, Vec3 origin,
                          Vec3 normal, Vec3 axisW, Vec3 axisH, double halfW, double halfH, IPPortalSimilarity map) {
    }

    public static boolean isEmpty() {
        return true;
    }

    public static List<double[]> keepPlanesOf(final SubLevel ship) {
        return List.of();
    }

    public static List<IPStraddleCut.Projection> projectionsInto(final Level level) {
        return List.of();
    }

    public static boolean mayBeHandingOff(final SubLevel ship) {
        return false;
    }

    public static List<Session> renderSessionsOf(final SubLevel ship) {
        return List.of();
    }
}
