package qouteall.imm_ptl.core.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.LoadingIndicatorEntity;

public class LoadingIndicatorRenderer extends EntityRenderer<LoadingIndicatorEntity, LoadingIndicatorRenderer.LoadingIndicatorRenderState> {
    public LoadingIndicatorRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public LoadingIndicatorRenderState createRenderState() {
        return new LoadingIndicatorRenderState();
    }

    @Override
    public void extractRenderState(
        LoadingIndicatorEntity entity,
        LoadingIndicatorRenderState state,
        float partialTick
    ) {
        super.extractRenderState(entity, state, partialTick);
        Component text = entity.getText();
        String raw = text != null ? text.getString() : "";
        if (raw.isEmpty()) {
            state.lines = new Component[0];
        }
        else if (raw.indexOf('\n') < 0) {
            state.lines = new Component[]{text};
        }
        else {
            String[] split = raw.split("\n");
            Component[] lineComponents = new Component[split.length];
            for (int i = 0; i < split.length; i++) {
                lineComponents[i] = Component.literal(split[i]);
            }
            state.lines = lineComponents;
        }
        state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
    }

    @Override
    public void submit(
        LoadingIndicatorRenderState state,
        PoseStack poseStack,
        SubmitNodeCollector collector,
        CameraRenderState cameraState
    ) {
        super.submit(state, poseStack, collector, cameraState);
        for (int i = 0; i < state.lines.length; i++) {
            poseStack.pushPose();
            poseStack.translate(0.0, -i * 0.25 - 0.5, 0.0);
            collector.submitNameTag(
                poseStack,
                Vec3.ZERO,
                0,
                state.lines[i],
                true,
                state.lightCoords,
                cameraState
            );
            poseStack.popPose();
        }
    }

    public static class LoadingIndicatorRenderState extends EntityRenderState {
        public Component[] lines = new Component[0];
    }
}
