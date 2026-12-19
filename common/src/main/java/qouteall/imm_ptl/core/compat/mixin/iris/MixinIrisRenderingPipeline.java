package qouteall.imm_ptl.core.compat.mixin.iris;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.compat.iris_portal_view.IrisViewPipelines;

/**
 * Prevents newly created {@link IrisRenderingPipeline} instances (both portal-view pipelines and main-world
 * per-dimension pipelines after crossing a portal) from triggering a redundant {@link LevelExtractor#allChanged()}
 * on their first {@code beginLevelRendering()} when that exact {@link LevelExtractor} was already initialized
 * or reloaded with identical {@code WorldRenderingSettings}.
 * <p>
 * Per-{@link LevelExtractor} tracking ensures any dimension still reloads once after enabling shaders,
 * switching packs, or changing AO/directional-shading/vertex-format/material-map settings while avoiding
 * redundant Sodium worker restarts, chunk reload flashes, and Voxy teardowns on portal crossings or portal
 * view creation. Optional, see {@code IPCompatMixinPlugin}.
 */
@Mixin(value = IrisRenderingPipeline.class, remap = false)
public class MixinIrisRenderingPipeline {
    @WrapOperation(
        method = "beginLevelRendering",
        require = 0,
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;allChanged()V"
        )
    )
    private void ip_skipRedundantAllChanged(
        LevelExtractor instance,
        Operation<Void> original
    ) {
        if (IrisViewPipelines.shouldSkipBeginLevelRenderingAllChanged(instance)) {
            return;
        }
        original.call(instance);
        IrisViewPipelines.onBeginLevelRenderingAllChanged(instance);
    }
}
