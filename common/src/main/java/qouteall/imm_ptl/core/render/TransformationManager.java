package qouteall.imm_ptl.core.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import qouteall.q_misc_util.Tuple;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import qouteall.imm_ptl.core.compat.GravityChangerInterface;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;
import qouteall.q_misc_util.Helper;
import qouteall.q_misc_util.my_util.DQuaternion;

/**
 * The camera rotations are applied in this order:
 * 1. portal transformation (rotation and mirror)
 * 2. animation delta
 * 3. gravity rotation
 * 4. raw camera rotation (by pitch and yaw)
 * The right side of multiplication applies first.
 * finalRot = rawCameraRotation * gravity * animationDelta * portalRot
 */
public class TransformationManager {
    
    // the animation delta gradually reduces to identity
    private static DQuaternion animationDeltaStart;
    
    private static long interpolationStartTime = 0;
    private static long interpolationEndTime = 1;
    
    public static boolean isIsometricView = false;
    public static float isometricViewLength = 50;
    
    public static DQuaternion getPlayerCameraRotation() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return DQuaternion.identity;
        }
        
        Direction gravity = GravityChangerInterface.invoker.getGravityDirection(player);
        
        return getCameraRotationWithGravity(
            gravity, player.getXRot(), player.getYRot()
        );
    }
    
    // gets rawCameraRotation * gravity
    private static DQuaternion getCameraRotationWithGravity(
        Direction gravityDirection,
        float pitch, float yaw
    ) {
        DQuaternion gravity = GravityChangerInterface.invoker.getExtraCameraRotation(gravityDirection);
        DQuaternion rawCameraRotation = DQuaternion.getCameraRotation(pitch, yaw);
        if (gravity == null) {
            return rawCameraRotation;
        }
        else {
            return rawCameraRotation.hamiltonProduct(gravity);
        }
    }
    
    @Nullable
    private static DQuaternion getCurrentAnimationDelta() {
        Double animationProgress = getAnimationProgress();
        if (animationProgress != null) {
            double progress = animationProgress;
            return DQuaternion.interpolate(
                animationDeltaStart,
                DQuaternion.identity,
                mapProgress(progress)
            );
        }
        return null;
    }
    
    private static void processTransformation(Camera camera, PoseStack matrixStack) {
        DQuaternion currentAnimationDelta = getCurrentAnimationDelta();
        if (currentAnimationDelta != null) {
            matrixStack.rotate(currentAnimationDelta.toMcQuaternion());
        }
        
        WorldRenderInfo.applyAdditionalTransformations(matrixStack);
    }
    
    public static Matrix4f processTransformation(Camera camera, Matrix4f matrix4f) {
        PoseStack poseStack = new PoseStack();
        poseStack.last().pose().set(matrix4f);
        processTransformation(camera, poseStack);
        return poseStack.last().pose();
    }
    
    public static boolean isAnimationRunning() {
        return getAnimationProgress() != null;
    }
    
    @Nullable
    public static Double getAnimationProgress() {
        if (interpolationStartTime == 0) {
            return null;
        }
        if (animationDeltaStart == null) {
            return null;
        }
        
        double progress = (RenderStates.renderStartNanoTime - interpolationStartTime) /
            ((double) interpolationEndTime - interpolationStartTime);
        
        if (progress >= 0 && progress <= 1) {
            return progress;
        }
        else {
            return null;
        }
    }
    
    public static double mapProgress(double progress) {
//        return progress;
        return Math.sin(progress * (Math.PI / 2));
//        return Math.sqrt(1 - (1 - progress) * (1 - progress));
    }
    
    // this may change player velocity, must change it back
    public static void managePlayerRotationAndChangeGravity(
        Portal portal
    ) {
        if (portal.getRotation() != null) {
            Minecraft client = Minecraft.getInstance();
            LocalPlayer player = client.player;
            
            // finalRot = rawCameraRotation * gravity * animationDelta * portalRot
            
            Direction oldGravityDir = GravityChangerInterface.invoker.getGravityDirection(player);
            
            DQuaternion oldCameraRotation = getCameraRotationWithGravity(
                oldGravityDir,
                player.getViewXRot(RenderStates.getPartialTick()), player.getViewYRot(RenderStates.getPartialTick())
            );
            DQuaternion currentAnimationDelta = getCurrentAnimationDelta();
            if (currentAnimationDelta != null) {
                oldCameraRotation = oldCameraRotation.hamiltonProduct(currentAnimationDelta);
            }
            
            DQuaternion immediateFinalRot =
                oldCameraRotation.hamiltonProduct(
                    portal.getRotation().getConjugated()
                );
            
            Direction oldBaseGravityDir = GravityChangerInterface.invoker.getBaseGravityDirection(player);
            Direction newBaseGravityDir = portal.getTeleportedGravityDirection(oldBaseGravityDir);
            
            if (newBaseGravityDir != oldBaseGravityDir) {
                GravityChangerInterface.invoker.setClientPlayerGravityDirection(
                    player, newBaseGravityDir
                );
            }
            
            // if there is some gravity effect
            // the immediate gravity direction may be different to base gravity direction
            Direction immediateNewGravityDir = GravityChangerInterface.invoker.getGravityDirection(player);
            
            // rawCameraRotation = finalRot * portalRot^-1 * animationDelta^-1 * gravity^-1
            // when getting the new pitch yaw, no need to consider portalRot and animation
            // rawCameraRotation = finalRot * gravity^-1
            
            DQuaternion newGravityRot = DQuaternion.fromNullable(
                GravityChangerInterface.invoker.getExtraCameraRotation(immediateNewGravityDir)
            );
            
            DQuaternion newRawCameraRotation = immediateFinalRot.hamiltonProduct(newGravityRot.getConjugated());
            
            // forward-vector based, so a rolled portal does not reverse the look direction (26.3 fork, Kurokekkon)
            Tuple<Double, Double> pitchYaw =
                CameraAngles.fromRotation(newRawCameraRotation, player.getYRot());
            
            float finalYaw = (float) (double) (pitchYaw.getB());
            float finalPitch = (float) (double) (pitchYaw.getA());
            
            if (finalPitch > 90) {
                finalPitch = 90 - (finalPitch - 90);
            }
            else if (finalPitch < -90) {
                finalPitch = -90 + (-90 - finalPitch);
            }
            
            player.setYRot(finalYaw);
            player.setXRot(finalPitch);
            
            player.yRotO = finalYaw;
            player.xRotO = finalPitch;
            player.yBob = finalYaw;
            player.xBob = finalPitch;
            player.yBobO = finalYaw;
            player.xBobO = finalPitch;
            
            // now we need to keep immediate final rotation unchanged, to keep teleportation seamless.
            // no need to consider portalRot for now.
            // finalRot = rawCameraRotation * gravity * animationDelta
            // animationDelta = gravity^-1 * rawCameraRotation^-1 * finalRot
            // animationDelta = (rawCameraRotation * gravity)^-1 * finalRot
            
            DQuaternion newCameraRotationWithGravity = getCameraRotationWithGravity(immediateNewGravityDir, finalPitch, finalYaw);
            
            DQuaternion newAnimationDelta = newCameraRotationWithGravity.getConjugated().hamiltonProduct(immediateFinalRot);
            
            if (newAnimationDelta.getRotatingAngleDegrees() > 0.1) {
                animationDeltaStart = newAnimationDelta;
                interpolationStartTime = RenderStates.renderStartNanoTime;
                interpolationEndTime = interpolationStartTime +
                    Helper.secondToNano(getAnimationDurationSeconds());
            }
            
            updateCamera(client);
        }
    }
    
    private static double getAnimationDurationSeconds() {
        return 1;
    }
    
    private static void updateCamera(Minecraft client) {
    }
    
    public static Matrix4f getMirrorTransformation(Vec3 normal) {
        float x = (float) normal.x;
        float y = (float) normal.y;
        float z = (float) normal.z;
//        float[] arr = new float[]{
//            1 - 2 * x * x, 0 - 2 * x * y, 0 - 2 * x * z, 0,
//            0 - 2 * y * x, 1 - 2 * y * y, 0 - 2 * y * z, 0,
//            0 - 2 * z * x, 0 - 2 * z * y, 1 - 2 * z * z, 0,
//            0, 0, 0, 1
//        };
        Matrix4f matrix = new Matrix4f();
//        matrix.set(arr);
        matrix.reflection(x, y, z, 0);
        return matrix;
    }
    
    public static final float ISOMETRIC_NEAR = -2000.0f;
    public static final float ISOMETRIC_FAR = 2000.0f;

    /**
     * Reverse-Z orthographic projection matching MC 26.2 Blaze3D's {@code Projection.getMatrix}
     * convention (far mapped to 0/-1, near mapped to +1, compatible with both OpenGL and Vulkan).
     */
    public static Matrix4f getIsometricProjection() {
        Minecraft client = Minecraft.getInstance();
        int w = client.getWindow().getWidth();
        int h = client.getWindow().getHeight();
        boolean zZeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
        return createIsometricProjection(w, h, isometricViewLength, zZeroToOne, true);
    }

    /**
     * Non-reversed orthographic projection matching vanilla {@code Camera.createProjectionMatrixForCulling()}
     * so {@code Frustum} / {@code FrustumIntersection} culls chunks cleanly against the orthographic box.
     */
    public static Matrix4f getIsometricCullingProjection() {
        Minecraft client = Minecraft.getInstance();
        int w = client.getWindow().getWidth();
        int h = client.getWindow().getHeight();
        boolean zZeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
        return createIsometricProjection(w, h, isometricViewLength, zZeroToOne, false);
    }

    public static Matrix4f createIsometricProjection(
        int width, int height, float viewLength, boolean zZeroToOne, boolean reverseZ
    ) {
        int safeW = Math.max(1, width);
        int safeH = Math.max(1, height);
        float safeLen = (Float.isFinite(viewLength) && viewLength > 0.01f) ? viewLength : 50.0f;
        float wView = (safeLen / safeH) * safeW;
        float left = -wView * 0.5f;
        float right = wView * 0.5f;
        float bottom = -safeLen * 0.5f;
        float top = safeLen * 0.5f;
        float zNearParam = reverseZ ? ISOMETRIC_FAR : ISOMETRIC_NEAR;
        float zFarParam = reverseZ ? ISOMETRIC_NEAR : ISOMETRIC_FAR;
        return new Matrix4f().setOrtho(left, right, bottom, top, zNearParam, zFarParam, zZeroToOne);
    }
    
    public static boolean isCalculatingViewBobbingOffset = false;
    
    public static class RemoteCallables {
        public static void enableIsometricView(float viewLength) {
            isometricViewLength = (Float.isFinite(viewLength) && viewLength > 0.01f) ? viewLength : 50.0f;
            isIsometricView = true;
            
            Minecraft.getInstance().smartCull = false;
        }
        
        public static void disableIsometricView() {
            isIsometricView = false;
            
            Minecraft.getInstance().smartCull = true;
        }
    }
    
    // isometric is equivalent to the camera being in infinitely far place
    public static Vec3 getIsometricAdjustedCameraPos() {
        return null;
    }
    
    public static Vec3 getIsometricAdjustedCameraPos(Camera camera) {
        return null;
    }
}
