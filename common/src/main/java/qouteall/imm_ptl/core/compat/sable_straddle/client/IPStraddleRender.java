/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric port note: clean stub for 26.4.1. The original ship/portal render projections need
 * the portal_pieces plane clipping pipeline (IPPlaneClippingBufferSource, IPNearTranslucents),
 * Iris portal-view hooks and Sable render-event mixins, which are not ported yet. Entry points
 * stay no-ops so render callers compile and ships render stock without cut/projection passes.
 */
package qouteall.imm_ptl.core.compat.sable_straddle.client;

import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * Rendering of ships straddling a portal (stub).
 * <p>
 * Missing APIs: {@code portal_pieces} clipping and portal-chain render helpers, the
 * Iris portal-view pass, and Sable client render hooks.
 */
public final class IPStraddleRender {
    private IPStraddleRender() {
    }

    @FunctionalInterface
    public interface ProjectionDraw {
        void draw(ClientSubLevel ship);
    }

    public static boolean isProjecting() {
        return false;
    }

    public static boolean isProjecting(final SubLevel ship) {
        return false;
    }

    public static void forEachProjection(final ProjectionDraw draw) {
    }

    public static void forEachNearShip(final Matrix4f projectionMatrix, final Matrix4f modelView, final Vec3 camera,
                                       final ProjectionDraw draw) {
    }

    public static @Nullable Object projectionSession(final ClientSubLevel ship) {
        return null;
    }
}
