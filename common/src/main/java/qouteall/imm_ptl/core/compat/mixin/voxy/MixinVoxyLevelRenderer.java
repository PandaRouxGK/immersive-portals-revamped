package qouteall.imm_ptl.core.compat.mixin.voxy;

import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.voxy_compatibility.VoxyCompat;

/**
 * Coordinates Voxy's per-{@link LevelRenderer} lifecycle with Immersive Portals' per-dimension renderers:
 * blocks unvisited portal dimensions from allocating {@code VoxyRenderSystem} instances, keeps recently
 * visited dimensions warm in an LRU cache, tracks shutdowns, and resets Voxy's static Iris viewport
 * capture after each portal view render.
 */
@Mixin(value = LevelRenderer.class, priority = 1500)
public class MixinVoxyLevelRenderer {
    @Inject(method = "voxy$createRenderer", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void ip_preventDuplicateVoxyRenderers(CallbackInfo ci) {
        if (!VoxyCompat.allowCreateRenderer((LevelRenderer) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "voxy$createRenderer", at = @At("TAIL"), require = 0, remap = false)
    private void ip_afterCreateVoxyRenderer(CallbackInfo ci) {
        VoxyCompat.onAfterCreateRenderer((LevelRenderer) (Object) this);
    }

    @Inject(method = "voxy$shutdownRenderer", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void ip_preventShutdownDuringPortalView(CallbackInfo ci) {
        if (!VoxyCompat.allowShutdownRenderer()) {
            ci.cancel();
        }
    }

    @Inject(method = "voxy$shutdownRenderer", at = @At("TAIL"), require = 0, remap = false)
    private void ip_afterShutdownVoxyRenderer(CallbackInfo ci) {
        VoxyCompat.onShutdownRenderer((LevelRenderer) (Object) this);
    }

    @Inject(method = "render", at = @At("RETURN"), require = 0)
    private void ip_clearVoxyIrisViewportAfterPortalView(CallbackInfo ci) {
        VoxyCompat.onLevelRenderReturn((LevelRenderer) (Object) this);
    }
}
