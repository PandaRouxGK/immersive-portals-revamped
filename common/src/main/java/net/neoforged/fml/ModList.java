/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric shim for the NeoForge ModList calls used by the Create integration: delegates to the port's
 * platform check. Kept in the vendored sources so the Create code needs no NeoForge.
 */
package net.neoforged.fml;

import qouteall.imm_ptl.core.platform_specific.EarlyPlatformCheck;

public final class ModList {
    private static final ModList INSTANCE = new ModList();

    private ModList() {
    }

    public static ModList get() {
        return INSTANCE;
    }

    public boolean isLoaded(final String modId) {
        return EarlyPlatformCheck.isModLoaded(modId);
    }

    public boolean isLoaded(final String modId, final boolean tolerateMissing) {
        return EarlyPlatformCheck.isModLoaded(modId);
    }
}
