/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1: wires the buffered block-entity clipping hook into Sable block-entity submission.
 */
package qouteall.imm_ptl.core.mixin.client.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.compat.sable_straddle.client.IPStraddleRender;

@Mixin(net.minecraft.client.renderer.LevelRenderer.class)
public class MixinLevelRenderer_StraddleBlockEntityClip {
    @WrapOperation(
        method = "submitBlockEntities",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher;submit(Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V"
        ),
        require = 0
    )
    private void ip_clipBlockEntityCollector(
        BlockEntityRenderDispatcher dispatcher, BlockEntityRenderState state, PoseStack poseStack,
        SubmitNodeCollector collector, CameraRenderState camera, Operation<Void> original
    ) {
        original.call(dispatcher, state, poseStack,
            IPStraddleRender.clippingCollectorForBlockEntity(state, camera, collector), camera);
    }
}
