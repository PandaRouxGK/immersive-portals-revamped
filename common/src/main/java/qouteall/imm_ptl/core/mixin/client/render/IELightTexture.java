/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Ported to 26.4.1: LightTexture is replaced by LightmapRenderStateExtractor (the lightmap itself
 * is a GPU texture in Lightmap, with no CPU pixels).
 */
package qouteall.imm_ptl.core.mixin.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LightmapRenderStateExtractor.class)
public interface IELightTexture {
    @Accessor("needsUpdate")
    void ip_setUpdateLightTexture(boolean update);

    /** 26.4.1 has no CPU-side lightmap pixels; kept so callers compile. */
    default NativeImage ip_getLightPixels() {
        return null;
    }
}
