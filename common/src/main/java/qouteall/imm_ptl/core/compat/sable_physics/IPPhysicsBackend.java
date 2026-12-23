/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Minimal placeholder: no custom physics backend on 26.4.1 (stock Sable physics).
 */
package qouteall.imm_ptl.core.compat.sable_physics;

public final class IPPhysicsBackend {
    private IPPhysicsBackend() {
    }

    /** @return null when stock Sable physics is used. */
    public static String getFallbackReason() {
        return null;
    }
}
