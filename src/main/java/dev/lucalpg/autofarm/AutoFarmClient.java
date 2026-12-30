package dev.lucalpg.autofarm;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AutoFarmClient implements ClientModInitializer {
    private static final long PAYMENT_INTERVAL = 60L * 20L;
    private static final String PAYMENT_RECIPIENT = "TheLucaLPG";
    private static final Pattern EXACT_COINS = Pattern.compile(
            "(?i)You have\\s+(?:.*?\\s)?([0-9][0-9,]*)\\s+coins?\\b"
    );

    public enum Mode { IDLE, PK, MMK }

    private static KeyBinding openMenuKey;
    private static Mode mode = Mode.IDLE;
    private static boolean autoPayEnabled = true;
    private static long ticksSincePayment;
    private static String pendingAllInRecipient;

    @Override
    public void onInitializeClient() {
        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autofarm.open_menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_SHIFT,
                "category.autofarm"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> handleCoinsMessage(message));
    }

    private void onClientTick(MinecraftClient client) {
        while (openMenuKey.wasPressed()) {
            if (client.currentScreen instanceof AutoFarmScreen) {
                client.setScreen(null);
            } else {
                client.setScreen(new AutoFarmScreen());
            }
        }

        if (client.player == null || client.world == null) return;

        if (autoPayEnabled && mode != Mode.PK) {
            ticksSincePayment++;
            if (ticksSincePayment >= PAYMENT_INTERVAL) {
                client.player.networkHandler.sendChatCommand("pay " + PAYMENT_RECIPIENT + " 2");
                ticksSincePayment = 0L;
            }
        }
    }

    static Mode getMode() { return mode; }
    static boolean isAutoPayEnabled() { return autoPayEnabled; }

    static void startPk(String target) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || target == null || !target.matches("[A-Za-z0-9_]{1,16}")) return;
        mode = Mode.PK;
        pendingAllInRecipient = null;
        client.player.networkHandler.sendChatCommand("deploy");
        client.player.sendMessage(Text.literal("AutoFarm: PK mode selected for " + target + ". Deploy command sent."), false);
    }

    static void startMmk() {
        MinecraftClient client = MinecraftClient.getInstance();
        mode = Mode.MMK;
        pendingAllInRecipient = null;
        if (client.player != null) {
            client.player.networkHandler.sendChatCommand("afk");
            client.player.sendMessage(Text.literal("AutoFarm: MMK/AFK mode enabled."), false);
        }
    }

    static void stopModes() {
        mode = Mode.IDLE;
        pendingAllInRecipient = null;
    }

    static void toggleAutoPay() {
        autoPayEnabled = !autoPayEnabled;
        ticksSincePayment = 0L;
    }

    static void sendPrivateMessage(String recipient, String message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || recipient == null || !recipient.matches("[A-Za-z0-9_]{1,16}")) return;
        if (message == null || message.isBlank()) return;
        String cleanMessage = message.trim();
        if (cleanMessage.length() > 256 || cleanMessage.indexOf('\n') >= 0 || cleanMessage.indexOf('\r') >= 0) return;
        client.player.networkHandler.sendChatCommand("msg " + recipient + " " + cleanMessage);
        client.player.sendMessage(Text.literal("AutoFarm: private message sent to " + recipient + "."), false);
    }

    static void requestAllIn(String recipient) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || recipient == null || !recipient.matches("[A-Za-z0-9_]{1,16}")) return;
        pendingAllInRecipient = recipient;
        client.player.networkHandler.sendChatCommand("coins");
        client.player.sendMessage(Text.literal("AutoFarm: checking /coins. Abbreviated balances are rejected; no payment is sent unless an exact amount is shown."), false);
    }

    private void handleCoinsMessage(Text message) {
        if (pendingAllInRecipient == null) return;
        Matcher matcher = EXACT_COINS.matcher(message.getString());
        if (!matcher.find()) return;

        String amount = matcher.group(1).replace(",", "");
        String recipient = pendingAllInRecipient;
        pendingAllInRecipient = null;

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null && amount.matches("[0-9]+") && !amount.equals("0")) {
            client.player.networkHandler.sendChatCommand("pay " + recipient + " " + amount);
            client.player.sendMessage(Text.literal("AutoFarm: sent the exact displayed balance to " + recipient + "."), false);
        }
    }
}
