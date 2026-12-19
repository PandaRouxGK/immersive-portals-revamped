package qouteall.imm_ptl.core.compat.mixin.sable;

import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundStartTrackingSubLevelPacket;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import foundry.veil.api.network.handler.PacketContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A ship synced into a portal-side world is already allocated at the same plot coordinates as the real client world
 * of that dimension. When the player then enters that dimension, Sable sends its own full sync and the plot would
 * already exist. Remove the portal-side copy first so Sable's start-tracking packet recreates it cleanly.
 */
@Mixin(value = ClientboundStartTrackingSubLevelPacket.class, remap = false)
public class MixinSableStartTrackingDedupe {
    @Inject(method = "handle", at = @At("HEAD"), remap = false, require = 0)
    private void ipRemovePortalSideCopy(PacketContext context, CallbackInfo ci) {
        Level level = context.level();
        if (level == null) {
            return;
        }
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        ClientboundStartTrackingSubLevelPacket self = (ClientboundStartTrackingSubLevelPacket) (Object) this;
        int x = ChunkPos.getX(self.plotCoordinate());
        int z = ChunkPos.getZ(self.plotCoordinate());
        SubLevel existing = container.getSubLevel(x, z);
        if (existing != null) {
            container.removeSubLevel(existing, SubLevelRemovalReason.REMOVED);
        }
    }
}
