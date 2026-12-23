package qouteall.imm_ptl.core.compat.fwa_compatibility;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FancyWorldAnimationsCompatTest {
    @ParameterizedTest
    @CsvSource({
        "false, false, false, true,  true,  false",
        "false, false, true,  true,  true,  false",
        "false, false, true,  true,  false, true",
        "false, false, false, true,  false, true",
        "true,  false, false, true,  true,  true",
        "false, true,  false, true,  true,  true",
        "false, false, false, false, false, false",
        "false, false, true,  false, false, true"
    })
    void suppressesDuringPortalViewsAndCrossDimensionSwitchesOnly(
        boolean renderingViews,
        boolean portalRendering,
        boolean worldSwitched,
        boolean hasPlayer,
        boolean sameAsPlayerLevel,
        boolean expectedSuppress
    ) {
        assertEquals(
            expectedSuppress,
            FancyWorldAnimationsCompat.shouldSuppress(
                renderingViews, portalRendering, worldSwitched, hasPlayer, sameAsPlayerLevel
            )
        );
    }

    @Test
    void clearsAnimationsExactlyOnceOnDimensionChangeAndResetsOnDisconnect() {
        FancyWorldAnimationsCompat.LevelTracker tracker = new FancyWorldAnimationsCompat.LevelTracker();
        Object overworld = new Object();
        Object nether = new Object();
        int[] clears = {0};

        // Initial world join records level without clearing
        assertFalse(FancyWorldAnimationsCompat.syncActiveLevel(overworld, tracker, () -> clears[0]++));
        assertEquals(0, clears[0]);

        // Same level does nothing
        assertFalse(FancyWorldAnimationsCompat.syncActiveLevel(overworld, tracker, () -> clears[0]++));
        assertEquals(0, clears[0]);

        // Seamless portal transition Overworld -> Nether clears once
        assertTrue(FancyWorldAnimationsCompat.syncActiveLevel(nether, tracker, () -> clears[0]++));
        assertEquals(1, clears[0]);
        assertFalse(FancyWorldAnimationsCompat.syncActiveLevel(nether, tracker, () -> clears[0]++));
        assertEquals(1, clears[0]);

        // Seamless return Nether -> Overworld clears once
        assertTrue(FancyWorldAnimationsCompat.syncActiveLevel(overworld, tracker, () -> clears[0]++));
        assertEquals(2, clears[0]);

        // Disconnect resets tracker so next world join does not redundantly clear
        assertFalse(FancyWorldAnimationsCompat.syncActiveLevel(null, tracker, () -> clears[0]++));
        assertFalse(FancyWorldAnimationsCompat.syncActiveLevel(overworld, tracker, () -> clears[0]++));
        assertEquals(2, clears[0]);
    }
}
