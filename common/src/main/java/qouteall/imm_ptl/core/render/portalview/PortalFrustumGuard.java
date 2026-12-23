package qouteall.imm_ptl.core.render.portalview;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * Pure validation and safety-guard helpers preventing degenerate camera/projection matrices
 * from reaching {@code Frustum.offsetToFullyIncludeCameraCube} and causing an infinite loop.
 * <p>
 * In MC 26.2, {@code Camera.fovModifier} and {@code Camera.oldFovModifier} default to {@code 0.0f}
 * until {@code Camera.tickFov()} runs, so on initial world-load frame(s) {@code camera.isInitialized()}
 * can be {@code true} while {@code camera.getFov() == 0.0f}. Vanilla's
 * {@code Camera.createProjectionMatrixForCulling()} avoids {@code perspective(0, ...)} via
 * {@code Math.max(fov, options.fov)}, whereas passing {@code 0} (or any non-finite/degenerate
 * viewport, FOV, or matrix) produces {@code Infinity}/{@code NaN} frustum planes that make
 * {@code Frustum.offsetToFullyIncludeCameraCube} loop forever.
 */
public final class PortalFrustumGuard {
    public static final int MAX_OFFSET_ITERATIONS = 64;
    public static final float MIN_VALID_FOV = 0.5f;
    public static final float MAX_VALID_FOV = 179.5f;
    public static final float DEFAULT_FALLBACK_FOV = 70.0f;
    public static final float MIN_VALID_DETERMINANT = 1e-12f;
    public static final float MIN_VIEW_VECTOR_LEN_SQ = 1e-10f;

    private PortalFrustumGuard() {
    }

    public static boolean isFiniteVec3(Vec3 v) {
        return v != null
            && Double.isFinite(v.x)
            && Double.isFinite(v.y)
            && Double.isFinite(v.z);
    }

    public static boolean isValidViewport(int width, int height) {
        return width > 0 && height > 0;
    }

    public static boolean isValidCameraFov(float fov) {
        return Float.isFinite(fov) && fov >= MIN_VALID_FOV && fov <= MAX_VALID_FOV;
    }

    /**
     * Mirrors vanilla {@code Camera.createProjectionMatrixForCulling()} by using at least the
     * configured options FOV so narrow temporary FOVs (e.g. initial FOV ramp or Spyglass zoom)
     * never collapse the culling frustum, clamped to a strictly valid perspective range.
     */
    public static float computeSafeCullFov(float cameraFov, float optionsFov) {
        float best = Float.NaN;
        if (isValidCameraFov(cameraFov)) {
            best = cameraFov;
        }
        if (isValidCameraFov(optionsFov)) {
            best = Float.isFinite(best) ? Math.max(best, optionsFov) : optionsFov;
        }
        if (!Float.isFinite(best)) {
            return DEFAULT_FALLBACK_FOV;
        }
        return Math.clamp(best, MIN_VALID_FOV, MAX_VALID_FOV);
    }

    public static boolean isFiniteMatrix(Matrix4fc m) {
        return m != null
            && Float.isFinite(m.m00()) && Float.isFinite(m.m01()) && Float.isFinite(m.m02()) && Float.isFinite(m.m03())
            && Float.isFinite(m.m10()) && Float.isFinite(m.m11()) && Float.isFinite(m.m12()) && Float.isFinite(m.m13())
            && Float.isFinite(m.m20()) && Float.isFinite(m.m21()) && Float.isFinite(m.m22()) && Float.isFinite(m.m23())
            && Float.isFinite(m.m30()) && Float.isFinite(m.m31()) && Float.isFinite(m.m32()) && Float.isFinite(m.m33());
    }

    public static boolean isInvertibleFiniteMatrix(Matrix4fc m) {
        if (!isFiniteMatrix(m)) {
            return false;
        }
        float det = m.determinant();
        return Float.isFinite(det) && Math.abs(det) >= MIN_VALID_DETERMINANT;
    }

    public static boolean isValidViewVector(Vector4fc viewVector) {
        if (viewVector == null) {
            return false;
        }
        float x = viewVector.x();
        float y = viewVector.y();
        float z = viewVector.z();
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) {
            return false;
        }
        float lenSq = x * x + y * y + z * z;
        return Float.isFinite(lenSq) && lenSq >= MIN_VIEW_VECTOR_LEN_SQ;
    }

    public static boolean isValidFrustumForOffset(
        double camX, double camY, double camZ,
        Vector4fc viewVector, Matrix4fc frustumMatrix, int gridSize
    ) {
        return gridSize > 0
            && Double.isFinite(camX)
            && Double.isFinite(camY)
            && Double.isFinite(camZ)
            && isValidViewVector(viewVector)
            && isFiniteMatrix(frustumMatrix);
    }

    public static boolean isFiniteAab(
        float minX, float minY, float minZ, float maxX, float maxY, float maxZ
    ) {
        return Float.isFinite(minX) && Float.isFinite(minY) && Float.isFinite(minZ)
            && Float.isFinite(maxX) && Float.isFinite(maxY) && Float.isFinite(maxZ);
    }

    /**
     * Validates that {@code viewMatrix}, {@code cullProjection}, and {@code cameraPos} will build
     * a finite, non-degenerate {@code Frustum} whose {@code viewVector} has non-zero finite length.
     */
    public static boolean isValidFrustumInputs(
        Matrix4fc viewMatrix, Matrix4fc cullProjection, Vec3 cameraPos
    ) {
        if (!isFiniteVec3(cameraPos)
            || !isInvertibleFiniteMatrix(viewMatrix)
            || !isInvertibleFiniteMatrix(cullProjection)) {
            return false;
        }
        Matrix4f combined = new Matrix4f(cullProjection).mul(viewMatrix);
        if (!isFiniteMatrix(combined)) {
            return false;
        }
        Vector4f viewVec = combined.transformTranspose(new Vector4f(0.0f, 0.0f, 1.0f, 0.0f));
        return isValidViewVector(viewVec);
    }

    public static boolean isValidPortalRenderMatrices(
        Matrix4fc viewB,
        Matrix4fc renderView,
        Matrix4fc obliqueProjection,
        Matrix4fc normalProjection,
        Matrix4fc cullProjection,
        Vec3 cameraPos
    ) {
        return isValidFrustumInputs(viewB, cullProjection, cameraPos)
            && isFiniteMatrix(renderView)
            && isFiniteMatrix(obliqueProjection)
            && isFiniteMatrix(normalProjection);
    }

    /**
     * Returns {@code true} iff at least one corner of the axis-aligned box lies strictly on the
     * visible (content) side of the plane passing through {@code planeOrigin} with inward unit
     * normal {@code planeNormal}: {@code max_{p in AABB} (p - planeOrigin) . planeNormal > epsilon}.
     * <p>
     * Used when collecting nested portals inside a parent portal's destination so portals wholly on
     * the camera side of or coplanar with the parent's exit clip plane (including offset/wide
     * reverse portals) are never collected or drawn in front of the parent pane.
     */
    public static boolean isAabbOnContentSideOfPlane(
        double minX, double minY, double minZ,
        double maxX, double maxY, double maxZ,
        Vec3 planeOrigin, Vec3 planeNormal, double epsilon
    ) {
        if (!isFiniteVec3(planeOrigin) || !isFiniteVec3(planeNormal)) {
            return true;
        }
        double px = planeNormal.x >= 0.0 ? maxX : minX;
        double py = planeNormal.y >= 0.0 ? maxY : minY;
        double pz = planeNormal.z >= 0.0 ? maxZ : minZ;
        double maxSignedDist = (px - planeOrigin.x) * planeNormal.x
            + (py - planeOrigin.y) * planeNormal.y
            + (pz - planeOrigin.z) * planeNormal.z;
        return Double.isFinite(maxSignedDist) && maxSignedDist > epsilon;
    }

    /**
     * Decides whether cave/occlusion culling ({@code CameraRenderState.smartCull}) is safe to enable
     * for a portal view. Always disabled for depth-2+ nested views and whenever the virtual camera
     * block is solid, because cave culling from inside terrain culls visible destination chunks and
     * causes nested portal views to flicker or show empty sky.
     */
    public static boolean shouldEnablePortalSmartCull(
        int viewDepth,
        boolean baseShouldEnable,
        boolean cameraInsideSolidBlock
    ) {
        return viewDepth == 1 && baseShouldEnable && !cameraInsideSolidBlock;
    }
}
