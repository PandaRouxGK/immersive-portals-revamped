/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1 port: documented stub.
 */
package qouteall.imm_ptl.core.compat.create_integration;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Server: a player driving a train keeps the controls while the train goes through a portal, whether they ride it or
 * stand by and drive it within reach.
 * <p>
 * Fabric 26.4.1 port: Create 6.0.10-port.1 replaced {@code ControlsServerHandler.ControlsContext} and
 * {@code ControlsServerHandler.receivedInputs} with private per-level {@code ControlsServerHandler.Session} records
 * and a private {@code SESSIONS} map, and the movement behaviour/input packet API changed with them. No
 * {@code IPCreateTrainControls*}, {@code IPControlsContextAccessor} or controls mixins are ported yet: the normal
 * Create controls stay in force, and a driver keeps holding the keys only while their level holds the active copy.
 * Every {@code IPCreateTrainControls} entry point is a no-op that keeps stock Create behaviour.
 */
public final class IPCreateTrainControls {
    private IPCreateTrainControls() {
    }

    /** {@code ControlsServerHandler.tick}, head: no-op (stock Create sessions). */
    public static void beforeTick(final LevelAccessor world) {
    }

    /** {@code ControlsMovementBehaviour.stopMoving}: stock Create stops the driver. */
    public static boolean stopsDriverOnRemoval(final AbstractContraptionEntity entity) {
        return true;
    }

    /** {@code AbstractContraptionEntity.canInteractWithBlock}: stock Create reach only. */
    public static boolean canReach(final AbstractContraptionEntity entity, final Player player, final Vec3 localPos,
                                   final double distance) {
        return false;
    }

    /** {@code ControlsInputPacket.handle}: stock Create looks up the entity in the driver's level only. */
    public static @Nullable Entity findControlledEntity(final ServerPlayer player, final int id) {
        return null;
    }

    /** {@code AbstractContraptionEntity.stopControlling}, head: stock Create behaviour. */
    public static void onStop(final CarriageContraptionEntity entity, final BlockPos controlsPos) {
    }
}
