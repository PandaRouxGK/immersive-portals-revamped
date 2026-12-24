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
     * Test/dev switch: run server straddle sessions without the native Rapier extension (no image colliders,
     * clip regions or portal rims). Sessions, sync, hand-off decisions and seats stay real; the ship does not
     * collide with the destination world. Off by default on 26.4.1.
     * <p>
     * Why off is the safest default for a live server: with the native backend missing, this switch removes the
     * far half's collision with the destination and the source clip behind the portal. That is useful to validate
     * seats and rendering, but a real ship needs collision. The default keeps stock Sable whole-ship crossings with
     * real physics. In that mode a ship assembled already spanning the portal plane is not detected (its hull
     * centre must be on the entry side before it moves in): place a ship wholly on one side before moving it
     * through, and enable this switch only for controlled tests.
     */
    public static final String SESSION_ONLY_PROPERTY = "ip_aeronautics.straddle.sessionOnly";

    /**
     * @return false on 26.4.1: the custom Rapier library (image colliders, clip regions, portal rims)
     * is not built for this port. IPStraddle.isAvailable() is false and the whole-ship crossing runs,
     * unless the session-only switch is on.
     */
    public static boolean isOwnBackendActive() {
        return false;
    }

    /** Whether server straddle sessions may run without the native physics extension (session-only mode). */
    public static boolean isSessionOnlyActive() {
        return Boolean.getBoolean(SESSION_ONLY_PROPERTY);
    }

    /** Whether the straddle session machinery should run (native backend or session-only mode). */
    public static boolean areSessionsRunnable() {
        return isOwnBackendActive() || isSessionOnlyActive();
    }

    /** @return why ships cannot straddle portals, or null when the backend runs. */
    public static String getFallbackReason() {
        return isSessionOnlyActive()
            ? "the ipa_rapier physics backend is not ported to 26.4.1; session-only mode (no collision with the destination)"
            : "the ipa_rapier physics backend is not ported to 26.4.1; ships cross whole through portals with stock Sable physics";
    }
}
