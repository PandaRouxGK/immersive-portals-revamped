package qouteall.imm_ptl.core.compat.litematica_compatibility;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LitematicaCompatTest {
    @AfterEach
    void tearDown() {
        LitematicaCompat.resetForTesting();
    }

    @Test
    void identifiesSecondaryRenderersWithoutSuppressingMainRenderer() {
        Object mainRenderer = new Object();
        Object secondaryRenderer = new Object();

        // Main renderer outside world switch: NOT suppressed (game shutdown / normal endFrame still runs)
        assertFalse(LitematicaCompat.isSecondaryLevelRenderer(mainRenderer, mainRenderer, false));
        // Secondary renderer: suppressed!
        assertTrue(LitematicaCompat.isSecondaryLevelRenderer(secondaryRenderer, mainRenderer, false));
        // Any renderer during temporary world switch: suppressed!
        assertTrue(LitematicaCompat.isSecondaryLevelRenderer(mainRenderer, mainRenderer, true));
        assertTrue(LitematicaCompat.isSecondaryLevelRenderer(secondaryRenderer, mainRenderer, true));
        // Null main renderer (e.g. shutdown edge): not suppressed unless worldSwitched
        assertFalse(LitematicaCompat.isSecondaryLevelRenderer(secondaryRenderer, null, false));
        assertFalse(LitematicaCompat.isSecondaryLevelRenderer(null, mainRenderer, false));
    }

    @Test
    void tracksNestedCloseAndEndFrameGuardsSafely() {
        assertFalse(LitematicaCompat.shouldSuppressClose());
        assertFalse(LitematicaCompat.shouldSuppressEndFrame());

        boolean c1 = LitematicaCompat.beginSecondaryCloseForTesting(true);
        assertTrue(c1);
        assertTrue(LitematicaCompat.shouldSuppressClose());
        assertFalse(LitematicaCompat.shouldSuppressEndFrame());

        boolean c2 = LitematicaCompat.beginSecondaryCloseForTesting(true);
        assertTrue(c2);
        LitematicaCompat.endLevelRendererClose(c2);
        assertTrue(LitematicaCompat.shouldSuppressClose());
        LitematicaCompat.endLevelRendererClose(c1);
        assertFalse(LitematicaCompat.shouldSuppressClose());

        // Extra end calls never underflow
        LitematicaCompat.endLevelRendererClose(true);
        assertFalse(LitematicaCompat.shouldSuppressClose());

        boolean e1 = LitematicaCompat.beginSecondaryEndFrameForTesting(true);
        assertTrue(e1);
        assertTrue(LitematicaCompat.shouldSuppressEndFrame());
        LitematicaCompat.endLevelRendererEndFrame(e1);
        assertFalse(LitematicaCompat.shouldSuppressEndFrame());
    }
}
