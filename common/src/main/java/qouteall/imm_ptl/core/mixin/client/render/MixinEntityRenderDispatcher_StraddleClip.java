/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1: wires the buffered entity clipping hook into Sable entity submission.
 */
package qouteall.imm_ptl.core.mixin.client.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.compat.sable_straddle.client.IPStraddleRender;

@Mixin(EntityRenderDispatcher.class)
public class MixinEntityRenderDispatcher_StraddleClip {
    @Inject(method = "extractEntity", at = @At("RETURN"), require = 0)
    private void ip_rememberExtractedEntity(Entity entity, float partialTick,
                                            CallbackInfoReturnable<EntityRenderState> cir) {
        IPStraddleRender.rememberExtractedEntity(entity, cir.getReturnValue());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @WrapOperation(
        method = "submit",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;submit(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V"
        ),
        require = 0
    )
    private void ip_clipEntityCollector(
        EntityRenderer renderer, EntityRenderState state, PoseStack poseStack,
        SubmitNodeCollector collector, CameraRenderState camera, Operation<Void> original
    ) {
        original.call(renderer, state, poseStack,
            IPStraddleRender.clippingCollectorForEntity(state, camera, collector), camera);
    }
}
