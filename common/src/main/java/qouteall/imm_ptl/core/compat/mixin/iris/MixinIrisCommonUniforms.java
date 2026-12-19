/*
 * Adapted from the Immersive Portals port for Minecraft 26.3 (other-ports/ImmersivePortalsMod,
 * compat/iris_portal_view/mixin/MixinIrisCommonUniforms.java), Copyright 2020 qouteall and contributors,
 * licensed under the Apache License, Version 2.0. Changes: require = 0, runtime proof flag.
 */
package qouteall.imm_ptl.core.compat.mixin.iris;

import net.irisshaders.iris.gl.state.FogMode;
import net.irisshaders.iris.gl.uniform.DynamicUniformHolder;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.shaderpack.IdMap;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.uniforms.CommonUniforms;
import net.irisshaders.iris.uniforms.FrameUpdateNotifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.IPCompatMixinPlugin;
import qouteall.imm_ptl.core.compat.iris_portal_view.IrisPortalClipping;

/**
 * Registers the portal view clip coefficients with Iris' uniform system (programs that do not declare
 * the uniform ignore it). Supports both Iris 1.11.x ({@code addDynamicUniforms}) and Iris 1.12.x
 * ({@code addNonDynamicUniforms} feeding {@code iris_FrameUniforms} UBO). Optional, see MixinIrisPipelineManager.
 */
@Mixin(value = CommonUniforms.class, remap = false)
public class MixinIrisCommonUniforms {
    @Inject(method = "addDynamicUniforms", at = @At("RETURN"), require = 0)
    private static void ip_addPortalClipping(DynamicUniformHolder uniforms, FogMode fogMode, CallbackInfo ci) {
        uniforms.uniform4f(IrisPortalClipping.UNIFORM, IrisPortalClipping::getCoefficients, IrisPortalClipping.NOTIFIER);
        IrisPortalClipping.onUniformRegistered();
    }

    @Inject(method = "addNonDynamicUniforms", at = @At("RETURN"), require = 0)
    private static void ip_addPortalClippingFrame(
        UniformHolder uniforms,
        IdMap idMap,
        PackDirectives packDirectives,
        FrameUpdateNotifier updateNotifier,
        CallbackInfo ci
    ) {
        if (IPCompatMixinPlugin.usesIrisFrameUniforms()) {
            uniforms.uniform4f(
                UniformUpdateFrequency.PER_FRAME,
                IrisPortalClipping.UNIFORM,
                IrisPortalClipping::getCoefficients
            );
            IrisPortalClipping.onUniformRegistered();
        }
    }
}
