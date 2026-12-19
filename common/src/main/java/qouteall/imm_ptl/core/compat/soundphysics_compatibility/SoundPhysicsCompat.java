package qouteall.imm_ptl.core.compat.soundphysics_compatibility;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * Runtime helpers for Sound Physics Remastered compatibility.
 * Uses zero compile-time Sound Physics types so Immersive Portals builds and runs cleanly without it.
 * <p>
 * Sound Physics evaluates acoustics on the async {@code Sound engine} thread by reading
 * {@code Minecraft.level}. While Immersive Portals temporarily switches {@code Minecraft.level} via
 * {@code ClientWorldLoader.withSwitchedWorld} (during portal view rendering or remote world ticking),
 * the Sound engine thread otherwise observes the secondary dimension (whose cloned level cache may
 * not yet exist, throwing {@code NullPointerException}, or whose blocks/fluids do not match the
 * player's physical dimension). Reading {@code Minecraft.player.level()} always resolves the
 * player's physical {@link ClientLevel}.
 */
public final class SoundPhysicsCompat {
    private SoundPhysicsCompat() {}

    public static @Nullable ClientLevel resolveSoundLevel(
        @Nullable Minecraft mc,
        @Nullable ClientLevel fallback
    ) {
        if (mc == null) {
            return fallback;
        }
        LocalPlayer player = mc.player;
        if (player != null && player.level() instanceof ClientLevel playerLevel) {
            return playerLevel;
        }
        return fallback;
    }

    static @Nullable Object resolveSoundLevelObject(
        @Nullable Object playerLevel,
        @Nullable Object fallbackLevel
    ) {
        return playerLevel != null ? playerLevel : fallbackLevel;
    }
}
