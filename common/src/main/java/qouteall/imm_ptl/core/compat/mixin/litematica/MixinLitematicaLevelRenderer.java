package qouteall.imm_ptl.core.compat.mixin.litematica;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import qouteall.imm_ptl.core.compat.litematica_compatibility.LitematicaCompat;

/**
 * Tracks when a secondary (non-main) {@link LevelRenderer} is executing {@link LevelRenderer#close()} or
 * {@link LevelRenderer#endFrame()} so {@link MixinLitematicaRenderer} suppresses Litematica's global hooks
 * (which would otherwise close or over-rotate Minecraft's shared {@code GameRenderer.fogRenderer}).
 * Applied only when Litematica is loaded and verified by {@code IPCompatMixinPlugin}.
 */
@Mixin(value = LevelRenderer.class, priority = 1500)
public class MixinLitematicaLevelRenderer {
    @WrapMethod(method = "close", require = 0)
    private void ip_guardLitematicaSecondaryClose(Operation<Void> original) {
        boolean suppressed = LitematicaCompat.beginLevelRendererClose((LevelRenderer) (Object) this);
        try {
            original.call();
        }
        finally {
            LitematicaCompat.endLevelRendererClose(suppressed);
        }
    }

    @WrapMethod(method = "endFrame", require = 0)
    private void ip_guardLitematicaSecondaryEndFrame(Operation<Void> original) {
        boolean suppressed = LitematicaCompat.beginLevelRendererEndFrame((LevelRenderer) (Object) this);
        try {
            original.call();
        }
        finally {
            LitematicaCompat.endLevelRendererEndFrame(suppressed);
        }
    }
}
