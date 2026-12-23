package qouteall.imm_ptl.core.ducks;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * Lets the portal renderer temporarily make the main camera look from the virtual camera of a portal.
 */
public interface IEPortalCamera {
    default void ip_beginPortalOverride(ClientLevel level, Vec3 pos, Quaternionf rotation, Frustum cullFrustum) {
        ip_beginPortalOverride(level, pos, rotation, cullFrustum, null);
    }

    void ip_beginPortalOverride(
        ClientLevel level,
        Vec3 pos,
        Quaternionf rotation,
        Frustum cullFrustum,
        @Nullable Matrix4f viewRotationMatrix
    );

    void ip_endPortalOverride();

    /**
     * Exposes {@code Camera.createProjectionMatrixForCulling()} so portal view culling respects
     * the active camera's actual culling projection (including asymmetric VR eye frustums).
     */
    Matrix4f ip_createProjectionMatrixForCulling();
}
