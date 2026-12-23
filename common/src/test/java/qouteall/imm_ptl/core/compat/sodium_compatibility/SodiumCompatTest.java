package qouteall.imm_ptl.core.compat.sodium_compatibility;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SodiumCompatTest {
    @AfterEach
    void tearDown() {
        SodiumCompat.clearForTesting();
    }

    @Test
    void skipsOnlyTheSingleRedundantReloadAfterSecondaryWorldCreation() {
        Object mainWr = new Object();
        Object secondaryWr = new Object();

        // Main world setLevel: never marked
        SodiumCompat.onSetLevel(mainWr, true, false);
        assertFalse(SodiumCompat.consumeSkipInitialReload(mainWr));

        // Secondary world creation setLevel(nonNull): marked once
        SodiumCompat.onSetLevel(secondaryWr, true, true);
        // allChanged() invoked internally during secondary creation does NOT clear the mark
        SodiumCompat.onExplicitAllChanged(secondaryWr, true);

        // First reload() (triggered by invalidateCompiledGeometry on initial extract) is skipped once
        assertTrue(SodiumCompat.consumeSkipInitialReload(secondaryWr));
        // Subsequent reloads run normally
        assertFalse(SodiumCompat.consumeSkipInitialReload(secondaryWr));
    }

    @Test
    void clearsSkipWhenExplicitAllChangedOrUnloadOccursBeforeFirstExtract() {
        Object secondaryWr = new Object();

        // Explicit allChanged() after creation finishes (e.g. shader toggle or F3+A) clears skip
        SodiumCompat.onSetLevel(secondaryWr, true, true);
        SodiumCompat.onExplicitAllChanged(secondaryWr, false);
        assertFalse(SodiumCompat.consumeSkipInitialReload(secondaryWr));

        // setLevel(null) clears skip
        SodiumCompat.onSetLevel(secondaryWr, true, true);
        SodiumCompat.onSetLevel(secondaryWr, false, false);
        assertFalse(SodiumCompat.consumeSkipInitialReload(secondaryWr));

        // Null safety
        SodiumCompat.onSetLevel(null, true, true);
        SodiumCompat.onExplicitAllChanged(null, false);
        assertFalse(SodiumCompat.consumeSkipInitialReload(null));
    }
}
