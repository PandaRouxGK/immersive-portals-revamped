package qouteall.imm_ptl.core.render.portalview;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ObliqueProjectionTest {
    private static Matrix4f reversedZPerspective(float fovDeg, float aspect, float zNear, float zFar, boolean zZeroToOne) {
        // Matches MC 26.2 Projection.getMatrix(): near and far are swapped so zNear -> 1.0, zFar -> 0.0 (or -1.0)
        return new Matrix4f().setPerspective((float) Math.toRadians(fovDeg), aspect, zFar, zNear, zZeroToOne);
    }

    private static float projectNdcZ(Matrix4f projection, float x, float y, float z) {
        Vector4f clip = projection.transform(new Vector4f(x, y, z, 1.0f));
        return clip.z / clip.w;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void normalObliquePlaneMapsPlaneToNearAndKeepsBehindSide(boolean zZeroToOne) {
        Matrix4f proj = reversedZPerspective(70.0f, 16.0f / 9.0f, 0.05f, 256.0f, zZeroToOne);
        float zFarNdc = zZeroToOne ? 0.0f : -1.0f;

        // Plane at z = -5 facing -Z (normal = (0, 0, -1), d = -5 => kept side is z <= -5)
        float a = 0.0f, b = 0.0f, c = -1.0f, d = -5.0f;
        Matrix4f oblique = ObliqueProjection.apply(proj, a, b, c, d, zZeroToOne);

        // Points ON the plane map to physical near plane z_ndc = 1.0
        assertEquals(1.0f, projectNdcZ(oblique, 0.0f, 0.0f, -5.0f), 1e-4f);
        assertEquals(1.0f, projectNdcZ(oblique, 2.0f, -1.5f, -5.0f), 1e-4f);

        // Points behind the plane (kept side, z < -5) lie strictly inside [zFarNdc, 1.0)
        float keptZ = projectNdcZ(oblique, 0.5f, 0.25f, -20.0f);
        assertTrue(keptZ >= zFarNdc && keptZ < 1.0f, "Expected kept z in [" + zFarNdc + ", 1), got " + keptZ);

        // Points in front of the plane (clipped side, -5 < z < -0.05) exceed 1.0 and get clipped
        float clippedZ = projectNdcZ(oblique, 0.0f, 0.0f, -2.0f);
        assertTrue(clippedZ > 1.0f, "Expected clipped z > 1, got " + clippedZ);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void mirroredSteepObliquePlaneUsesCorrectClipSpaceCorner(boolean zZeroToOne) {
        Matrix4f baseProj = reversedZPerspective(90.0f, 16.0f / 9.0f, 0.05f, 256.0f, zZeroToOne);
        // X-flipped projection used for mirrors in PortalViewRenderer
        Matrix4f mirrorProj = new Matrix4f().scaling(-1.0f, 1.0f, 1.0f).mul(baseProj);
        float zFarNdc = zZeroToOne ? 0.0f : -1.0f;

        // Steeply angled mirror plane in eye space (~75 degrees off-axis) passing through (0, 0, -4)
        Vector3f normal = new Vector3f(0.9659f, 0.0f, -0.2588f).normalize();
        float d = -normal.dot(new Vector3f(0.0f, 0.0f, -4.0f));

        Matrix4f oblique = ObliqueProjection.apply(mirrorProj, normal.x, normal.y, normal.z, d, zZeroToOne);

        // Points on the steep plane still map to z_ndc = 1.0
        assertEquals(1.0f, projectNdcZ(oblique, 0.0f, 0.0f, -4.0f), 1e-4f);
        // Move along tangent (normal.z, 0, -normal.x) staying on plane
        Vector3f onPlane2 = new Vector3f(0.0f, 1.0f, -4.0f).add(normal.z * 2.0f, 0.0f, -normal.x * 2.0f);
        assertEquals(1.0f, projectNdcZ(oblique, onPlane2.x, onPlane2.y, onPlane2.z), 1e-4f);

        // Kept point behind the plane (moved along +normal) MUST be strictly inside [zFarNdc, 1.0)
        // Before the clip-space covector fix, X-flip picked the opposite corner on steep mirrors,
        // causing cDotQ to shrink/flip negative and inverting or clipping the kept region.
        Vector3f keptPoint = new Vector3f(0.0f, 0.0f, -4.0f).add(new Vector3f(normal).mul(10.0f));
        float keptZ = projectNdcZ(oblique, keptPoint.x, keptPoint.y, keptPoint.z);
        assertTrue(keptZ >= zFarNdc && keptZ < 1.0f, "Expected mirrored kept z in [" + zFarNdc + ", 1), got " + keptZ);

        // Clipped point in front of the plane (moved along -normal) exceeds 1.0
        Vector3f clippedPoint = new Vector3f(0.0f, 0.0f, -4.0f).add(new Vector3f(normal).mul(-1.0f));
        float clippedZ = projectNdcZ(oblique, clippedPoint.x, clippedPoint.y, clippedPoint.z);
        assertTrue(clippedZ > 1.0f, "Expected mirrored clipped z > 1, got " + clippedZ);

        // Far-plane kept corner in eye space must map to zFarNdc (not pushed in front of far)
        Matrix4f inv = mirrorProj.invert(new Matrix4f());
        Vector4f cClip = inv.transpose(new Matrix4f()).transform(new Vector4f(normal.x, normal.y, normal.z, d));
        Vector4f farCorner = inv.transform(new Vector4f(Math.signum(cClip.x), Math.signum(cClip.y), zFarNdc, 1.0f));
        float farZ = projectNdcZ(oblique, farCorner.x / farCorner.w, farCorner.y / farCorner.w, farCorner.z / farCorner.w);
        assertEquals(zFarNdc, farZ, 1e-4f);
    }

    @Test
    void tiltedProjectionObliquePlanePreservesNearAndKeptSide() {
        Matrix4f baseProj = reversedZPerspective(70.0f, 16.0f / 9.0f, 0.05f, 256.0f, true);
        // Simulate hurt-tilt / nausea roll baked into projection
        Matrix4f tiltedProj = new Matrix4f(baseProj).rotateZ((float) Math.toRadians(35.0));

        Vector3f normal = new Vector3f(0.6f, 0.4f, -0.6928f).normalize();
        float d = -normal.dot(new Vector3f(0.0f, 0.0f, -6.0f));

        Matrix4f oblique = ObliqueProjection.apply(tiltedProj, normal.x, normal.y, normal.z, d, true);

        assertEquals(1.0f, projectNdcZ(oblique, 0.0f, 0.0f, -6.0f), 1e-4f);
        Vector3f kept = new Vector3f(0.0f, 0.0f, -6.0f).add(new Vector3f(normal).mul(8.0f));
        float keptZ = projectNdcZ(oblique, kept.x, kept.y, kept.z);
        assertTrue(keptZ >= 0.0f && keptZ < 1.0f, "Expected tilted kept z in [0, 1), got " + keptZ);
    }

    @Test
    void extractCameraRotationMatchesForwardsAndUpForNormalAndScaledViews() {
        Quaternionf expected = new Quaternionf().rotateYXZ(0.8f, -0.35f, 0.1f);
        Matrix4f view = new Matrix4f().rotation(new Quaternionf(expected).conjugate()).scale(0.25f);

        Quaternionf extracted = ObliqueProjection.extractCameraRotation(view);
        Vector3f expectedFwd = new Vector3f(0, 0, -1).rotate(expected);
        Vector3f expectedUp = new Vector3f(0, 1, 0).rotate(expected);
        Vector3f actualFwd = new Vector3f(0, 0, -1).rotate(extracted);
        Vector3f actualUp = new Vector3f(0, 1, 0).rotate(extracted);

        assertEquals(expectedFwd.x, actualFwd.x, 1e-5f);
        assertEquals(expectedFwd.y, actualFwd.y, 1e-5f);
        assertEquals(expectedFwd.z, actualFwd.z, 1e-5f);
        assertEquals(expectedUp.x, actualUp.x, 1e-5f);
        assertEquals(expectedUp.y, actualUp.y, 1e-5f);
        assertEquals(expectedUp.z, actualUp.z, 1e-5f);
    }

    @Test
    void extractCameraRotationPreservesForwardsAndUpForMirrors() {
        // Looking along -Z into an XY-plane mirror (reflection diag(1, 1, -1)):
        // Virtual camera looks along +Z with +Y up.
        Matrix4f xyMirrorView = new Matrix4f().scaling(1.0f, 1.0f, -1.0f);
        Quaternionf qXY = ObliqueProjection.extractCameraRotation(xyMirrorView);
        assertEquals(1.0f, qXY.lengthSquared(), 1e-5f);
        Vector3f fwdXY = new Vector3f(0, 0, -1).rotate(qXY);
        Vector3f upXY = new Vector3f(0, 1, 0).rotate(qXY);
        assertEquals(0.0f, fwdXY.x, 1e-5f);
        assertEquals(0.0f, fwdXY.y, 1e-5f);
        assertEquals(1.0f, fwdXY.z, 1e-5f);
        assertEquals(0.0f, upXY.x, 1e-5f);
        assertEquals(1.0f, upXY.y, 1e-5f);
        assertEquals(0.0f, upXY.z, 1e-5f);

        // General oblique 45-degree mirror combined with yaw/pitch camera view and uniform scale
        Vector3f mirrorNormal = new Vector3f(1.0f, 0.0f, 1.0f).normalize();
        // Householder reflection I - 2 n n^T
        Matrix4f reflection = new Matrix4f(
            1 - 2 * mirrorNormal.x * mirrorNormal.x, -2 * mirrorNormal.x * mirrorNormal.y, -2 * mirrorNormal.x * mirrorNormal.z, 0,
            -2 * mirrorNormal.y * mirrorNormal.x, 1 - 2 * mirrorNormal.y * mirrorNormal.y, -2 * mirrorNormal.y * mirrorNormal.z, 0,
            -2 * mirrorNormal.z * mirrorNormal.x, -2 * mirrorNormal.z * mirrorNormal.y, 1 - 2 * mirrorNormal.z * mirrorNormal.z, 0,
            0, 0, 0, 1
        );
        Matrix4f camView = new Matrix4f().rotation(new Quaternionf().rotateYXZ(0.4f, 0.25f, 0.0f).conjugate());
        Matrix4f mirroredView = new Matrix4f(camView).mul(reflection).scale(2.0f);

        assertTrue(mirroredView.determinant() < 0.0f);
        Quaternionf qOblique = ObliqueProjection.extractCameraRotation(mirroredView);
        assertEquals(1.0f, qOblique.lengthSquared(), 1e-5f);

        // Expected forwards = -normalize(row 2 of mirroredView), expected up = +normalize(row 1 of mirroredView)
        Vector3f expectedFwd = new Vector3f(-mirroredView.m02(), -mirroredView.m12(), -mirroredView.m22()).normalize();
        Vector3f expectedUp = new Vector3f(mirroredView.m01(), mirroredView.m11(), mirroredView.m21()).normalize();
        Vector3f actualFwd = new Vector3f(0, 0, -1).rotate(qOblique);
        Vector3f actualUp = new Vector3f(0, 1, 0).rotate(qOblique);

        assertEquals(expectedFwd.x, actualFwd.x, 1e-5f);
        assertEquals(expectedFwd.y, actualFwd.y, 1e-5f);
        assertEquals(expectedFwd.z, actualFwd.z, 1e-5f);
        assertEquals(expectedUp.x, actualUp.x, 1e-5f);
        assertEquals(expectedUp.y, actualUp.y, 1e-5f);
        assertEquals(expectedUp.z, actualUp.z, 1e-5f);
    }
}
