package qouteall.dimlib.config;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

public class DimLibConfigScreen extends Screen {
    private final Screen parent;

    public DimLibConfigScreen(Screen parent) {
        super(Component.translatable("dimlib.midnightconfig.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int rowY = this.height / 3;

        addRenderableWidget(
            CycleButton.onOffBuilder(DimLibConfig.suppressExperimentalWarning)
                .withTooltip(value -> Tooltip.create(
                    Component.translatable("dimlib.midnightconfig.suppressExperimentalWarning.tooltip")
                ))
                .create(
                    centerX - 150, rowY, 300, 20,
                    Component.translatable("dimlib.midnightconfig.suppressExperimentalWarning"),
                    (button, value) -> DimLibConfig.suppressExperimentalWarning = value
                )
        );

        addRenderableWidget(
            Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(centerX - 100, rowY + 32, 200, 20)
                .build()
        );
    }

    @Override
    public void onClose() {
        DimLibConfig.save();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }
}
