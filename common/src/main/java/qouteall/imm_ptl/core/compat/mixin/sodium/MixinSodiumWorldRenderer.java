package qouteall.imm_ptl.core.compat.mixin.sodium;

import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumCompat;

/**
 * Eliminates the redundant immediate {@code SodiumWorldRenderer.reload()} (stopping and restarting all
 * Sodium worker threads) on the first {@code extract()} of a newly created secondary client world whose
 * {@code SodiumWorldRenderer} was just freshly initialized by {@code setLevel()}.
 * Applied only when Sodium is loaded and verified by {@code IPCompatMixinPlugin}.
 */
@Mixin(value = SodiumWorldRenderer.class, remap = false)
public class MixinSodiumWorldRenderer {
    @Inject(method = "setLevel", at = @At("TAIL"), require = 0)
    private void ip_markFreshSecondaryWorldRenderer(@Nullable ClientLevel level, CallbackInfo ci) {
        SodiumCompat.onSetLevel(this, level != null, ClientWorldLoader.getIsCreatingClientWorld());
    }

    @Inject(method = "reload", at = @At("HEAD"), cancellable = true, require = 0)
    private void ip_skipRedundantInitialReload(CallbackInfo ci) {
        if (SodiumCompat.consumeSkipInitialReload(this)) {
            ci.cancel();
        }
    }
}
