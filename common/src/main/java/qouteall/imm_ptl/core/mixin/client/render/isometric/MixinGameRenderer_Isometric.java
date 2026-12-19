package qouteall.imm_ptl.core.mixin.client.render.isometric;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.state.GameRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.render.TransformationManager;

/**
 * Ports Immersive Portals' isometric view mode ({@code /portal debug isometric_enable}) to MC 26.3's
 * RenderPearl Reverse-Z projection pipeline. Priority 900 ensures our {@code @WrapOperation} passes the
 * isometric matrix before Sodium captures it in {@code GameRenderer.renderLevel}.
 */
@Mixin(value = GameRenderer.class, priority = 900)
public abstract class MixinGameRenderer_Isometric {
    @Shadow
    @Final
    private GameRenderState gameRenderState;

    @Inject(method = "extractCamera", at = @At("RETURN"))
    private void ip_applyIsometricCameraProjection(
        DeltaTracker deltaTracker, float cameraEntityPartialTicks, CallbackInfo ci
    ) {
        if (TransformationManager.isIsometricView) {
            this.gameRenderState.levelRenderState.cameraRenderState.projectionMatrix.set(
                TransformationManager.getIsometricProjection()
            );
        }
    }

    @WrapOperation(
        method = "renderLevel",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"
        )
    )
    private GpuBufferSlice ip_useIsometricLevelProjection(
        ProjectionMatrixBuffer instance, Matrix4f projectionMatrix, Operation<GpuBufferSlice> original
    ) {
        if (TransformationManager.isIsometricView) {
            return original.call(instance, TransformationManager.getIsometricProjection());
        }
        return original.call(instance, projectionMatrix);
    }

    @WrapOperation(
        method = "renderLevel",
        at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;setProjectionMatrix(Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lcom/mojang/blaze3d/ProjectionType;)V",
            ordinal = 0
        )
    )
    private void ip_useOrthographicProjectionType(
        GpuBufferSlice projectionMatrixBuffer, ProjectionType projectionType, Operation<Void> original
    ) {
        if (TransformationManager.isIsometricView) {
            original.call(projectionMatrixBuffer, ProjectionType.ORTHOGRAPHIC);
            return;
        }
        original.call(projectionMatrixBuffer, projectionType);
    }
}
