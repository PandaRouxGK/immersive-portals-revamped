/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1: cuts block entities of straddling ships by their centre in the source pass.
 */
package qouteall.imm_ptl.core.compat.mixin_sable;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.sable_straddle.client.IPStraddleRender;

@Mixin(targets = "dev.ryanhcode.sable.mixinhelpers.sublevel_render.vanilla.VanillaSubLevelBlockEntityRenderer")
public class MixinSableBlockEntityRenderer_StraddleCut {
    @Inject(method = "renderSingleBE", at = @At("HEAD"), cancellable = true, require = 0)
    private void ip_skipCutBlockEntity(BlockEntity blockEntity, com.mojang.blaze3d.vertex.PoseStack poseStack,
                                       float partialTick, double camX, double camY, double camZ, CallbackInfo ci) {
        if (!IPStraddleRender.keepsByCentre(blockEntity)) {
            ci.cancel();
        }
    }
}
