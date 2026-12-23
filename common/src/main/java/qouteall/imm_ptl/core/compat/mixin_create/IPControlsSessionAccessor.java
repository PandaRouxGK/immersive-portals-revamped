/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 */
package qouteall.imm_ptl.core.compat.mixin_create;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads/rebinds a Create driver session ({@code ControlsServerHandler.Session}, private inner class). */
@Mixin(targets = "com.simibubi.create.content.contraptions.actors.trainControls.ControlsServerHandler$Session", remap = false)
public interface IPControlsSessionAccessor {
    @Accessor("owner")
    CarriageContraptionEntity ip_getOwner();

    @Mutable
    @Accessor("owner")
    void ip_setOwner(CarriageContraptionEntity owner);

    @Accessor("controls")
    BlockPos ip_getControls();

    @Accessor("id")
    UUID ip_getId();

    @Accessor("keys")
    Map<Integer, Long> ip_getKeys();

    @Accessor("received")
    long ip_getReceived();

    @Mutable
    @Accessor("received")
    void ip_setReceived(long received);

    @Accessor("sequence")
    long ip_getSequence();

    @Mutable
    @Accessor("sequence")
    void ip_setSequence(long sequence);
}
