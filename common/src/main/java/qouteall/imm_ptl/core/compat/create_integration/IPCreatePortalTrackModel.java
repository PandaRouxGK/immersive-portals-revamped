/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric port note: clean stub for 26.4.1. The original cut the Create portal-track baked
 * model at portal seams through NeoForge's ModelEvent.ModifyBakingResult and
 * BakedModelWrapper. Fabric has no equivalent model-bake event wired in this port, so
 * tracks render stock until the model wrapper is ported.
 */
package qouteall.imm_ptl.core.compat.create_integration;

/**
 * Create portal track model seam cutting (stub).
 * <p>
 * Missing APIs: Fabric/loader model modification hook at bake time (the old code used
 * NeoForge {@code ModelEvent.ModifyBakingResult} and {@code BakedModelWrapper}).
 */
public final class IPCreatePortalTrackModel {
    private IPCreatePortalTrackModel() {
    }

    /** Whether seam-cut portal track models are active on this port. */
    public static boolean isAvailable() {
        return false;
    }
}
