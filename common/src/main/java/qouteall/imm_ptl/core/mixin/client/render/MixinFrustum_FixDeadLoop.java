package qouteall.imm_ptl.core.mixin.client.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalDoubleRef;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.render.TransformationManager;
import qouteall.imm_ptl.core.render.portalview.PortalFrustumGuard;
import qouteall.q_misc_util.my_util.LimitedLogger;

/**
 * Non-{@code @Overwrite} safety net preventing {@link Frustum#offsetToFullyIncludeCameraCube(int)}
 * from ever dead-looping on isometric views or degenerate/non-finite projection matrices, while
 * staying composable with other mods mixing into {@link Frustum} (e.g. Flashback, Sodium, Iris).
 */
@Mixin(Frustum.class)
public abstract class MixinFrustum_FixDeadLoop {
    @Unique
    private static final Logger IP_LOGGER = LoggerFactory.getLogger(MixinFrustum_FixDeadLoop.class);

    @Unique
    private static final LimitedLogger IP_LIMITED_LOGGER = new LimitedLogger(10);

    @Shadow
    private double camX;

    @Shadow
    private double camY;

    @Shadow
    private double camZ;

    @Shadow
    private Vector4f viewVector;

    @Shadow
    @Final
    private Matrix4f matrix;

    @Inject(method = "offsetToFullyIncludeCameraCube", at = @At("HEAD"), cancellable = true)
    private void ip_guardFrustumOffsetHead(
        int gridSize,
        CallbackInfoReturnable<Frustum> cir,
        @Share("ip_offsetIterations") LocalIntRef iterations,
        @Share("ip_origCamX") LocalDoubleRef origCamX,
        @Share("ip_origCamY") LocalDoubleRef origCamY,
        @Share("ip_origCamZ") LocalDoubleRef origCamZ
    ) {
        if (TransformationManager.isIsometricView) {
            cir.setReturnValue((Frustum) (Object) this);
            return;
        }
        if (!PortalFrustumGuard.isValidFrustumForOffset(
            this.camX, this.camY, this.camZ, this.viewVector, this.matrix, gridSize
        )) {
            IP_LIMITED_LOGGER.invoke(() -> IP_LOGGER.warn(
                "Skipping Frustum.offsetToFullyIncludeCameraCube({}) for degenerate frustum (cam=({}, {}, {}), viewVector={})",
                gridSize, this.camX, this.camY, this.camZ, this.viewVector
            ));
            cir.setReturnValue((Frustum) (Object) this);
            return;
        }
        iterations.set(0);
        origCamX.set(this.camX);
        origCamY.set(this.camY);
        origCamZ.set(this.camZ);
    }

    @WrapOperation(
        method = "offsetToFullyIncludeCameraCube",
        at = @At(
            value = "INVOKE",
            target = "Lorg/joml/FrustumIntersection;intersectAab(FFFFFF)I"
        )
    )
    private int ip_boundFrustumOffsetLoop(
        FrustumIntersection instance,
        float minX, float minY, float minZ, float maxX, float maxY, float maxZ,
        Operation<Integer> original,
        @Share("ip_offsetIterations") LocalIntRef iterations,
        @Share("ip_origCamX") LocalDoubleRef origCamX,
        @Share("ip_origCamY") LocalDoubleRef origCamY,
        @Share("ip_origCamZ") LocalDoubleRef origCamZ
    ) {
        int count = iterations.get();
        if (count >= PortalFrustumGuard.MAX_OFFSET_ITERATIONS
            || !PortalFrustumGuard.isFiniteAab(minX, minY, minZ, maxX, maxY, maxZ)) {
            this.camX = origCamX.get();
            this.camY = origCamY.get();
            this.camZ = origCamZ.get();
            IP_LIMITED_LOGGER.invoke(() -> IP_LOGGER.warn(
                "Aborted Frustum.offsetToFullyIncludeCameraCube after {} iterations to prevent dead-loop (viewVector={})",
                count, this.viewVector
            ));
            return FrustumIntersection.INSIDE;
        }
        iterations.set(count + 1);
        return original.call(instance, minX, minY, minZ, maxX, maxY, maxZ);
    }
}
