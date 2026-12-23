/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric port note: clean documented stub isolating the render backends that are not ported yet.
 */
package qouteall.imm_ptl.core.compat.sable_straddle.client;

/**
 * Stub for the two render-backend hooks that block the straddle render pipeline in this tree:
 * <ul>
 *     <li><b>Iris</b>: {@code IrisPortalRenderer} is a no-op stub and cross-portal views are disabled
 *     ({@code CrossPortalViewRendering}); the near-ship translucent overlay pass
 *     ({@code IPStraddleRender.forEachNearShip}) needs the Iris portal-view renderer and shadow-pass check.</li>
 *     <li><b>Sable</b>: the client render mixins that install the per-ship clip uniform, override the ship pose for
 *     far-half projections and feed the far-half sky light are not present in this port yet. The core clip logic
 *     ({@code IPStraddleRender.beginShipDraw/endShipDraw}, CPU clipping, projections, block-entity/entity cuts)
 *     is real and ready for those mixins.</li>
 * </ul>
 * When either backend lands, replace only the matching method here; callers stay unchanged.
 */
public final class IPStraddleRenderHooks {
    private IPStraddleRenderHooks() {
    }

    /** Whether Iris can draw the near-ship translucent overlay pass (false: Iris portal renderer is a stub). */
    public static boolean irisPortalViewAvailable() {
        return false;
    }

    /** Whether Sable's client render hooks call the straddle clip/projection API (false: hooks not ported). */
    public static boolean sableRenderHooksInstalled() {
        return false;
    }
    /** 26.4.1 render pipelines: installs the ship clip plane into the shader/pipeline. */
    public static boolean applyShipClipUniform(final Object shader, final float[] equation) {
        return false;
    }

    public static void clearShipClipUniform(final Object shader) {
    }

    /** 26.4.1 SubmitNodeCollector: entity clipping source hook (old MultiBufferSource path). */
    public static Object entityClippingSource(final Object source) {
        return source;
    }

    /** 26.4.1 SubmitNodeCollector: block entity clipping source hook. */
    public static Object blockEntityClippingSource(final Object source) {
        return source;
    }

    /** Scissor stack hook for the near-ship pass. */
    public static boolean pushScissor(final int[] rect) {
        return false;
    }

    public static void popScissor() {
    }

}
