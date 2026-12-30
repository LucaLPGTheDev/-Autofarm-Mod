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
        int top = height / 2 - 122;

        playerName = new TextFieldWidget(textRenderer, center - 138, top + 28, 276, 20, Text.literal("Target"));
        playerName.setPlaceholder(Text.literal("Target / recipient username"));
        addDrawableChild(playerName);

        privateMessage = new TextFieldWidget(textRenderer, center - 138, top + 54, 276, 20, Text.literal("Message"));
        privateMessage.setPlaceholder(Text.literal("Private message"));
        addDrawableChild(privateMessage);

        addDrawableChild(ButtonWidget.builder(Text.literal("Send private message"), button -> {
            String target = playerName.getText().trim();
            String message = privateMessage.getText();
            if (validName(target) && !message.isBlank() && message.length() <= 256) {
                AutoFarmClient.sendPrivateMessage(target, message);
                status = "Private message sent to " + target;
                privateMessage.setText("");
            } else {
                status = "Enter a valid target and message (max 256 chars)";
            }
        }).dimensions(center - 138, top + 80, 276, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("PK · Follow"), button -> {
            String target = playerName.getText().trim();
            if (validName(target)) {
                AutoFarmClient.startPk(target);
                status = "PK follow: " + target;
            } else status = "Enter a valid Minecraft username";
        }).dimensions(center - 138, top + 106, 134, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("KK · Engage"), button -> {
            String target = playerName.getText().trim();
            if (validName(target)) {
                AutoFarmClient.startKk(target);
                status = "KK target: " + target;
            } else status = "Enter a valid Minecraft username";
        }).dimensions(center + 4, top + 106, 134, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("MMK / AFK"), button -> {
            AutoFarmClient.startMmk();
            status = "MMK / AFK enabled";
        }).dimensions(center - 138, top + 132, 134, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Drop armor"), button -> {
            AutoFarmClient.dropOwnArmor();
            status = "Dropped your equipped armor";
        }).dimensions(center + 4, top + 132, 134, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("ALL-IN"), button -> {
            String target = playerName.getText().trim();
            if (validName(target)) {
                AutoFarmClient.requestAllIn(target);
                status = "Checking exact /coins balance";
            } else status = "Enter a valid recipient first";
        }).dimensions(center - 138, top + 158, 134, 20).build());

        addDrawableChild(ButtonWidget.builder(
                Text.literal("Auto-pay: " + (AutoFarmClient.isAutoPayEnabled() ? "ON" : "OFF")),
                button -> {
                    AutoFarmClient.toggleAutoPay();
                    button.setMessage(Text.literal("Auto-pay: " + (AutoFarmClient.isAutoPayEnabled() ? "ON" : "OFF")));
                    status = "Auto-pay setting updated";
                }
        ).dimensions(center + 4, top + 158, 134, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Stop all modes"), button -> {
            AutoFarmClient.stopModes();
            status = "All movement modes stopped";
        }).dimensions(center - 138, top + 184, 276, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Close"), button -> close())
                .dimensions(center - 48, top + 210, 96, 20).build());
    }

    private static boolean validName(String name) {
        return name != null && name.matches("[A-Za-z0-9_]{1,16}");
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        // Avoid Screen.renderBackground: on 1.21.11 it requests a blur pass,
        // which can conflict with other screen/render mixins and crash the client.
        context.fill(0, 0, width, height, 0xC0101520);
        int center = width / 2;
        int top = height / 2 - 122;

        context.fill(center - 154, top - 12, center + 154, top + 242, 0xF0141B2A);
        context.fill(center - 154, top - 12, center + 154, top - 9, 0xFF53C7B5);
        context.drawCenteredTextWithShadow(textRenderer, title, center, top - 4, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer,
                "MODE  " + AutoFarmClient.getMode() + "     •     AUTO-PAY  " + (AutoFarmClient.isAutoPayEnabled() ? "ON" : "OFF"),
                center, top + 12, 0xFF9FC7E8);

        super.render(context, mouseX, mouseY, delta);

        context.drawCenteredTextWithShadow(textRenderer, status, center, top + 232, 0xFFE7F0F7);
        context.drawCenteredTextWithShadow(textRenderer,
                "Buttons send directly; server-side commands are still visible to the server.",
                center, top + 246, 0xFF9AA9BA);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
