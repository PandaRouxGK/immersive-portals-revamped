package qouteall.imm_ptl.core.render.portalview;

import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortalFrustumGuardTest {

    /**
     * Mirrors {@code Frustum.offsetToFullyIncludeCameraCube} with {@code MixinFrustum_FixDeadLoop}'s
     * HEAD guard and {@code @WrapOperation} iteration cap so both normal convergence and every
     * dead-loop failure mode are verified directly.
     */
    private static final class GuardedFrustumHarness {
        final Matrix4f matrix = new Matrix4f();
        final FrustumIntersection intersection = new FrustumIntersection();
        Vector4f viewVector;
        double camX;
        double camY;
        double camZ;
        int iterationsExecuted;
        boolean abortedByHeadGuard;
        boolean abortedByLoopCap;

        GuardedFrustumHarness(Matrix4f modelView, Matrix4f projection, Vec3 camPos) {
            projection.mul(modelView, this.matrix);
            this.intersection.set(this.matrix);
            this.viewVector = this.matrix.transformTranspose(new Vector4f(0.0f, 0.0f, 1.0f, 0.0f));
            this.camX = camPos.x;
            this.camY = camPos.y;
            this.camZ = camPos.z;
        }

        void offsetToFullyIncludeCameraCube(int gridSize, boolean isometric) {
            this.iterationsExecuted = 0;
            this.abortedByHeadGuard = false;
            this.abortedByLoopCap = false;

            if (isometric) {
                this.abortedByHeadGuard = true;
                return;
            }
            if (!PortalFrustumGuard.isValidFrustumForOffset(
                this.camX, this.camY, this.camZ, this.viewVector, this.matrix, gridSize
            )) {
                this.abortedByHeadGuard = true;
                return;
            }

            double origX = this.camX;
            double origY = this.camY;
            double origZ = this.camZ;
            int iterations = 0;

            double minX = Math.floor(this.camX / gridSize) * gridSize;
            double minY = Math.floor(this.camY / gridSize) * gridSize;
            double minZ = Math.floor(this.camZ / gridSize) * gridSize;
            double maxX = Math.ceil(this.camX / gridSize) * gridSize;
            double maxY = Math.ceil(this.camY / gridSize) * gridSize;
            double maxZ = Math.ceil(this.camZ / gridSize) * gridSize;

            while (true) {
                float aMinX = (float) (minX - this.camX);
                float aMinY = (float) (minY - this.camY);
                float aMinZ = (float) (minZ - this.camZ);
                float aMaxX = (float) (maxX - this.camX);
                float aMaxY = (float) (maxY - this.camY);
                float aMaxZ = (float) (maxZ - this.camZ);

                int result;
                if (iterations >= PortalFrustumGuard.MAX_OFFSET_ITERATIONS
                    || !PortalFrustumGuard.isFiniteAab(aMinX, aMinY, aMinZ, aMaxX, aMaxY, aMaxZ)) {
                    this.camX = origX;
                    this.camY = origY;
                    this.camZ = origZ;
                    this.abortedByLoopCap = true;
                    result = FrustumIntersection.INSIDE;
                } else {
                    iterations++;
                    this.iterationsExecuted = iterations;
                    result = this.intersection.intersectAab(aMinX, aMinY, aMinZ, aMaxX, aMaxY, aMaxZ);
                }

                if (result == FrustumIntersection.INSIDE) {
                    break;
                }
                this.camX -= (double) (this.viewVector.x() * 4.0f);
                this.camY -= (double) (this.viewVector.y() * 4.0f);
                this.camZ -= (double) (this.viewVector.z() * 4.0f);
            }
        }
    }

    @Test
    void rejectsWorldLoadZeroFovAndDegenerateMatricesAndViewport() {
        // Exact MC 26.2 world-load bug: Camera.fovModifier defaults to 0 before Camera.tickFov() runs
        assertFalse(PortalFrustumGuard.isValidCameraFov(0.0f));
        assertFalse(PortalFrustumGuard.isValidCameraFov(-10.0f));
        assertFalse(PortalFrustumGuard.isValidCameraFov(180.0f));
        assertFalse(PortalFrustumGuard.isValidCameraFov(Float.NaN));
        assertFalse(PortalFrustumGuard.isValidCameraFov(Float.POSITIVE_INFINITY));
        assertTrue(PortalFrustumGuard.isValidCameraFov(70.0f));
        assertTrue(PortalFrustumGuard.isValidCameraFov(7.0f));

        // Safe cull FOV mirrors vanilla Camera.createProjectionMatrixForCulling()
        assertEquals(70.0f, PortalFrustumGuard.computeSafeCullFov(0.0f, 70.0f));
        assertEquals(70.0f, PortalFrustumGuard.computeSafeCullFov(7.0f, 70.0f));
        assertEquals(110.0f, PortalFrustumGuard.computeSafeCullFov(110.0f, 70.0f));
        assertEquals(PortalFrustumGuard.DEFAULT_FALLBACK_FOV,
            PortalFrustumGuard.computeSafeCullFov(Float.NaN, 0.0f));

        // Viewport validation
        assertFalse(PortalFrustumGuard.isValidViewport(0, 720));
        assertFalse(PortalFrustumGuard.isValidViewport(1280, 0));
        assertFalse(PortalFrustumGuard.isValidViewport(-1, 720));
        assertTrue(PortalFrustumGuard.isValidViewport(1280, 720));

        // Degenerate perspective(0, ...) produces Infinity/NaN and must fail frustum input validation
        Matrix4f identityView = new Matrix4f();
        Matrix4f zeroFovProj = new Matrix4f().perspective(0.0f, 16.0f / 9.0f, 0.05f, 1024.0f, false);
        assertFalse(PortalFrustumGuard.isValidFrustumInputs(identityView, zeroFovProj, new Vec3(10, 70, -20)));

        // Zero, singular, and NaN matrices must be rejected
        Matrix4f validProj = new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 1024.0f, false);
        assertFalse(PortalFrustumGuard.isValidFrustumInputs(new Matrix4f().zero(), validProj, Vec3.ZERO));
        Matrix4f nanMatrix = new Matrix4f().m00(Float.NaN);
        assertFalse(PortalFrustumGuard.isValidFrustumInputs(nanMatrix, validProj, Vec3.ZERO));
        assertFalse(PortalFrustumGuard.isValidFrustumInputs(identityView, validProj, new Vec3(Double.NaN, 64, 0)));
    }

    @Test
    void acceptsValidNormalMirroredAndScaledPortalMatrices() {
        Matrix4f proj = new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 1024.0f, false);
        Vec3 pos = new Vec3(-515.64, 94.71, -164.31);

        // Standard rotated camera
        Matrix4f rotatedView = new Matrix4f().rotateX(0.2f).rotateY(1.1f);
        assertTrue(PortalFrustumGuard.isValidPortalRenderMatrices(rotatedView, rotatedView, proj, proj, proj, pos));

        // Mirror portal (reflection across X => det == -1)
        Matrix4f mirroredView = new Matrix4f(rotatedView).scale(-1.0f, 1.0f, 1.0f);
        assertTrue(mirroredView.determinant() < 0.0f);
        assertTrue(PortalFrustumGuard.isValidPortalRenderMatrices(mirroredView, mirroredView, proj, proj, proj, pos));

        // Scaling portal (0.25x and 4.0x)
        Matrix4f smallView = new Matrix4f(rotatedView).scale(0.25f);
        Matrix4f largeView = new Matrix4f(rotatedView).scale(4.0f);
        assertTrue(PortalFrustumGuard.isValidFrustumInputs(smallView, proj, pos));
        assertTrue(PortalFrustumGuard.isValidFrustumInputs(largeView, proj, pos));

        // Vulkan-style zZeroToOne=true projection
        Matrix4f vkProj = new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 1024.0f, true);
        assertTrue(PortalFrustumGuard.isValidFrustumInputs(rotatedView, vkProj, pos));
    }

    @Test
    void frustumGuardConvergesNormallyForValidFrustums() {
        Matrix4f view = new Matrix4f().rotateX(0.3f).rotateY(-0.8f);
        Matrix4f proj = new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 1024.0f, false);
        GuardedFrustumHarness harness = new GuardedFrustumHarness(view, proj, new Vec3(-515.64, 94.71, -164.31));

        harness.offsetToFullyIncludeCameraCube(8, false);

        assertFalse(harness.abortedByHeadGuard);
        assertFalse(harness.abortedByLoopCap);
        assertTrue(harness.iterationsExecuted >= 1 && harness.iterationsExecuted < 16,
            "Normal 70-deg frustum should converge in a few steps, got " + harness.iterationsExecuted);
    }

    @Test
    void frustumGuardStopsDeadLoopOnDegenerateOrInvertedFrustums() {
        // 1. Zero-FOV projection (exact world-load bug): caught immediately by HEAD guard
        Matrix4f zeroFovProj = new Matrix4f().perspective(0.0f, 16.0f / 9.0f, 0.05f, 1024.0f, false);
        GuardedFrustumHarness zeroFov = new GuardedFrustumHarness(new Matrix4f(), zeroFovProj, new Vec3(1.5, 64.5, -3.5));
        zeroFov.offsetToFullyIncludeCameraCube(8, false);
        assertTrue(zeroFov.abortedByHeadGuard);
        assertEquals(0, zeroFov.iterationsExecuted);
        assertEquals(1.5, zeroFov.camX);

        // 2. Isometric view: caught immediately by HEAD guard
        Matrix4f validProj = new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 1024.0f, false);
        GuardedFrustumHarness iso = new GuardedFrustumHarness(new Matrix4f(), validProj, new Vec3(1.5, 64.5, -3.5));
        iso.offsetToFullyIncludeCameraCube(8, true);
        assertTrue(iso.abortedByHeadGuard);
        assertEquals(0, iso.iterationsExecuted);

        // 3. Inverted viewVector (finite & unit length, walks WRONG direction forever): caught by loop cap and restores cam
        GuardedFrustumHarness inverted = new GuardedFrustumHarness(new Matrix4f(), validProj, new Vec3(1.5, 64.5, -3.5));
        inverted.viewVector = new Vector4f(0.0f, 0.0f, 1.0f, 0.0f); // opposite of normal -Z forward => never encloses cube
        inverted.offsetToFullyIncludeCameraCube(8, false);
        assertFalse(inverted.abortedByHeadGuard);
        assertTrue(inverted.abortedByLoopCap);
        assertEquals(PortalFrustumGuard.MAX_OFFSET_ITERATIONS, inverted.iterationsExecuted);
        assertEquals(1.5, inverted.camX);
        assertEquals(64.5, inverted.camY);
        assertEquals(-3.5, inverted.camZ);

        // 4. Precision-stalled coordinates (1e17 where cam - 4.0 == cam): caught by loop cap and restores cam
        GuardedFrustumHarness huge = new GuardedFrustumHarness(new Matrix4f(), validProj, new Vec3(1e17, 64.5, 1e17));
        huge.offsetToFullyIncludeCameraCube(8, false);
        assertTrue(huge.abortedByLoopCap);
        assertEquals(PortalFrustumGuard.MAX_OFFSET_ITERATIONS, huge.iterationsExecuted);
        assertEquals(1e17, huge.camX);
    }

    @Test
    void frustumBytecodeAndMixinRegistrationMatchContract() throws Exception {
        ClassNode frustumNode = readClassNode("net/minecraft/client/renderer/culling/Frustum.class", 0);
        Map<String, String> fields = new HashMap<>();
        for (FieldNode f : frustumNode.fields) {
            fields.put(f.name, f.desc);
        }
        assertEquals("D", fields.get("camX"));
        assertEquals("D", fields.get("camY"));
        assertEquals("D", fields.get("camZ"));
        assertEquals("Lorg/joml/Vector4f;", fields.get("viewVector"));
        assertEquals("Lorg/joml/Matrix4f;", fields.get("matrix"));

        MethodNode offsetMethod = frustumNode.methods.stream()
            .filter(m -> m.name.equals("offsetToFullyIncludeCameraCube")
                && m.desc.equals("(I)Lnet/minecraft/client/renderer/culling/Frustum;"))
            .findFirst()
            .orElse(null);
        assertNotNull(offsetMethod, "Frustum.offsetToFullyIncludeCameraCube(int) must exist");

        boolean invokesIntersectAab = false;
        for (AbstractInsnNode insn = offsetMethod.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode mi
                && mi.owner.equals("org/joml/FrustumIntersection")
                && mi.name.equals("intersectAab")
                && mi.desc.equals("(FFFFFF)I")) {
                invokesIntersectAab = true;
                break;
            }
        }
        assertTrue(invokesIntersectAab, "Frustum.offsetToFullyIncludeCameraCube must call FrustumIntersection.intersectAab");

        // Verify MixinFrustum_FixDeadLoop avoids @Overwrite and uses @Inject + @WrapOperation
        ClassNode mixinNode = readClassNode(
            "qouteall/imm_ptl/core/mixin/client/render/MixinFrustum_FixDeadLoop.class", ClassReader.SKIP_CODE
        );
        boolean hasInject = false;
        boolean hasWrapOperation = false;
        boolean hasOverwrite = false;
        for (MethodNode m : mixinNode.methods) {
            if (m.visibleAnnotations == null) {
                continue;
            }
            for (AnnotationNode ann : m.visibleAnnotations) {
                if (ann.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;")) {
                    hasInject = true;
                } else if (ann.desc.equals("Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;")) {
                    hasWrapOperation = true;
                } else if (ann.desc.equals("Lorg/spongepowered/asm/mixin/Overwrite;")) {
                    hasOverwrite = true;
                }
            }
        }
        assertTrue(hasInject, "MixinFrustum_FixDeadLoop must have @Inject HEAD guard");
        assertTrue(hasWrapOperation, "MixinFrustum_FixDeadLoop must have @WrapOperation loop guard");
        assertFalse(hasOverwrite, "MixinFrustum_FixDeadLoop must not use @Overwrite");

        try (InputStream in = PortalFrustumGuardTest.class.getClassLoader().getResourceAsStream("imm_ptl.mixins.json")) {
            assertNotNull(in);
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(json.contains("\"client.render.MixinFrustum_FixDeadLoop\""));
        }
    }

    @Test
    void nestedPortalContentHalfSpaceAndSmartCullGuardsFilterProperly() {
        Vec3 planeOrigin = new Vec3(10.0, 64.0, 0.0);
        Vec3 contentNormal = new Vec3(0.0, 0.0, 1.0); // visible half-space is z > 0

        // Valid nested portal 15 blocks into the destination room (z in [14.999, 15.001])
        assertTrue(PortalFrustumGuard.isAabbOnContentSideOfPlane(
            8.0, 62.0, 14.999, 12.0, 67.0, 15.001, planeOrigin, contentNormal, 1e-3
        ));

        // Perpendicular nested portal touching the clip plane and extending into +Z (z in [0.0, 3.0])
        assertTrue(PortalFrustumGuard.isAabbOnContentSideOfPlane(
            14.0, 62.0, 0.0, 14.002, 67.0, 3.0, planeOrigin, contentNormal, 1e-3
        ));

        // Reverse/parallel portal coplanar with clip plane (even when wide or offset in X/Y)
        assertFalse(PortalFrustumGuard.isAabbOnContentSideOfPlane(
            2.0, 60.0, -0.0005, 18.0, 70.0, 0.0005, planeOrigin, contentNormal, 1e-3
        ));

        // Portal strictly on the camera side (between virtual camera and parent exit plane, z < 0)
        assertFalse(PortalFrustumGuard.isAabbOnContentSideOfPlane(
            8.0, 62.0, -5.001, 12.0, 67.0, -4.999, planeOrigin, contentNormal, 1e-3
        ));

        // Negative normal (-X content direction: visible half-space is x < 10)
        Vec3 negXNormal = new Vec3(-1.0, 0.0, 0.0);
        assertTrue(PortalFrustumGuard.isAabbOnContentSideOfPlane(
            -5.0, 62.0, -2.0, -4.998, 67.0, 2.0, planeOrigin, negXNormal, 1e-3
        ));
        assertFalse(PortalFrustumGuard.isAabbOnContentSideOfPlane(
            12.0, 62.0, -2.0, 12.002, 67.0, 2.0, planeOrigin, negXNormal, 1e-3
        ));

        // Cave/occlusion culling guard: allowed only at depth 1 when virtual camera is in open space
        assertTrue(PortalFrustumGuard.shouldEnablePortalSmartCull(1, true, false));
        assertFalse(PortalFrustumGuard.shouldEnablePortalSmartCull(1, false, false));
        assertFalse(PortalFrustumGuard.shouldEnablePortalSmartCull(1, true, true));
        assertFalse(PortalFrustumGuard.shouldEnablePortalSmartCull(2, true, false));
        assertFalse(PortalFrustumGuard.shouldEnablePortalSmartCull(2, true, true));
    }

    private static ClassNode readClassNode(String resourcePath, int flags) throws Exception {
        try (InputStream in = PortalFrustumGuardTest.class.getClassLoader().getResourceAsStream(resourcePath)) {
            assertNotNull(in, "Missing class resource: " + resourcePath);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, flags);
            return node;
        }
    }
}
