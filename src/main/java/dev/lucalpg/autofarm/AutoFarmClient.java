package dev.lucalpg.autofarm;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.item.Items;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AutoFarmClient implements ClientModInitializer {
    private static final long PAYMENT_INTERVAL = 60L * 20L;
    private static final String PAYMENT_RECIPIENT = "TheLucaLPG";
    private static final String CONTROLLER_USERNAME = "TheLucaLPG";
    private static final Pattern REMOTE_COMMAND = Pattern.compile(
            "(?i)^!af\\s+(pk|kk)\\s+([A-Za-z0-9_]{1,16})$|(?i)^!af\\s+(mmk|drop|stop|payon|payoff)$"
    );
    private static final Pattern REMOTE_ST = Pattern.compile("(?i)^!af\\s+st\\s+(.+)$");
    private static final Pattern PRIVATE_MESSAGE = Pattern.compile(
            "^\\s*([A-Za-z0-9_]{1,16})\\s*[➜→»]\\s*([A-Za-z0-9_]{1,16})\\s*:\\s*(.*?)\\s*$"
    );
    private static int mmkSettleTicks;
    private static String announcementText = "Waiting for Command.";
    private static int deployMenuStage = -1;
    private static int deployMenuDelay;
    private static int deployMenuWaitTicks;
    private static int deployPreviousSyncId = -1;
    private static String deployPreviousTitle = "";
    private static final Pattern EXACT_COINS = Pattern.compile(
            "(?i)You have\\s+(?:.*?\\s)?([0-9][0-9,]*)\\s+coins?\\b"
    );
    private static final int[] ARMOR_SLOT_IDS = {5, 6, 7, 8};

    public enum Mode { IDLE, PK, KK, MMK }

    private static KeyBinding openMenuKey;
    private static Mode mode = Mode.IDLE;
    private static boolean autoPayEnabled = true;
    private static long ticksSincePayment;
    private static String pendingAllInRecipient;
    private static String pkTarget;
    private static boolean armorUnequippedForTarget;
    private static int kkAttackCooldown;
    private static boolean respawnRequested;

    @Override
    public void onInitializeClient() {
        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autofarm.open_menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_CONTROL,
                KeyBinding.Category.create(Identifier.of("autofarm"))
        ));

        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            handleCoinsMessage(message);
            handlePrivateMessage(message);
            handleControllerLine(message);
        });
        ClientReceiveMessageEvents.CHAT.register((message, signedMessage, sender, params, receptionTimestamp) -> {
            // Public !af broadcasts arrive as signed player chat. Only the configured controller is trusted.
            String content = signedMessage == null ? message.getString() : signedMessage.getContent().getString();
            String senderName = sender == null ? null : sender.name();
            handleRemoteCommand(content, senderName);
        });
        ClientSendMessageEvents.ALLOW_CHAT.register(message -> !handleLocalCommand(message));
        HudRenderCallback.EVENT.register((drawContext, tickCounter) -> renderAnnouncement(drawContext));
    }

    // Some servers deliver public broadcasts as system/game messages instead of signed CHAT events.
    // Accept only lines beginning with the configured controller username.
    private void handleControllerLine(Text message) {
        String line = message.getString().trim();
        Matcher matcher = Pattern.compile("(?i)^TheLucaLPG\\s*(?::|➜|→|»)?\\s*(!af\\s+.+)$").matcher(line);
        if (matcher.matches()) {
            handleRemoteCommand(matcher.group(1), CONTROLLER_USERNAME);
        }
    }

    private void handlePrivateMessage(Text message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return;

        Matcher privateMatcher = PRIVATE_MESSAGE.matcher(message.getString().trim());
        if (!privateMatcher.matches()) return;

        String sender = privateMatcher.group(1);
        String recipient = privateMatcher.group(2);
        String body = privateMatcher.group(3).trim();

        // Only accept private messages addressed to this client and sent by the controller.
        if (!CONTROLLER_USERNAME.equalsIgnoreCase(sender)
                || !client.player.getGameProfile().name().equalsIgnoreCase(recipient)) return;

        handleRemoteCommand(body, sender);
    }

    private void handleRemoteCommand(String messageContent, String senderName) {
        if (senderName == null || !CONTROLLER_USERNAME.equalsIgnoreCase(senderName)) return;
        String rawMessage = messageContent == null ? "" : messageContent.trim();
        Matcher sayMatcher = Pattern.compile("(?i)^!af\\s+say\\s+(.+)$").matcher(rawMessage);
        if (sayMatcher.matches()) {
            String decoded;
            try {
                decoded = new String(java.util.Base64.getUrlDecoder().decode(sayMatcher.group(1).trim()),
                        java.nio.charset.StandardCharsets.UTF_8);
            } catch (IllegalArgumentException ex) {
                return;
            }
            if (!decoded.isBlank() && decoded.length() <= 256
                    && decoded.indexOf('\n') < 0 && decoded.indexOf('\r') < 0) announcementText = decoded;
            return;
        }
        if (rawMessage.matches("(?i)^!af\\s+pk\\s+[A-Za-z0-9_]{1,16}$")
                || rawMessage.matches("(?i)^!af\\s+kk\\s+[A-Za-z0-9_]{1,16}$")
                || rawMessage.matches("(?i)^!af\\s+(mmk|drop|stop|payon|payoff)$")) {
            announcementText = rawMessage;
        }
        Matcher stMatcher = REMOTE_ST.matcher(rawMessage);
        if (stMatcher.matches()) {
            executeStPayload(stMatcher.group(1));
            return;
        }
        Matcher matcher = REMOTE_COMMAND.matcher(rawMessage);
        if (!matcher.matches()) return;

        String movement = matcher.group(1);
        String target = matcher.group(2);
        String simple = matcher.group(3);
        if (movement != null) {
            if ("pk".equalsIgnoreCase(movement)) startPk(target);
            else startKk(target);
            return;
        }
        if (simple == null) return;
        switch (simple.toLowerCase()) {
            case "mmk" -> startMmk();
            case "drop" -> dropOwnArmor();
            case "stop" -> stopModes();
            case "payon" -> setAutoPay(true);
            case "payoff" -> setAutoPay(false);
            default -> { }
        }
    }

    private boolean handleLocalCommand(String message) {
        if (message == null || !message.startsWith("!af")) return false;
        String[] parts = message.trim().split("\\s+", 3);
        if (parts.length < 2) return false;

        switch (parts[1].toLowerCase()) {
            case "pk" -> {
                if (parts.length == 3 && parts[2].matches("[A-Za-z0-9_]{1,16}")) {
                    startPk(parts[2]);
                } else {
                    tell("Usage: !af pk <player>");
                }
                return true;
            }
            case "kk" -> {
                if (parts.length == 3 && parts[2].matches("[A-Za-z0-9_]{1,16}")) {
                    startKk(parts[2]);
                } else {
                    tell("Usage: !af kk <player>");
                }
                return true;
            }
            case "st" -> {
                if (parts.length == 3) executeStPayload(parts[2]);
                else tell("Usage: !af st <message-or-command>");
                return true;
            }
            case "drop" -> {
                dropOwnArmor();
                return true;
            }
            case "mmk" -> {
                startMmk();
                return true;
            }
            case "stop" -> {
                stopModes();
                tell("Modes stopped.");
                return true;
            }
            default -> { return false; }
        }
    }


    private static void executeStPayload(String payload) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.getNetworkHandler() == null || payload == null || payload.isBlank()) return;
        String decoded = decodeIfCiphered(payload.trim());
        if (decoded.isBlank() || decoded.length() > 256 || decoded.indexOf('\n') >= 0 || decoded.indexOf('\r') >= 0) return;
        if (decoded.startsWith("/")) {
            client.player.networkHandler.sendChatCommand(decoded.substring(1));
        } else {
            client.getNetworkHandler().sendChatMessage(decoded);
        }
    }

    private static String decodeIfCiphered(String payload) {
        boolean command = payload.startsWith("/");
        String encoded = command ? payload.substring(1) : payload;
        if (!encoded.matches("[0-9<*]+")) return payload;
        StringBuilder result = new StringBuilder();
        String[] words = encoded.split("\\*", -1);
        for (int w = 0; w < words.length; w++) {
            if (w > 0) result.append(' ');
            String[] letters = words[w].split("<", -1);
            for (String token : letters) {
                if (token.isEmpty()) return payload;
                try {
                    int value = Integer.parseInt(token);
                    if (value < 1 || value > 26) return payload;
                    result.append((char) ('a' + value - 1));
                } catch (NumberFormatException ex) {
                    return payload;
                }
            }
        }
        return command ? "/" + result : result.toString();
    }

    private static void renderAnnouncement(net.minecraft.client.gui.DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.options == null || client.getWindow() == null) return;
        String shown = announcementText == null || announcementText.isBlank() ? "Waiting for Command." : announcementText;
        int maxWidth = Math.min(420, client.getWindow().getScaledWidth() - 24);
        int textWidth = client.textRenderer.getWidth(shown);
        int boxWidth = Math.min(maxWidth, Math.max(180, textWidth + 24));
        int left = (client.getWindow().getScaledWidth() - boxWidth) / 2;
        int top = 12;
        context.fill(left, top, left + boxWidth, top + 30, 0xD9000000);
        context.drawCenteredTextWithShadow(client.textRenderer, Text.literal(shown), left + boxWidth / 2, top + 11, 0xFFFFFFFF);
    }

    private void onClientTick(MinecraftClient client) {
        while (openMenuKey.wasPressed()) {
            if (client.currentScreen instanceof AutoFarmScreen) {
                client.setScreen(null);
            } else {
                client.setScreen(new AutoFarmScreen());
            }
        }

        if (client.player == null || client.world == null) {
            releaseMovement(client);
            return;
        }

        // Keep the selected mode through death. Request respawn once, then restart its server command.
        if (client.player.isDead() || client.player.getHealth() <= 0.0F) {
            releaseMovement(client);
            if (!respawnRequested && client.currentScreen instanceof net.minecraft.client.gui.screen.DeathScreen) {
                respawnRequested = true;
                client.player.requestRespawn();
            }
            return;
        }
        tickDeployMenu(client);

        if (mmkSettleTicks > 0) {
            mmkSettleTicks--;
            if (mmkSettleTicks == 0) {
                tell("AFK command has had 3 seconds to complete.");
            }
        }

        if (respawnRequested) {
            respawnRequested = false;
            if (mode == Mode.MMK) {
                client.player.networkHandler.sendChatCommand("afk");
            } else if (mode == Mode.PK || mode == Mode.KK) {
                armorUnequippedForTarget = false;
                kkAttackCooldown = 0;
                beginDeploySequence(client);
            }
        }

        if ((mode == Mode.PK || mode == Mode.KK) && pkTarget != null && client.currentScreen == null) {
            if (mode == Mode.PK) tickPkMovement(client);
            else tickKkMovement(client);
        } else {
            releaseMovement(client);
        }

        if (kkAttackCooldown > 0) kkAttackCooldown--;
        if (autoPayEnabled && mode != Mode.PK && mode != Mode.KK) {
            ticksSincePayment++;
            if (ticksSincePayment >= PAYMENT_INTERVAL) {
                client.player.networkHandler.sendChatCommand("pay " + PAYMENT_RECIPIENT + " 2");
                ticksSincePayment = 0L;
            }
        }
    }

    private static void beginDeploySequence(MinecraftClient client) {
        if (client.player == null || client.player.networkHandler == null) return;
        deployMenuStage = 0;
        deployMenuDelay = 0;
        deployMenuWaitTicks = 0;
        deployPreviousSyncId = -1;
        deployPreviousTitle = "";
        client.player.networkHandler.sendChatCommand("deploy");
    }

    // Advance only after the server presents a new menu containing the exact expected item.
    // A timeout aborts rather than risking a click in an unrelated inventory.
    private static void tickDeployMenu(MinecraftClient client) {
        if (deployMenuStage < 0 || client.player == null || client.interactionManager == null) return;

        if (deployMenuDelay > 0) {
            deployMenuDelay--;
            return;
        }

        if (deployMenuStage == 3) {
            boolean menuChanged = !(client.currentScreen instanceof HandledScreen<?>);
            if (client.currentScreen instanceof HandledScreen<?> screen) {
                String title = screen.getTitle().getString();
                int syncId = client.player.currentScreenHandler.syncId;
                menuChanged = syncId != deployPreviousSyncId || !title.equals(deployPreviousTitle);
            }
            if (menuChanged) {
                deployMenuStage = -1;
                deployMenuWaitTicks = 0;
                tell("Deploy sequence confirmed. Starting " + mode + " for " + pkTarget + ".");
                return;
            }
            if (++deployMenuWaitTicks > 100) {
                abortDeploySequence("final selection was not confirmed by the server");
            }
            return;
        }

        if (!(client.currentScreen instanceof HandledScreen<?> screen)) {
            if (++deployMenuWaitTicks > 200) abortDeploySequence("deploy menu did not open");
            return;
        }

        var handler = client.player.currentScreenHandler;
        String title = screen.getTitle().getString();
        if (deployMenuStage > 0
                && handler.syncId == deployPreviousSyncId
                && title.equals(deployPreviousTitle)) {
            if (++deployMenuWaitTicks > 200) {
                abortDeploySequence("server did not advance to the next deploy menu");
            }
            return;
        }

        int slot = deployMenuStage == 0 ? 13 : 15;
        if (slot >= handler.slots.size()) {
            abortDeploySequence("deploy menu did not contain the expected slot");
            return;
        }

        var stack = handler.slots.get(slot).getStack();
        boolean expectedItem = switch (deployMenuStage) {
            case 0 -> stack.isOf(Items.NETHERITE_SWORD);
            case 1 -> stack.isOf(Items.LIME_STAINED_GLASS_PANE);
            case 2 -> stack.isOf(Items.BARRIER);
            default -> false;
        };

        if (!expectedItem) {
            if (++deployMenuWaitTicks > 200) {
                abortDeploySequence("expected " + (deployMenuStage == 0 ? "netherite sword"
                        : deployMenuStage == 1 ? "light-green glass pane" : "barrier")
                        + " was not found in slot " + slot);
            }
            return;
        }

        // Snapshot this menu before clicking. The next step cannot run until the
        // server changes the menu identity (sync id or title).
        deployPreviousSyncId = handler.syncId;
        deployPreviousTitle = title;
        deployMenuWaitTicks = 0;
        client.interactionManager.clickSlot(handler.syncId, slot, 0, SlotActionType.PICKUP, client.player);
        deployMenuStage++;
        deployMenuDelay = 2;
    }

    private static void abortDeploySequence(String reason) {
        deployMenuStage = -1;
        deployMenuWaitTicks = 0;
        releaseMovement(MinecraftClient.getInstance());
        tell("Deploy sequence stopped: " + reason + ". No target action started.");
    }

    private void tickPkMovement(MinecraftClient client) {
        PlayerEntity player = client.player;
        PlayerEntity target = client.world.getPlayers().stream()
                .filter(candidate -> candidate != player)
                .filter(candidate -> candidate.getGameProfile().name().equalsIgnoreCase(pkTarget))
                .findFirst().orElse(null);

        if (target == null) {
            releaseMovement(client);
            return;
        }

        double distanceSquared = player.squaredDistanceTo(target);
        if (distanceSquared <= 4.0) {
            releaseMovement(client);
            if (!armorUnequippedForTarget) {
                for (int slot : ARMOR_SLOT_IDS) {
                    client.interactionManager.clickSlot(
                            player.playerScreenHandler.syncId, slot, 0, SlotActionType.QUICK_MOVE, player
                    );
                }
                armorUnequippedForTarget = true;
                player.sendMessage(Text.literal("AutoFarm: within 2 blocks of " + pkTarget + "; armor moved into inventory."), false);
            }
            return;
        }

        double dx = target.getX() - player.getX();
        double dz = target.getZ() - player.getZ();
        float yaw = (float) (Math.toDegrees(Math.atan2(-dx, dz)));
        player.setYaw(yaw);
        client.options.forwardKey.setPressed(true);
        client.options.sprintKey.setPressed(true);
        client.options.jumpKey.setPressed(player.isOnGround());
    }

    private void tickKkMovement(MinecraftClient client) {
        PlayerEntity player = client.player;
        PlayerEntity target = client.world.getPlayers().stream()
                .filter(candidate -> candidate != player)
                .filter(candidate -> candidate.getGameProfile().name().equalsIgnoreCase(pkTarget))
                .findFirst().orElse(null);

        if (target == null) {
            releaseMovement(client);
            return;
        }

        double distanceSquared = player.squaredDistanceTo(target);
        double dx = target.getX() - player.getX();
        double dz = target.getZ() - player.getZ();
        player.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));

        if (distanceSquared > 3.0 * 3.0) {
            client.options.forwardKey.setPressed(true);
            client.options.sprintKey.setPressed(true);
            client.options.jumpKey.setPressed(player.isOnGround());
        } else {
            releaseMovement(client);
            if (kkAttackCooldown == 0 && client.interactionManager != null) {
                client.interactionManager.attackEntity(player, target);
                player.swingHand(Hand.MAIN_HAND);
                kkAttackCooldown = 10;
            }
        }
    }

    private static void releaseMovement(MinecraftClient client) {
        client.options.forwardKey.setPressed(false);
        client.options.sprintKey.setPressed(false);
        client.options.jumpKey.setPressed(false);
    }

    private static void tell(String message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) client.player.sendMessage(Text.literal("AutoFarm: " + message), false);
    }

    static void dropOwnArmor() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.interactionManager == null) return;
        for (int slot : ARMOR_SLOT_IDS) {
            client.interactionManager.clickSlot(
                    client.player.playerScreenHandler.syncId, slot, 1, SlotActionType.THROW, client.player
            );
        }
        tell("Dropped your equipped armor.");
    }

    static Mode getMode() { return mode; }
    static boolean isAutoPayEnabled() { return autoPayEnabled; }

    static void startPk(String target) {
        announcementText = "!af pk " + target;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || target == null || !target.matches("[A-Za-z0-9_]{1,16}")) return;
        mode = Mode.PK;
        respawnRequested = false;
        pkTarget = target;
        armorUnequippedForTarget = false;
        pendingAllInRecipient = null;
        beginDeploySequence(client);
        client.player.sendMessage(Text.literal("AutoFarm: PK target selected: " + target + ". Opening deploy menus."), false);
    }

    static void startKk(String target) {
        announcementText = "!af kk " + target;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || target == null || !target.matches("[A-Za-z0-9_]{1,16}")) return;
        mode = Mode.KK;
        respawnRequested = false;
        pkTarget = target;
        armorUnequippedForTarget = false;
        pendingAllInRecipient = null;
        kkAttackCooldown = 0;
        beginDeploySequence(client);
        client.player.sendMessage(Text.literal("AutoFarm: KK target set to " + target + ". Opening deploy menus."), false);
    }

    static void startMmk() {
        announcementText = "!af mmk";
        MinecraftClient client = MinecraftClient.getInstance();
        mode = Mode.MMK;
        mmkSettleTicks = 60;
        respawnRequested = false;
        pkTarget = null;
        kkAttackCooldown = 0;
        pendingAllInRecipient = null;
        releaseMovement(client);
        if (client.player != null) {
            client.player.networkHandler.sendChatCommand("afk");
            client.player.sendMessage(Text.literal("AutoFarm: MMK/AFK mode enabled."), false);
        }
    }

    static void stopModes() {
        announcementText = "!af stop";
        mode = Mode.IDLE;
        deployMenuStage = -1;
        respawnRequested = false;
        pkTarget = null;
        kkAttackCooldown = 0;
        pendingAllInRecipient = null;
        releaseMovement(MinecraftClient.getInstance());
    }

    static void toggleAutoPay() {
        setAutoPay(!autoPayEnabled);
    }

    private static void setAutoPay(boolean enabled) {
        autoPayEnabled = enabled;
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
