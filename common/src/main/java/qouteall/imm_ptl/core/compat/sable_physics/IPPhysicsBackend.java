/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * 26.4.1 port: the ipa_rapier native backend is not ported yet. Straddling stays off and ships cross
 * whole through portals with stock Sable physics (IPShipPortalTraversalImpl one-step scan).
 */
package qouteall.imm_ptl.core.compat.sable_physics;

public final class IPPhysicsBackend {
    private IPPhysicsBackend() {
    }

    /**
     * @return false on 26.4.1: the custom Rapier library (image colliders, clip regions, portal rims)
     * is not built for this port. IPStraddle.isAvailable() is false and the whole-ship crossing runs.
     */
    public static boolean isOwnBackendActive() {
        return false;
    }

    /** @return why ships cannot straddle portals, or null when the backend runs. */
    public static String getFallbackReason() {
        return "the ipa_rapier physics backend is not ported to 26.4.1; ships cross whole through portals with stock Sable physics";
    }
}
