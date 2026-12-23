/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric 26.4.1: buffered SubmitNodeCollector adapter for per-ship clipping of custom geometry.
 */
package qouteall.imm_ptl.core.compat.sable_straddle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.List;

/**
 * SubmitNodeCollector adapter that clips geometry submitted by a Sable ship / block-entity renderer at the ship cut.
 * All non-geometry nodes (text, shadows, particles...) and model/block/item nodes are passed through to the buffered
 * vanilla collector unchanged. Custom geometry is submitted as a deferred callback whose {@code VertexConsumer} is
 * wrapped with {@link IPPlaneClippingVertexConsumer}: the plane is kept in view space and transformed into each
 * callback's local pose, so quads crossing the cut are clipped on the CPU instead of being cut by a missing shader
 * uniform. The vanilla {@code SubmitNodeStorage} already buffers every node per order; this wrapper keeps that
 * buffering and adds only the per-callback plane conversion.
 */
class IPStraddleOrderedSubmitNodeCollector implements OrderedSubmitNodeCollector {
    protected final OrderedSubmitNodeCollector delegate;
    protected final Vector3fc normalView;
    protected final Vector3fc pointView;

    IPStraddleOrderedSubmitNodeCollector(final OrderedSubmitNodeCollector delegate, final Vector3fc normalView,
                                         final Vector3fc pointView) {
        this.delegate = delegate;
        this.normalView = new Vector3f(normalView).normalize();
        this.pointView = new Vector3f(pointView);
    }

    @Override
    public void submitShadow(final PoseStack poseStack, final float radius,
                             final List<EntityRenderState.ShadowPiece> pieces) {
        delegate.submitShadow(poseStack, radius, pieces);
    }

    @Override
    public void submitNameTag(final PoseStack poseStack, final Vec3 attachment, final int light,
                              final Component name, final boolean seeThrough, final int backgroundColor,
                              final CameraRenderState camera) {
        delegate.submitNameTag(poseStack, attachment, light, name, seeThrough, backgroundColor, camera);
    }

    @Override
    public void submitText(final PoseStack poseStack, final float x, final float y,
                           final FormattedCharSequence text, final boolean dropShadow, final Font.DisplayMode mode,
                           final int light, final int color, final int backgroundColor, final int packLight) {
        delegate.submitText(poseStack, x, y, text, dropShadow, mode, light, color, backgroundColor, packLight);
    }

    @Override
    public void submitTextBackground(final PoseStack poseStack, final float x, final float y, final float width,
                                     final float height, final int color, final Font.DisplayMode mode, final int light) {
        delegate.submitTextBackground(poseStack, x, y, width, height, color, mode, light);
    }

    @Override
    public void submitFlame(final PoseStack poseStack, final EntityRenderState state, final Quaternionf rotation) {
        delegate.submitFlame(poseStack, state, rotation);
    }

    @Override
    public void submitLeash(final PoseStack poseStack, final EntityRenderState.LeashState leash) {
        delegate.submitLeash(poseStack, leash);
    }

    @Override
    public <S> void submitModel(final Model<? super S> model, final S state, final PoseStack poseStack,
                                final RenderType renderType, final int light, final int overlay, final int outline,
                                final UvMapping uvMapping, final int tint) {
        delegate.submitModel(model, state, poseStack, renderType, light, overlay, outline, uvMapping, tint);
    }

    @Override
    public <S> void submitCrumblingOverlay(final Model<? super S> model, final S state, final PoseStack poseStack,
                                           final RenderType renderType, final int light, final int overlay,
                                           final int outline, final ModelFeatureRenderer.CrumblingOverlay crumbling) {
        delegate.submitCrumblingOverlay(model, state, poseStack, renderType, light, overlay, outline, crumbling);
    }

    @Override
    public void submitMovingBlock(final PoseStack poseStack, final MovingBlockRenderState state, final int light) {
        delegate.submitMovingBlock(poseStack, state, light);
    }

    @Override
    public void submitBlockModel(final PoseStack poseStack, final RenderType renderType,
                                 final List<BlockStateModelPart> parts, final int[] tint, final int light,
                                 final int overlay, final int outline) {
        delegate.submitBlockModel(poseStack, renderType, parts, tint, light, overlay, outline);
    }

    @Override
    public void submitBreakingBlockModel(final PoseStack poseStack, final List<BlockStateModelPart> parts,
                                         final int progress, final boolean isBlockEntity) {
        delegate.submitBreakingBlockModel(poseStack, parts, progress, isBlockEntity);
    }

    @Override
    public void submitShapeOutline(final PoseStack poseStack, final VoxelShape shape, final RenderType renderType,
                                   final int light, final float lineWidth, final boolean throughWalls) {
        delegate.submitShapeOutline(poseStack, shape, renderType, light, lineWidth, throughWalls);
    }

    @Override
    public void submitItem(final PoseStack poseStack, final ItemDisplayContext context, final int light,
                           final int overlay, final int outline, final int[] tint, final ItemQuads quads,
                           final ItemStackRenderState.FoilType foilType) {
        delegate.submitItem(poseStack, context, light, overlay, outline, tint, quads, foilType);
    }

    @Override
    public void submitCustomGeometry(final PoseStack poseStack, final RenderType renderType,
                                     final SubmitNodeCollector.CustomGeometryRenderer renderer) {
        delegate.submitCustomGeometry(poseStack, renderType, (pose, consumer) -> {
            final Matrix4f inverse = new Matrix4f(pose.pose()).invert();
            final Vector3f localNormal = inverse.transformDirection(new Vector3f(normalView));
            final Vector3f localPoint = inverse.transformPosition(new Vector3f(pointView));
            if (localNormal.lengthSquared() < 1.0e-12f) {
                return;
            }
            renderer.render(pose, new IPPlaneClippingVertexConsumer(
                consumer, localNormal, localPoint, 4, renderType.format()
            ));
        });
    }

    @Override
    public void submitQuadParticleGroup(final QuadParticleRenderState particleGroup) {
        delegate.submitQuadParticleGroup(particleGroup);
    }

    @Override
    public void submitGizmoPrimitives(final DrawableGizmoPrimitives.Group group, final CameraRenderState camera,
                                      final boolean throughWalls) {
        delegate.submitGizmoPrimitives(group, camera, throughWalls);
    }

}

/** Public SubmitNodeCollector entry point of the per-ship buffered clipping adapter. */
final class IPStraddleSubmitNodeCollector extends IPStraddleOrderedSubmitNodeCollector implements SubmitNodeCollector {
    private final SubmitNodeCollector submitDelegate;

    private IPStraddleSubmitNodeCollector(final SubmitNodeCollector delegate, final Vector3fc normalView,
                                          final Vector3fc pointView) {
        super(delegate, normalView, pointView);
        this.submitDelegate = delegate;
    }

    @Override
    public OrderedSubmitNodeCollector order(final int order) {
        return new IPStraddleOrderedSubmitNodeCollector(submitDelegate.order(order), normalView, pointView);
    }

    @Nullable
    static SubmitNodeCollector wrap(final SubmitNodeCollector source, final Vector3fc normalView,
                                    final Vector3fc pointView) {
        if (source == null || normalView == null || pointView == null) {
            return source;
        }
        return new IPStraddleSubmitNodeCollector(source, normalView, pointView);
    }
}
