/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1 port: seated-view detection for Create trains and Sable ships.
 */
package qouteall.imm_ptl.core.compat;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.compat.create_integration.IPCreateRiderTrace;
import qouteall.imm_ptl.core.compat.create_integration.IPCreateSeatedView;
import qouteall.imm_ptl.core.compat.sable_straddle.client.IPStraddleSeatView;
import qouteall.imm_ptl.core.platform_specific.EarlyPlatformCheck;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * Client: a seated player whose head, as drawn, is past the portal plane of the vehicle it rides, before the server
 * has moved it through (a seat on a train, {@link IPCreateSeatedView}). Safe to call without Create.
 */
public final class IPSeatedView {
    private static final boolean CREATE = EarlyPlatformCheck.isModLoaded("create");
    private static final boolean SABLE = EarlyPlatformCheck.isModLoaded("sable");

    /**
     * @param portal the portal the view and the crosshair go through
     * @param origin a point just in front of the portal plane, level with the head
     */
    public record View(Portal portal, Vec3 origin) {
    }

    private IPSeatedView() {
    }

    @Nullable
    public static View of(final float partialTick) {
        if (SABLE) {
            final IPStraddleSeatView.Crossing crossing = IPStraddleSeatView.crossing(partialTick);
            if (crossing != null) {
                return new View(crossing.portal(), crossing.origin());
            }
        }
        return CREATE ? IPCreateSeatedView.of(partialTick) : null;
    }

    /** After each frame was drawn; {@code crossPortal}: whether IP's cross-portal view drew it (train rider trace). */
    public static void afterFrame(final boolean crossPortal) {
        if (CREATE) {
            IPCreateRiderTrace.afterFrame(crossPortal);
        }
    }
}
