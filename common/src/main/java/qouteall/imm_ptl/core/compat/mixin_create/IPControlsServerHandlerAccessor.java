/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 */
package qouteall.imm_ptl.core.compat.mixin_create;

import com.simibubi.create.content.contraptions.actors.trainControls.ControlsServerHandler;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads Create's private per-level driver sessions map ({@code ControlsServerHandler.SESSIONS}). */
@Mixin(value = ControlsServerHandler.class, remap = false)
public interface IPControlsServerHandlerAccessor {
    @Accessor("SESSIONS")
    static Map<ServerLevel, Map<UUID, Object>> ip_getSessions() {
        throw new AssertionError();
    }
}
