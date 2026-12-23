package qouteall.imm_ptl.core.compat.fwa_compatibility;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.portalview.PortalViewRenderer;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Runtime helpers for Fancy World Animations ({@code fwa}) compatibility.
 * Uses zero compile-time FWA types so Immersive Portals builds and runs cleanly without it.
 * <p>
 * FWA stores all active block animations (including vertical {@code ChainAnimation} instances) in a
 * single global {@code FancyWorldAnimationsClient.animations} map keyed only by {@code BlockPos},
 * and clears that map only on Fabric's {@code ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE}.
 * With Immersive Portals, two cross-dimension hazards occur:
 * <ol>
 *   <li>Background portal dimension chunk loads and block updates run inside
 *       {@code ClientWorldLoader.withSwitchedWorld}, inserting background-dimension chains into
 *       FWA's global map.</li>
 *   <li>Seamless portal teleportation changes {@code Minecraft.level} without firing
 *       {@code AFTER_CLIENT_LEVEL_CHANGE}, leaving previous-dimension chains in the map.</li>
 * </ol>
 * When a {@code ChainAnimation} from Dimension A ticks while {@code Minecraft.level} is Dimension B
 * (where that {@code BlockPos} is solid non-chain terrain), {@code ChainAnimation.updateChainCount()}
 * calls {@code onBlockUpdate} which removes and re-adds a fresh {@code ChainAnimation(isLast=null)}
 * to the {@code ConcurrentHashMap} during {@code render()} iteration, causing a permanent 100% CPU
 * render-thread freeze.
 */
public final class FancyWorldAnimationsCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger("ImmPtlFwaCompat");

    private static final LevelTracker ACTIVE_LEVEL_TRACKER = new LevelTracker();

    private static boolean clearMethodResolved = false;
    private static Object animationsInstance = null;
    private static Method animationsClearMethod = null;

    private FancyWorldAnimationsCompat() {}

    public static boolean shouldSuppress() {
        Minecraft mc = Minecraft.getInstance();
        boolean hasPlayer = mc != null && mc.player != null;
        boolean sameAsPlayerLevel = hasPlayer && mc.level == mc.player.level();
        return shouldSuppress(
            PortalViewRenderer.isRenderingViews(),
            PortalRendering.isRendering(),
            ClientWorldLoader.getIsWorldSwitched(),
            hasPlayer,
            sameAsPlayerLevel
        );
    }

    static boolean shouldSuppress(
        boolean renderingViews,
        boolean portalRendering,
        boolean worldSwitched,
        boolean hasPlayer,
        boolean sameAsPlayerLevel
    ) {
        if (renderingViews || portalRendering) {
            return true;
        }
        if (hasPlayer) {
            return !sameAsPlayerLevel;
        }
        return worldSwitched;
    }

    /**
     * Clears FWA's global animation map when {@code Minecraft.level} changes to a different
     * {@link ClientLevel} instance (e.g. after seamless portal teleportation, which bypasses
     * {@code ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE}).
     */
    public static void syncActiveLevelIfChanged() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel currentLevel = mc != null ? mc.level : null;
        syncActiveLevel(currentLevel, ACTIVE_LEVEL_TRACKER, FancyWorldAnimationsCompat::clearFwaAnimations);
    }

    static boolean syncActiveLevel(
        @Nullable Object currentLevel,
        LevelTracker tracker,
        Runnable clearAnimations
    ) {
        if (currentLevel == null) {
            tracker.lastLevel = null;
            return false;
        }
        WeakReference<Object> prevRef = tracker.lastLevel;
        Object prev = prevRef != null ? prevRef.get() : null;
        if (prev == currentLevel) {
            return false;
        }
        tracker.lastLevel = new WeakReference<>(currentLevel);
        if (prevRef == null) {
            return false;
        }
        clearAnimations.run();
        return true;
    }

    private static void clearFwaAnimations() {
        resolveAnimationsClear();
        if (animationsInstance == null || animationsClearMethod == null) {
            return;
        }
        try {
            animationsClearMethod.invoke(animationsInstance);
        }
        catch (Throwable t) {
            LOGGER.debug("Failed to clear FancyWorldAnimationsClient.animations on dimension switch", t);
        }
    }

    private static void resolveAnimationsClear() {
        if (clearMethodResolved) {
            return;
        }
        clearMethodResolved = true;
        try {
            Class<?> clientClass = Class.forName("fr.madu59.fwa.FancyWorldAnimationsClient");
            Field animationsField = clientClass.getField("animations");
            Object instance = animationsField.get(null);
            if (instance != null) {
                animationsInstance = instance;
                animationsClearMethod = instance.getClass().getMethod("clear");
            }
        }
        catch (ClassNotFoundException ignored) {
            animationsInstance = null;
            animationsClearMethod = null;
        }
        catch (Throwable t) {
            LOGGER.debug("Could not resolve FancyWorldAnimationsClient.animations.clear()", t);
            animationsInstance = null;
            animationsClearMethod = null;
        }
    }

    static final class LevelTracker {
        volatile @Nullable WeakReference<Object> lastLevel = null;
    }
}
