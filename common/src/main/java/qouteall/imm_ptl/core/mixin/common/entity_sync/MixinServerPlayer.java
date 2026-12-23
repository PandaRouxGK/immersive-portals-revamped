package qouteall.imm_ptl.core.mixin.common.entity_sync;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import qouteall.imm_ptl.core.ducks.IEServerPlayerEntity;

@Mixin(ServerPlayer.class)
public abstract class MixinServerPlayer extends Player implements IEServerPlayerEntity {
    @Shadow
    public ServerGamePacketListenerImpl connection;
    @Shadow
    private Vec3 enteredNetherPosition;
    
    @Shadow
    private boolean isChangingDimension;
    
    public MixinServerPlayer(Level level, GameProfile gameProfile) {
        super(level, gameProfile);
    }
    
    @Shadow protected abstract void triggerDimensionChangeTriggers(ServerLevel origin);
    
    @Override
    public void ip_stopRidingWithoutTeleportRequest() {
        // LivingEntity.stopRiding performs a dismount placement/teleport. During a portal
        // transfer that sends an obsolete source-dimension correction and breaks the
        // teleport acknowledgement sequence. Detach without that placement step.
        // (fix from the 26.3 fork by Kurokekkon)
        super.removeVehicle();
    }
    
    @Override
    public void ip_startRidingWithoutTeleportRequest(Entity newVehicle) {
        super.startRiding(newVehicle, true, false);
        // start without the teleport packet (its coordinates are the ship's plot ones), but the client still needs
        // to know the vehicle to ride it
        if (newVehicle != null && connection != null) {
            connection.send(new ClientboundSetPassengersPacket(newVehicle));
        }
    }
    
    /**
     * See {@link ServerPlayer#changeDimension(ServerLevel)}
     */
    @Override
    public void portal_worldChanged(ServerLevel fromWorld, Vec3 fromPos) {
        if (fromWorld.dimension() == Level.OVERWORLD && this.level().dimension() == Level.NETHER) {
            enteredNetherPosition = fromPos;
        }
        triggerDimensionChangeTriggers(fromWorld);
    }
}
