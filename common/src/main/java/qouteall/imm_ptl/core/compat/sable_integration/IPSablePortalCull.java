/*
 * Immersive Portals Revamped - reconstructed and modified file.
 * Original: Immersive Aeronautics 1.1.4 by ItsSoBread (Apache License 2.0), a derivative of
 * Immersive Portals for NeoForge (iPortalTeam; Apache License 2.0). Rebuilt as source from the
 * binary release and modified for Immersive Portals Revamped, 2026. This project's changes are
 * licensed under the PolyForm Shield License 1.0.0; the original code stays under the Apache
 * License 2.0. See NOTICE.
 *
 * Fabric 26.4.1 port: Sable 26.4 extracts sub-level terrain on the CPU in LevelExtractor.extract
 * instead of driving a SectionRenderDispatcher from LevelRenderer.renderSectionLayer. This gate
 * is now called at the head of LevelExtractor.extract while a portal view extracts the
 * destination world, and drives Sable's sub-level compile/pre-render path for that world.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.platform_specific.EarlyPlatformCheck;

/**
 * Enable gate for portal-side ship rendering (called from {@code MixinLevelExtractor_SablePortalCull}
 * while a portal view extracts the destination world). Active only when Sable's
 * {@code SubLevelRenderDispatcher} class exists and Sodium does not (Sable's Sodium renderer handles
 * sub-levels itself). Delegates to {@link IPSablePortalCullImpl} and turns itself off on the first error.
 */
public class IPSablePortalCull {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean checked = false;
    private static boolean enabled = false;
    private static boolean logged = false;

    private static boolean isEnabled() {
        if (!checked) {
            checked = true;

            try {
                Class.forName("dev.ryanhcode.sable.sublevel.render.dispatcher.SubLevelRenderDispatcher");
                boolean sodiumPresent = EarlyPlatformCheck.isModLoaded("sodium");
                enabled = !sodiumPresent;
                if (sodiumPresent) {
                    LOGGER.debug(
                        "[IPSablePortalCull] Sodium present - sable uses its Sodium renderer; this path stays off"
                    );
                }
            } catch (Throwable e) {
                enabled = false;
            }
        }

        return enabled;
    }

    public static void cullForPortalSideWorld(LevelExtractor extractor, ClientLevel world, Camera camera, float partialTick) {
        if (!isEnabled()) {
            return;
        }
        try {
            boolean culled = IPSablePortalCullImpl.cull(extractor, world, camera, partialTick);
            if (culled && !logged) {
                logged = true;
                LOGGER.debug(
                    "[IPSablePortalCull] driving sable sub-level compile/pre-render for portal-side world {} (sable vanilla renderer path)",
                    world.dimension().identifier()
                );
            }
        } catch (Throwable e) {
            enabled = false;
            LOGGER.debug("[IPSablePortalCull] disabled after error: {}", e.toString());
        }
    }
}
