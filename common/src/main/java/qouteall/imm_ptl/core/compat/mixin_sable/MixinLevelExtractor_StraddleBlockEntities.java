/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1: adds far-half block entities of straddling ships into the extracted level render state.
 */
package qouteall.imm_ptl.core.compat.mixin_sable;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.sable_straddle.client.IPStraddleRenderExtract;

@Mixin(LevelExtractor.class)
public class MixinLevelExtractor_StraddleBlockEntities {
    @Shadow
    private @Nullable ClientLevel level;

    @Shadow
    @Final
    private LevelRenderState levelRenderState;

    @Inject(method = "extract", at = @At("TAIL"), require = 0)
    private void ip_extractStraddleFarBlockEntities(
        DeltaTracker deltaTracker, Camera camera, float partialTick, CallbackInfo ci
    ) {
        if (this.level == null || !qouteall.imm_ptl.core.render.context_management.PortalRendering.isRendering()) {
            return;
        }
        IPStraddleRenderExtract.extractFarBlockEntities(this.level, this.levelRenderState, partialTick);
        IPStraddleRenderExtract.extractFarEntities(this.level, this.levelRenderState, partialTick);
    }
}
