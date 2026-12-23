/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric port note: clean stub for 26.4.1. Create belt-to-belt handover through a portal
 * needs the old portal_pieces frames/lookup helpers (IPPortalShipFrames, IPPortalLookup)
 * and the old belt inventory mixin targets, which are not ported yet. Types and entry
 * points are kept so a later port can fill them in without touching callers.
 */
package qouteall.imm_ptl.core.compat.create_integration;

import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.behaviour.DirectBeltInputBehaviour;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import qouteall.imm_ptl.core.compat.portal_pieces.IPPortalFrame;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * Create belts through IP portals (stub).
 * <p>
 * Missing APIs: portal frame/lookup helpers for ship-mounted portals, and the Create
 * belt inventory hooks that hand an item to the far side at the plane.
 */
public final class IPCreatePortalBelts {
    /** How far an item drawn on a belt reaches from its position along the belt. */
    public static final float ITEM_REACH = 0.75f;

    /** Create's {@code BeltInventory.Ending.BLOCKED}, or null when the enum is absent/renamed. */
    public static final @Nullable Object ENDING_BLOCKED = findEndingBlocked();

    private IPCreatePortalBelts() {
    }

    /** Where a belt's end leads through a portal. */
    public record Exit(
        Portal portal, Level farLevel, BlockPos farPos, Direction farFacing, float nearGap, float farGap, Vec3 into,
        Vec3 nearOnPlane, Vec3 farOnPlane, @Nullable IPPortalFrame nearFrame,
        @Nullable IPPortalFrame farFrame, Matrix4d nearToFar
    ) {
    }

    /** A belt's portal exits at its start and end, as last looked up. */
    public record Ends(@Nullable Exit start, @Nullable Exit end, long checked) {
    }

    public static @Nullable Exit exit(final BeltBlockEntity controller, final boolean positive) {
        return null;
    }

    public static @Nullable DirectBeltInputBehaviour farInput(final Exit exit) {
        return null;
    }

    public static boolean isFar(final @Nullable Exit exit, final DirectBeltInputBehaviour input) {
        return false;
    }

    public static void placeAtPlane(final Exit exit, final DirectBeltInputBehaviour input) {
    }

    public static <T> T handing(final Exit exit, final Supplier<T> insertion) {
        return insertion.get();
    }

    public static @Nullable Exit handingThrough(final Level level, final Direction side) {
        return null;
    }

    public static boolean occupiedAtPlane(
        final Level level, final BlockPos pos, final Direction side, final Vec3 position
    ) {
        return false;
    }

    public static void noteClientItems(final BeltBlockEntity controller, final java.util.List<?> items) {
    }

    public static @Nullable Ends clientEnds(final BeltBlockEntity controller) {
        return null;
    }

    public static Map<BeltBlockEntity, Ends> clientBelts() {
        return new WeakHashMap<>();
    }

    public static float planePosition(final BeltBlockEntity controller, final Exit exit, final boolean atEnd) {
        return atEnd ? 1.0f : 0.0f;
    }

    private static @Nullable Object findEndingBlocked() {
        try {
            final Class<?> ending = Class.forName(
                "com.simibubi.create.content.kinetics.belt.BeltInventory$Ending"
            );
            for (final Object constant : ending.getEnumConstants()) {
                if ("BLOCKED".equals(((Enum<?>) constant).name())) {
                    return constant;
                }
            }
        } catch (Throwable ignored) {
            // Create changed the private enum; callers already treat null as "no blocked ending".
        }
        return null;
    }
}
