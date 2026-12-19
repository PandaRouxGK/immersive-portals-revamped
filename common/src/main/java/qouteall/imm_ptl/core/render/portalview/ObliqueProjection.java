package qouteall.imm_ptl.core.render.portalview;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector4f;

/**
 * Oblique near-plane clipping (Eric Lengyel), adapted for the reversed-Z projection matrices of 26.x
 * (vanilla builds the projection with swapped near/far, so the physical near plane is at z_ndc = 1).
 * It makes the near plane of the projection coincide with an arbitrary plane, so everything between the
 * (virtual) camera and the portal plane is clipped without needing any shader support.
 */
public class ObliqueProjection {
    /**
     * @param projection the original reversed-Z perspective projection (may be X-flipped for mirrors or tilted by screen effects)
     * @param a          eye-space clip plane a*x+b*y+c*z+d >= 0 is the kept side
     * @param zZeroToOne whether the clip space z range is [0,1] (otherwise [-1,1])
     */
    public static Matrix4f apply(Matrix4fc projection, float a, float b, float c, float d, boolean zZeroToOne) {
        Matrix4f result = new Matrix4f(projection);
        float zFarNdc = zZeroToOne ? 0.0f : -1.0f;

        Matrix4f inverse = projection.invert(new Matrix4f());
        // Transform the eye-space plane covector into clip space via (P^-1)^T so the far-plane corner
        // maximizes c . q even when P is X-flipped (mirrors, m00 < 0) or rotated (hurt tilt / nausea spin).
        Vector4f clipPlane = inverse.transpose(new Matrix4f()).transform(new Vector4f(a, b, c, d));
        Vector4f q = new Vector4f(Math.signum(clipPlane.x), Math.signum(clipPlane.y), zFarNdc, 1.0f);
        inverse.transform(q);
        if (!Float.isFinite(q.w) || Math.abs(q.w) < 1e-8f) {
            return result;
        }
        float qx = q.x / q.w;
        float qy = q.y / q.w;
        float qz = q.z / q.w;

        float cDotQ = a * qx + b * qy + c * qz + d;
        float wClip = projection.m03() * qx + projection.m13() * qy + projection.m23() * qz + projection.m33();

        if (!Float.isFinite(cDotQ) || !Float.isFinite(wClip) || Math.abs(cDotQ) < 1e-8f || (wClip > 0.0f && cDotQ < 0.0f)) {
            return result;
        }

        float s = (1.0f - zFarNdc) * wClip / cDotQ;

        // new z row = w row - s * plane
        result.m02(projection.m03() - s * a);
        result.m12(projection.m13() - s * b);
        result.m22(projection.m23() - s * c);
        result.m32(projection.m33() - s * d);
        return result;
    }

    /**
     * Extracts a proper camera-to-world orientation quaternion from a view rotation matrix that may
     * contain a uniform scale and/or a mirror reflection (determinant < 0).
     * <p>
     * For mirrored views, un-flips clip/eye X before extracting the quaternion so {@code forwards} (-row 2)
     * and {@code up} (+row 1) remain exact while keeping a valid right-handed rotation.
     */
    public static Quaternionf extractCameraRotation(Matrix4fc viewMatrix) {
        if (viewMatrix.determinant() < 0.0f) {
            Matrix4f unflipped = new Matrix4f().scaling(-1.0f, 1.0f, 1.0f).mul(viewMatrix);
            return unflipped.getUnnormalizedRotation(new Quaternionf()).normalize().conjugate();
        }
        return viewMatrix.getUnnormalizedRotation(new Quaternionf()).normalize().conjugate();
    }
}
