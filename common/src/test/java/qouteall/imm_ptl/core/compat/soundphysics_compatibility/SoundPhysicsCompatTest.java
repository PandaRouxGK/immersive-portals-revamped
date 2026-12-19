package qouteall.imm_ptl.core.compat.soundphysics_compatibility;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class SoundPhysicsCompatTest {
    @Test
    void prefersPlayerPhysicalLevelOverSwitchedFallbackLevel() {
        Object playerLevel = new Object();
        Object switchedLevel = new Object();

        assertSame(playerLevel, SoundPhysicsCompat.resolveSoundLevelObject(playerLevel, switchedLevel));
        assertSame(playerLevel, SoundPhysicsCompat.resolveSoundLevelObject(playerLevel, null));
        assertSame(switchedLevel, SoundPhysicsCompat.resolveSoundLevelObject(null, switchedLevel));
        assertNull(SoundPhysicsCompat.resolveSoundLevelObject(null, null));
        assertNull(SoundPhysicsCompat.resolveSoundLevel(null, null));
    }
}
