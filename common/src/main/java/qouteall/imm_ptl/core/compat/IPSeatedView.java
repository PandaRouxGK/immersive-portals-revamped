/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Minimal placeholder: seated-view detection for Create trains and ship seats arrives with the Create
 * integration lot.
 */
package qouteall.imm_ptl.core.compat;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.portal.Portal;

public final class IPSeatedView {
    public record View(Portal portal, Vec3 origin) {
    }

    private IPSeatedView() {
    }

    @Nullable
    public static View of(final float partialTick) {
        return null;
    }

    public static void afterFrame(final boolean crossPortal) {
    }
}
