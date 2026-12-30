package dev.lucalpg.autofarm;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public final class AutoFarmScreen extends Screen {
    private TextFieldWidget playerName;
    private String status = "Ready";

    public AutoFarmScreen() {
        super(Text.literal("AutoFarm Control Center"));
    }

    @Override
    protected void init() {
        int center = width / 2;
        int top = height / 2 - 92;

        playerName = new TextFieldWidget(textRenderer, center - 100, top, 200, 20, Text.literal("Player name"));
        playerName.setPlaceholder(Text.literal("Minecraft username"));
        addDrawableChild(playerName);

        addDrawableChild(ButtonWidget.builder(Text.literal("Start PK"), button -> {
            String target = playerName.getText().trim();
            if (target.matches("[A-Za-z0-9_]{1,16}")) {
                AutoFarmClient.startPk(target);
                status = "PK selected: " + target;
            } else {
                status = "Enter a valid Minecraft username";
            }
        }).dimensions(center - 100, top + 28, 96, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("MMK / AFK"), button -> {
            AutoFarmClient.startMmk();
            status = "MMK / AFK enabled";
        }).dimensions(center + 4, top + 28, 96, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("ALL-IN"), button -> {
            String target = playerName.getText().trim();
            if (target.matches("[A-Za-z0-9_]{1,16}")) {
                AutoFarmClient.requestAllIn(target);
                status = "Checking exact /coins balance";
            } else {
                status = "Enter a valid recipient first";
            }
        }).dimensions(center - 100, top + 54, 96, 20).build());

        addDrawableChild(ButtonWidget.builder(
                Text.literal("Auto-pay: " + (AutoFarmClient.isAutoPayEnabled() ? "ON" : "OFF")),
                button -> {
                    AutoFarmClient.toggleAutoPay();
                    button.setMessage(Text.literal("Auto-pay: " + (AutoFarmClient.isAutoPayEnabled() ? "ON" : "OFF")));
                    status = "Auto-pay setting updated";
                }
        ).dimensions(center + 4, top + 54, 96, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Stop modes"), button -> {
            AutoFarmClient.stopModes();
            status = "Modes stopped";
        }).dimensions(center - 100, top + 80, 200, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Close"), button -> close())
                .dimensions(center - 40, top + 110, 80, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context, mouseX, mouseY, delta);
        int center = width / 2;
        int top = height / 2 - 112;
        context.fill(center - 118, top - 8, center + 118, top + 145, 0xD91B2333);
        context.drawCenteredTextWithShadow(textRenderer, title, center, top, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer,
                "Mode: " + AutoFarmClient.getMode() + "  |  Auto-pay: " + (AutoFarmClient.isAutoPayEnabled() ? "ON" : "OFF"),
                center, top + 16, 0xFFB8D7FF);
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, status, center, top + 137, 0xFFE6E6E6);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
