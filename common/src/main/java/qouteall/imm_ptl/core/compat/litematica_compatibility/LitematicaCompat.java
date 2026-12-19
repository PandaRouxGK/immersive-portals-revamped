package qouteall.imm_ptl.core.compat.litematica_compatibility;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.ClientWorldLoader;

/**
 * Runtime helpers for Litematica compatibility.
 * Uses zero compile-time Litematica types so Immersive Portals builds and runs cleanly without Litematica.
 * <p>
 * Litematica injects into {@link LevelRenderer#close()} and {@link LevelRenderer#endFrame()} assuming only
 * Minecraft's single main {@link LevelRenderer} exists. When Immersive Portals closes secondary dimension
 * renderers (e.g. during {@link ClientWorldLoader#cleanUp()} after the End exit portal or leaving a world),
 * Litematica's {@code LitematicaRenderer.onClose()} closes Minecraft's shared {@code GameRenderer.fogRenderer}
 * whenever Iris shaders are active, crashing the next frame with {@code IllegalStateException: Buffer already closed}.
 * Likewise, calling {@code endFrame()} on secondary renderers prematurely rotates the shared fog ring buffer.
 */
public final class LitematicaCompat {
    private static int secondaryCloseDepth = 0;
    private static int secondaryEndFrameDepth = 0;

    private LitematicaCompat() {}

    public static boolean beginLevelRendererClose(@Nullable LevelRenderer renderer) {
        Minecraft mc = Minecraft.getInstance();
        LevelRenderer mainRenderer = mc != null ? mc.levelRenderer : null;
        if (isSecondaryLevelRenderer(renderer, mainRenderer, ClientWorldLoader.getIsWorldSwitched())) {
            secondaryCloseDepth++;
            return true;
        }
        return false;
    }

    public static void endLevelRendererClose(boolean suppressed) {
        if (suppressed && secondaryCloseDepth > 0) {
            secondaryCloseDepth--;
        }
    }

    public static boolean shouldSuppressClose() {
        return secondaryCloseDepth > 0;
    }

    public static boolean beginLevelRendererEndFrame(@Nullable LevelRenderer renderer) {
        Minecraft mc = Minecraft.getInstance();
        LevelRenderer mainRenderer = mc != null ? mc.levelRenderer : null;
        if (isSecondaryLevelRenderer(renderer, mainRenderer, ClientWorldLoader.getIsWorldSwitched())) {
            secondaryEndFrameDepth++;
            return true;
        }
        return false;
    }

    public static void endLevelRendererEndFrame(boolean suppressed) {
        if (suppressed && secondaryEndFrameDepth > 0) {
            secondaryEndFrameDepth--;
        }
    }

    public static boolean shouldSuppressEndFrame() {
        return secondaryEndFrameDepth > 0;
    }

    static boolean isSecondaryLevelRenderer(
        @Nullable Object candidate,
        @Nullable Object mainRenderer,
        boolean worldSwitched
    ) {
        if (worldSwitched) {
            return true;
        }
        return candidate != null && mainRenderer != null && candidate != mainRenderer;
    }

    static void resetForTesting() {
        secondaryCloseDepth = 0;
        secondaryEndFrameDepth = 0;
    }

    static boolean beginSecondaryCloseForTesting(boolean secondary) {
        if (secondary) {
            secondaryCloseDepth++;
            return true;
        }
        return false;
    }

    static boolean beginSecondaryEndFrameForTesting(boolean secondary) {
        if (secondary) {
            secondaryEndFrameDepth++;
            return true;
        }
        return false;
    }
}
