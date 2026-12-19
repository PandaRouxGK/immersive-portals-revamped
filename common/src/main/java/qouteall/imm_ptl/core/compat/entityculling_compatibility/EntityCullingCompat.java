package qouteall.imm_ptl.core.compat.entityculling_compatibility;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.portalview.PortalViewRenderer;

/**
 * Runtime helpers for EntityCulling compatibility.
 * EntityCulling raytraces visibility from the main player camera in the main dimension, which would
 * otherwise cull or freeze entities and block entities visible through portals or in secondary dimensions.
 */
public final class EntityCullingCompat {
    private EntityCullingCompat() {}

    public static boolean shouldBypassEntityCulling(@Nullable Entity entity) {
        if (PortalViewRenderer.isRenderingViews()
            || PortalRendering.isRendering()
            || ClientWorldLoader.getIsWorldSwitched()) {
            return true;
        }
        if (entity != null) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null && entity.level() != player.level()) {
                return true;
            }
        }
        return false;
    }

    public static boolean shouldBypassBlockEntityCulling(@Nullable BlockEntity blockEntity) {
        if (PortalViewRenderer.isRenderingViews()
            || PortalRendering.isRendering()
            || ClientWorldLoader.getIsWorldSwitched()) {
            return true;
        }
        if (blockEntity != null && blockEntity.getLevel() != null) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null && blockEntity.getLevel() != player.level()) {
                return true;
            }
        }
        return false;
    }
}
