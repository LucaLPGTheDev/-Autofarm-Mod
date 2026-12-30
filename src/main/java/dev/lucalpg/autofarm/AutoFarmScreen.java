package dev.lucalpg.autofarm;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public final class AutoFarmScreen extends Screen {
    private TextFieldWidget playerName;
    private TextFieldWidget privateMessage;
    private String status = "Ready";

    public AutoFarmScreen() {
        super(Text.literal("AutoFarm Control Center"));
    }

    @Override
    protected void init() {
        int center = width / 2;
        int top = height / 2 - 112;

        playerName = new TextFieldWidget(textRenderer, center - 100, top, 200, 20, Text.literal("Player name"));
        playerName.setPlaceholder(Text.literal("Minecraft username / recipient"));
        addDrawableChild(playerName);

        privateMessage = new TextFieldWidget(textRenderer, center - 100, top + 28, 200, 20, Text.literal("Private message"));
        privateMessage.setPlaceholder(Text.literal("Message to send"));
        addDrawableChild(privateMessage);

        addDrawableChild(ButtonWidget.builder(Text.literal("Send message"), button -> {
            String target = playerName.getText().trim();
            String message = privateMessage.getText();
            if (target.matches("[A-Za-z0-9_]{1,16}") && !message.isBlank() && message.length() <= 256) {
                AutoFarmClient.sendPrivateMessage(target, message);
                status = "Sent private message to " + target;
                privateMessage.setText("");
            } else {
                status = "Enter a valid recipient and message (max 256 chars)";
            }
        }).dimensions(center - 100, top + 54, 200, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Start PK"), button -> {
            String target = playerName.getText().trim();
            if (target.matches("[A-Za-z0-9_]{1,16}")) {
                AutoFarmClient.startPk(target);
                status = "PK selected: " + target;
            } else {
                status = "Enter a valid Minecraft username";
            }
        }).dimensions(center - 100, top + 80, 96, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("MMK / AFK"), button -> {
            AutoFarmClient.startMmk();
            status = "MMK / AFK enabled";
        }).dimensions(center + 4, top + 80, 96, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("ALL-IN"), button -> {
            String target = playerName.getText().trim();
            if (target.matches("[A-Za-z0-9_]{1,16}")) {
                AutoFarmClient.requestAllIn(target);
                status = "Checking exact /coins balance";
            } else {
                status = "Enter a valid recipient first";
            }
        }).dimensions(center - 100, top + 106, 96, 20).build());

        addDrawableChild(ButtonWidget.builder(
                Text.literal("Auto-pay: " + (AutoFarmClient.isAutoPayEnabled() ? "ON" : "OFF")),
                button -> {
                    AutoFarmClient.toggleAutoPay();
                    button.setMessage(Text.literal("Auto-pay: " + (AutoFarmClient.isAutoPayEnabled() ? "ON" : "OFF")));
                    status = "Auto-pay setting updated";
                }
        ).dimensions(center + 4, top + 106, 96, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Stop modes"), button -> {
            AutoFarmClient.stopModes();
            status = "Modes stopped";
        }).dimensions(center - 100, top + 132, 200, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Close"), button -> close())
                .dimensions(center - 40, top + 158, 80, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context, mouseX, mouseY, delta);
        int center = width / 2;
        int top = height / 2 - 132;
        context.fill(center - 118, top - 8, center + 118, top + 193, 0xD91B2333);
        context.drawCenteredTextWithShadow(textRenderer, title, center, top, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer,
                "Mode: " + AutoFarmClient.getMode() + "  |  Auto-pay: " + (AutoFarmClient.isAutoPayEnabled() ? "ON" : "OFF"),
                center, top + 16, 0xFFB8D7FF);
        context.drawTextWithShadow(textRenderer, "Recipient", center - 100, top + 12, 0xFFFFFFFF);
        context.drawTextWithShadow(textRenderer, "Message", center - 100, top + 40, 0xFFFFFFFF);
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, status, center, top + 185, 0xFFE6E6E6);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
