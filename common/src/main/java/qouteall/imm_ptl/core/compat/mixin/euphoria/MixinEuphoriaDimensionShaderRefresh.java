package qouteall.imm_ptl.core.compat.mixin.euphoria;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.euphoria_compatibility.EuphoriaPatcherCompat;

/**
 * Prevents Euphoria Patcher's {@code DimensionShaderRefresh} from treating Immersive Portals'
 * temporary {@code Minecraft.level} switches (portal view rendering, remote world ticking) as a real
 * player dimension change, which would otherwise swap Iris' shader pack and call
 * {@code PipelineManager.destroyPipeline()} twice per frame.
 * Applied only when {@code euphoria_patcher} is loaded and verified by {@code IPCompatMixinPlugin}.
 */
@Pseudo
@Mixin(
    targets = "com.euphoriapatches.euphoria_patcher.integration.iris.DimensionShaderRefresh",
    remap = false
)
public class MixinEuphoriaDimensionShaderRefresh {
    @Inject(method = "beforePreparePipeline", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ip_skipBeforePreparePipelineInPortalView(CallbackInfo ci) {
        if (EuphoriaPatcherCompat.shouldSuppressDimensionRefresh()) {
            ci.cancel();
        }
    }

    @Inject(method = "onSetLevelReturn", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ip_skipOnSetLevelReturnDuringWorldSwitch(CallbackInfo ci) {
        if (EuphoriaPatcherCompat.shouldSuppressDimensionRefresh()) {
            ci.cancel();
        }
    }

    @Inject(method = "processPending", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ip_skipProcessPendingDuringWorldSwitch(CallbackInfo ci) {
        if (EuphoriaPatcherCompat.shouldSuppressDimensionRefresh()) {
            ci.cancel();
        }
    }

    @Inject(method = "applySwap", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ip_skipEquivalentDimensionSwap(
        String targetDimension,
        boolean fastPath,
        CallbackInfo ci
    ) {
        if (EuphoriaPatcherCompat.shouldSuppressDimensionRefresh()
            || EuphoriaPatcherCompat.shouldSkipEquivalentDimensionSwap(targetDimension)) {
            ci.cancel();
        }
    }
}
