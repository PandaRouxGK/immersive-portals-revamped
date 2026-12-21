package qouteall.imm_ptl.core.compat.mixin.sable;

import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.sable_integration.IPSableStraddleImages;

/**
 * Captures an impulse given to a Sable sub-level before the source physics step can cancel it
 * against the source geometry (for example a hull clamped inside a portal frame). The impulse is
 * converted to a world-space velocity delta and handed to the straddle image coupling, which
 * transmits the part that the source collision swallowed to the destination image bodies.
 * Internal Sable impulses use wakeUp=false and are ignored.
 */
@Mixin(value = RigidBodyHandle.class, remap = false)
public class MixinSableImpulseCapture {
    @Shadow
    @Final
    private PhysicsPipelineBody body;

    @Inject(
        method = "applyLinearAndAngularImpulse(Lorg/joml/Vector3dc;Lorg/joml/Vector3dc;Z)V",
        at = @At("HEAD"),
        remap = false,
        require = 0
    )
    private void ipCaptureStraddleImpulse(
        Vector3dc impulse, Vector3dc torque, boolean wakeUp, CallbackInfo ci
    ) {
        if (!wakeUp || impulse == null) {
            return;
        }
        if (this.body instanceof ServerSubLevel subLevel) {
            IPSableStraddleImages.onSourceImpulse(subLevel, impulse, torque);
        }
    }
}
