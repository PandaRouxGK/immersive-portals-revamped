/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric port note: clean documented stub isolating the render backends that are not ported yet.
 */
package qouteall.imm_ptl.core.compat.sable_straddle.client;

/**
 * Render-backend isolation for the straddle pipeline in this 26.4.1 tree:
 * <ul>
 *     <li><b>Sable terrain and block entities</b> are real: {@code IPStraddleTerrainSnapshots} clips Sable's
 *     {@code PlotSectionMesh.Snapshot} quads on the CPU for the near half and adds the mapped far-half snapshots
 *     (with destination sky light) through {@code SablePlotTerrainHooks}; {@code IPStraddleRenderExtract} extracts
 *     far-half block entities into the destination render state and the two Sable block-entity mixins cut the source
 *     side. No per-ship shader uniform is needed for terrain, so {@link #applyShipClipUniform} stays a no-op.</li>
 *     <li><b>Iris</b>: {@code IrisPortalRenderer} is a no-op stub and cross-portal views are disabled
 *     ({@code CrossPortalViewRendering}); the near-ship translucent overlay pass
 *     ({@code IPStraddleRender.forEachNearShip}) needs the Iris portal-view renderer, its shadow-pass check and
 *     RenderPipelines scissor/shader access, so {@link #irisPortalViewAvailable} stays false.</li>
 *     <li><b>SubmitNodeCollector</b>: buffered block-entity/entity clipping replaces the old
 *     {@code MultiBufferSource} path; Sable block entities are handled by extraction and centre cuts instead. The
 *     generic source-wrapping hooks stay pass-through until a collector-level clipping adapter exists.</li>
 * </ul>
 * When a backend lands, replace only the matching method here; callers stay unchanged.
 */
public final class IPStraddleRenderHooks {
    private IPStraddleRenderHooks() {
    }

    /** Whether Iris can draw the near-ship translucent overlay pass (false: Iris portal renderer is a stub). */
    public static boolean irisPortalViewAvailable() {
        return false;
    }

    /**
     * Whether the Sable 2.0.6 render adaptation is installed. Terrain and block entities are cut by CPU clipping of
     * Sable's PlotSectionMesh snapshots ({@code IPStraddleTerrainSnapshots}, {@code IPStraddleRenderExtract} and the
     * block-entity mixins), so no per-ship shader uniform is required for terrain in this port.
     */
    public static boolean sableRenderHooksInstalled() {
        return true;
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
