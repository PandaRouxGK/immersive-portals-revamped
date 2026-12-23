package qouteall.imm_ptl.core.compat.mixin.soundphysics;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.compat.soundphysics_compatibility.SoundPhysicsCompat;

/**
 * Keeps Sound Physics Remastered's async {@code Sound engine} thread reading the player's physical
 * {@link ClientLevel} instead of {@code Minecraft.level}, which Immersive Portals temporarily swaps
 * on the render thread during portal view rendering and remote world ticking.
 * Applied only when {@code sound_physics_remastered} is loaded and verified by {@code IPCompatMixinPlugin}.
 */
@Pseudo
@Mixin(
    targets = "com.sonicether.soundphysics.utils.LevelAccessUtils",
    remap = false
)
public class MixinSoundPhysicsLevelAccessUtils {
    @WrapOperation(
        method = "getClientLevelProxy",
        require = 0,
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/client/multiplayer/ClientLevel;",
            opcode = Opcodes.GETFIELD
        )
    )
    private static ClientLevel ip_usePlayerPhysicalLevel(
        Minecraft mc,
        Operation<ClientLevel> original
    ) {
        return SoundPhysicsCompat.resolveSoundLevel(mc, original.call(mc));
    }
}
