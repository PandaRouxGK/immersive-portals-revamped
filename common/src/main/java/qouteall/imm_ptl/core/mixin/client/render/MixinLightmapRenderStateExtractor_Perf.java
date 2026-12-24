package qouteall.imm_ptl.core.mixin.client.render;

import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.render.portalview.PortalViewRenderer;

/** Opt-in lightmap extract counter/timer for -Dip.fpslog=true; does nothing otherwise. */
@Mixin(LightmapRenderStateExtractor.class)
public abstract class MixinLightmapRenderStateExtractor_Perf {
    @Inject(method = "extract", at = @At("HEAD"))
    private void ip_perfExtractStart(LightmapRenderState state, float partialTicks, CallbackInfo ci) {
        PortalViewRenderer.perfOnLightmapExtractStart();
    }

    @Inject(method = "extract", at = @At("RETURN"))
    private void ip_perfExtractEnd(LightmapRenderState state, float partialTicks, CallbackInfo ci) {
        PortalViewRenderer.perfOnLightmapExtractEnd();
    }
}
