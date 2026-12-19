/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Ported from IPR commit 86525c5d to our Fabric 26.4.1 base.
 */
package qouteall.imm_ptl.core.compat;

import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;

import java.util.List;
import java.util.function.Predicate;

/**
 * Portals whose bounding box touches a box, including large ones (vanilla entity search only
 * finds a portal near its centre). Global portals are added too.
 */
public final class IPPortalLookup {
    private IPPortalLookup() {
    }

    public static List<Portal> touching(final Level level, final AABB box, final Predicate<Portal> predicate) {
        final List<Portal> portals = McHelper.findEntitiesByBox(
            Portal.class, level, box, IPGlobal.maxNormalPortalRadius + 1, predicate
        );
        for (final Portal global : GlobalPortalStorage.getGlobalPortals(level)) {
            if (global.getBoundingBox().intersects(box) && predicate.test(global) && !portals.contains(global)) {
                portals.add(global);
            }
        }
        return portals;
    }
}
