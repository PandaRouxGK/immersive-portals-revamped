package qouteall.imm_ptl.core.compat.mixin.fwa;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.fwa_compatibility.FancyWorldAnimationsCompat;

/**
 * Isolates Fancy World Animations ({@code fwa}) to the player's physical dimension so background
 * portal chunk loads, portal view rendering, and seamless dimension transitions cannot leave
 * cross-dimension {@code ChainAnimation} entries in FWA's global animation map (which otherwise
 * triggers an infinite {@code ConcurrentHashMap} mutation loop and permanent render-thread freeze).
 * Applied only when {@code fwa} is loaded and verified by {@code IPCompatMixinPlugin}.
 */
@Pseudo
@Mixin(
    targets = "fr.madu59.fwa.FancyWorldAnimationsClient",
    remap = false
)
public class MixinFancyWorldAnimationsClient {
    @Inject(
        method = "onBlockUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;Z)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private static void ip_guardOnBlockUpdate(
        BlockPos pos,
        BlockState oldState,
        BlockState newState,
        boolean propagate,
        CallbackInfo ci
    ) {
        if (FancyWorldAnimationsCompat.shouldSuppress()) {
            ci.cancel();
            return;
        }
        FancyWorldAnimationsCompat.syncActiveLevelIfChanged();
    }

    @Inject(
        method = "render(Lfr/madu59/fwa/rendering/AnimationRenderingContext;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private static void ip_guardRender(@Coerce Object context, CallbackInfo ci) {
        if (FancyWorldAnimationsCompat.shouldSuppress()) {
            ci.cancel();
            return;
        }
        FancyWorldAnimationsCompat.syncActiveLevelIfChanged();
    }
}
