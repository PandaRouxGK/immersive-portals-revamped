/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric port note: clean stub for 26.4.1. The original implementation drew Flywheel
 * half-shafts/effect visuals and cut baked models at a portal plane. It needs the
 * portal_pieces client effect pipeline (IPPortalWorldEffect, IPPortalPieceWalk,
 * IPPortalPieceTargets, IPPortalShipFramesClient) and a render-stage/model-bake hook,
 * neither of which exists in this port yet. The public entry points stay no-ops so
 * Create shafts keep working without half-shaft rendering across portals.
 */
package qouteall.imm_ptl.core.compat.create_integration;

/**
 * Portal half-shaft rendering for Create kinetic shafts (stub).
 * <p>
 * Missing APIs: {@code portal_pieces} client world effects and piece walking, plus
 * NeoForge {@code RenderLevelStageEvent} and {@code ModelEvent.ModifyBakingResult}.
 */
public final class IPCreatePortalShaftHalves {
    private IPCreatePortalShaftHalves() {
    }

    /** Whether half-shaft rendering across portals is available on this port. */
    public static boolean isAvailable() {
        return false;
    }

    /** Per-client-tick hook kept for the future effect registration; currently a no-op. */
    public static void clientTick() {
    }
}
