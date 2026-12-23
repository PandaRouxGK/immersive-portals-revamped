package qouteall.imm_ptl.core.mixin.client.render;

import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.render.portalview.DynamicRingBufferLogic;

/**
 * Tracks RenderPearl GPU frame submissions across both OpenGL and Vulkan backends so
 * {@link MixinMappableRingBuffer} knows whether a slot's fence belongs to the current unsubmitted
 * frame or an already-submitted frame.
 */
@Mixin(FrontendCommandEncoder.class)
public abstract class MixinCommandEncoder {
    @Inject(method = "submit", at = @At("RETURN"))
    private void ip_onSubmit(CallbackInfo ci) {
        DynamicRingBufferLogic.onGpuSubmit();
    }
}
