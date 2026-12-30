package dev.lucalpg.autofarm;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public final class AutoFarmScreen extends Screen {
    private TextFieldWidget target;
    private String status = "Ready to control modded clients";

    public AutoFarmScreen() {
        super(Text.literal("AutoFarm Remote Controller"));
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int top = height / 2 - 112;
        target = new TextFieldWidget(textRenderer, cx - 138, top + 32, 276, 20, Text.literal("Player username"));
        target.setPlaceholder(Text.literal("Enter player name for PK / KK"));
        addDrawableChild(target);

        addDrawableChild(ButtonWidget.builder(Text.literal("PK · Follow + unequip at 2 blocks"), b -> {
            send("pk", target.getText().trim());
        }).dimensions(cx - 138, top + 56, 276, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("KK · Pursue + attack"), b -> {
            send("kk", target.getText().trim());
        }).dimensions(cx - 138, top + 82, 276, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("MMK / AFK"), b -> send("mmk", null))
                .dimensions(cx - 138, top + 108, 134, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Drop armor"), b -> send("drop", null))
                .dimensions(cx + 4, top + 108, 134, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Auto-pay ON"), b -> send("payon", null))
                .dimensions(cx - 138, top + 134, 134, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Auto-pay OFF"), b -> send("payoff", null))
                .dimensions(cx + 4, top + 134, 134, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Stop all modes"), b -> send("stop", null))
                .dimensions(cx - 138, top + 160, 276, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Close"), b -> close())
                .dimensions(cx - 48, top + 186, 96, 20).build());
    }

    private void send(String action, String name) {
        if ((action.equals("pk") || action.equals("kk"))
                && (name == null || !name.matches("[A-Za-z0-9_]{1,16}"))) {
            status = "Enter a valid Minecraft username";
            return;
        }
        status = AutoFarmClient.broadcast(action, name)
                ? "Request broadcast: " + action.toUpperCase()
                : "Not connected; request was not sent";
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context, mouseX, mouseY, delta);
        int cx = width / 2;
        int top = height / 2 - 112;
        context.fill(cx - 154, top - 12, cx + 154, top + 222, 0xF0141B2A);
        context.fill(cx - 154, top - 12, cx + 154, top - 9, 0xFF53C7B5);
        context.drawCenteredTextWithShadow(textRenderer, title, cx, top - 3, 0xFFFFFFFF);
        context.drawTextWithShadow(textRenderer, "Player username (used by PK and KK):", cx - 138, top + 19, 0xFFE7F0F7);
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, status, cx, top + 210, 0xFFE7F0F7);
        context.drawCenteredTextWithShadow(textRenderer,
                "Only clients with the updated worker mod respond. Requests are public chat.",
                cx, top + 224, 0xFF9AA9BA);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
