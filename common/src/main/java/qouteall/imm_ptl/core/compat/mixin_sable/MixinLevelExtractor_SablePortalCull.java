/*
 * Immersive Portals Revamped - reconstructed and modified file.
 * Original: Immersive Aeronautics 1.1.4 by ItsSoBread (Apache License 2.0), a derivative of
 * Immersive Portals for NeoForge (iPortalTeam; Apache License 2.0). Rebuilt as source from the
 * binary release and modified for Immersive Portals Revamped, 2026. This project's changes are
 * licensed under the PolyForm Shield License 1.0.0; the original code stays under the Apache
 * License 2.0. See NOTICE.
 *
 * Fabric 26.4.1 port: Minecraft 26.4 moved terrain extraction into LevelExtractor.extract and
 * removed LevelRenderer.renderSectionLayer. The hook is moved from the solid layer render to the
 * start of extraction of the portal-side world.
 */
package qouteall.imm_ptl.core.compat.mixin_sable;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.sable_integration.IPSablePortalCull;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;

/**
 * While a portal pass extracts the destination world with Sable's vanilla renderer, drives Sable's
 * sub-level compile/pre-render work for that world, so ships are ready to be drawn through portals.
 */
@Mixin(LevelExtractor.class)
public class MixinLevelExtractor_SablePortalCull {
    @Shadow
    private @Nullable ClientLevel level;

    @Inject(
        method = "extract",
        at = @At("HEAD"),
        require = 0
    )
    private void ip_cullSableSubLevelsForPortalPass(
        DeltaTracker deltaTracker, Camera camera, float partialTick, CallbackInfo ci
    ) {
        if (this.level == null) {
            return;
        }
        if (!PortalRendering.isRendering()) {
            return;
        }
        IPSablePortalCull.cullForPortalSideWorld((LevelExtractor) (Object) this, this.level, camera, partialTick);
    }
}
