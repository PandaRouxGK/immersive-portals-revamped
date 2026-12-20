package qouteall.imm_ptl.core.compat.mixin.create;

import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.CarriageEntityHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.ref.WeakReference;

/**
 * Create dismounts a player whose seat leaves the portal cutoff and teleports them to the
 * matching dimensional carriage on the other side. On a return trip the destination
 * dimensional carriage entry can be created a tick later than the cutoff change. Without a
 * target, Create still drops the player from the seat and leaves them at the portal.
 * Delay the loadout pass until a valid destination carriage exists.
 */
@Mixin(targets = "com.simibubi.create.content.trains.entity.Carriage$DimensionalCarriageEntity")
public abstract class MixinCarriageDimensionalDismount {
    @Shadow
    @Final
    private Carriage this$0;

    @Shadow
    @Final
    public WeakReference<CarriageContraptionEntity> entity;

    @Shadow
    public abstract int minAllowedLocalCoord();

    @Shadow
    public abstract int maxAllowedLocalCoord();

    @Inject(method = "updatePassengerLoadout", at = @At("HEAD"), cancellable = true)
    private void ip_waitForDimensionalTarget(CallbackInfo ci) {
        CarriageContraptionEntity front = entity == null ? null : entity.get();
        if (front == null || !(front.level() instanceof ServerLevel server) || front.getContraption() == null) {
            return;
        }
        int min = minAllowedLocalCoord();
        int max = maxAllowedLocalCoord();
        boolean playerOutside = false;
        for (Entity passenger : front.getPassengers()) {
            if (!(passenger instanceof ServerPlayer)) {
                continue;
            }
            Integer seat = front.getContraption().getSeatMapping().get(passenger.getUUID());
            if (seat == null || seat < 0 || seat >= front.getContraption().getSeats().size()) {
                continue;
            }
            if (!front.isLocalCoordWithin(front.getContraption().getSeats().get(seat), min, max)) {
                playerOutside = true;
                break;
            }
        }
        if (!playerOutside) {
            return;
        }
        for (ResourceKey<Level> dimension : this$0.getPresentDimensions()) {
            if (dimension.equals(server.dimension())) {
                continue;
            }
            Carriage.DimensionalCarriageEntity other = this$0.getDimensionalIfPresent(dimension);
            if (other == null) {
                continue;
            }
            Vec3 position = other.pivot == null ? other.positionAnchor : other.pivot.getLocation();
            ServerLevel target = server.getServer().getLevel(dimension);
            if (target != null && position != null
                && CarriageEntityHandler.isActiveChunk(target, BlockPos.containing(position))) {
                return;
            }
        }
        ci.cancel();
    }
}
