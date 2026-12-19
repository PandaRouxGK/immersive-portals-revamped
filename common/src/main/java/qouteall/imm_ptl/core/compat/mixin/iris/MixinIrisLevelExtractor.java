package qouteall.imm_ptl.core.compat.mixin.iris;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.iris_portal_view.IrisViewPipelines;

/**
 * Tracks the Iris {@code WorldRenderingSettings} snapshot for each {@link LevelExtractor}:
 * <ul>
 *   <li>Records the snapshot whenever {@code setLevel(nonNull)} or {@code allChanged()} completes.</li>
 *   <li>At the start of {@code extract(...)}, triggers a one-time {@code allChanged()} before Sodium's
 *       {@code setupTerrain()} / {@code GlBufferArena} upload if this extractor holds a stale
 *       {@code ChunkVertexType} (e.g. after toggling shaders OFF&#x2192;ON, which would otherwise crash
 *       {@code GpuBuffer.slice} on vertex stride mismatch) or, when shaders are OFF, any stale Iris
 *       non-block-state settings (covering both portal views and blind dimension transitions where
 *       {@code VanillaRenderingPipeline} never calls {@code allChanged()}).</li>
 * </ul>
 * Optional, applied only when Iris is loaded and verified by {@code IPCompatMixinPlugin}.
 */
@Mixin(LevelExtractor.class)
public class MixinIrisLevelExtractor {
    @Inject(method = "extract", at = @At("HEAD"), require = 0)
    private void ip_syncSettingsBeforeExtract(
        DeltaTracker deltaTracker, Camera camera, float partialTick, CallbackInfo ci
    ) {
        IrisViewPipelines.syncExtractorBeforeExtract((LevelExtractor) (Object) this);
    }

    @Inject(method = "allChanged", at = @At("TAIL"), require = 0)
    private void ip_recordIrisSettingsAfterAllChanged(CallbackInfo ci) {
        IrisViewPipelines.onLevelExtractorSynced((LevelExtractor) (Object) this);
    }

    @Inject(method = "setLevel", at = @At("TAIL"), require = 0)
    private void ip_recordIrisSettingsAfterSetLevel(@Nullable ClientLevel level, CallbackInfo ci) {
        LevelExtractor self = (LevelExtractor) (Object) this;
        if (level != null) {
            IrisViewPipelines.onLevelExtractorSynced(self);
        }
        else {
            IrisViewPipelines.onLevelExtractorCleared(self);
        }
    }
}
