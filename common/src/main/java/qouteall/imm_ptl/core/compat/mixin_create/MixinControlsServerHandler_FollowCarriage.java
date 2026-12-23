/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 */
package qouteall.imm_ptl.core.compat.mixin_create;

import com.simibubi.create.content.contraptions.actors.trainControls.ControlsServerHandler;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.create_integration.IPCreateTrainControls;

/** Keeps a train driver's controls bound to the best live carriage copy across portals. */
@Mixin(value = ControlsServerHandler.class, remap = false)
public abstract class MixinControlsServerHandler_FollowCarriage {
    @Shadow
    @Final
    private static Map<ServerLevel, Map<UUID, Object>> SESSIONS;

    @Inject(method = "tick", at = @At("HEAD"))
    private static void ip_beforeTick(final ServerLevel world, final CallbackInfo ci) {
        IPCreateTrainControls.beforeTick(world, SESSIONS);
    }

    @Inject(method = "stopOwner", at = @At("HEAD"), cancellable = true)
    private static void ip_keepDriverOnCopyRemoval(final CarriageContraptionEntity owner, final CallbackInfo ci) {
        if (!IPCreateTrainControls.stopsDriverOnRemoval(owner)) {
            ci.cancel();
        }
    }
}
