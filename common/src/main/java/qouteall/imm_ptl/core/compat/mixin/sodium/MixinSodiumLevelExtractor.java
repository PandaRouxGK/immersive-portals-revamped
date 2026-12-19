package qouteall.imm_ptl.core.compat.mixin.sodium;

import net.caffeinemc.mods.sodium.client.world.LevelRendererExtension;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumCompat;

/**
 * Clears the pending initial-reload skip for a secondary world if an explicit {@link LevelExtractor#allChanged()}
 * happens after {@code ClientWorldLoader.createSecondaryClientWorld()} finishes (e.g. shader toggle, F3+A, or
 * render distance change before the first {@code extract()}).
 * Applied only when Sodium is loaded and verified by {@code IPCompatMixinPlugin}.
 */
@Mixin(LevelExtractor.class)
public class MixinSodiumLevelExtractor {
    @Shadow
    @Final
    private LevelRenderer levelRenderer;

    @Inject(method = "allChanged", at = @At("HEAD"), require = 0)
    private void ip_clearSkipOnExplicitAllChanged(CallbackInfo ci) {
        if (!ClientWorldLoader.getIsCreatingClientWorld()
            && this.levelRenderer instanceof LevelRendererExtension ext) {
            SodiumCompat.onExplicitAllChanged(ext.sodium$getWorldRenderer(), false);
        }
    }
}
