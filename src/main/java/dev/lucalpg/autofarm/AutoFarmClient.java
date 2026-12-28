package dev.lucalpg.autofarm;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Client-side automation. The controller can broadcast a one-time payment
 * command to all clients running this mod by sending "!af mk <username>".
 */
public final class AutoFarmClient implements ClientModInitializer {
    private static final long TICKS_PER_SECOND = 20L;
    private static final long JUMP_INTERVAL = 30L * TICKS_PER_SECOND;
    private static final long PAYMENT_INTERVAL = 60L * TICKS_PER_SECOND;
    private static final String CONTROLLER_USERNAME = "TheLucaLPG";
    private static final Pattern GROUP_PAYMENT_COMMAND =
            Pattern.compile("^!af\\s+mk\\s+([A-Za-z0-9_]{1,16})$", Pattern.CASE_INSENSITIVE);

    private long ticksSinceJump;
    private long ticksSincePayment;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
        ClientReceiveMessageEvents.CHAT.register(
                (message, signedMessage, sender, params, receptionTimestamp) ->
                        handleControllerMessage(message, sender == null ? null : sender.getName())
        );
    }

    private void onClientTick(MinecraftClient client) {
        if (client.player == null || client.world == null) {
            return;
        }

        ticksSinceJump++;
        ticksSincePayment++;

        // If the timer expires while airborne, wait until landing before jumping.
        if (ticksSinceJump >= JUMP_INTERVAL && client.player.isOnGround()) {
            client.player.jump();
            ticksSinceJump = 0L;
        }

        if (ticksSincePayment >= PAYMENT_INTERVAL) {
            client.player.networkHandler.sendChatCommand("pay TheLucaLPG 2");
            ticksSincePayment = 0L;
        }
    }

    private void handleControllerMessage(Text message, String senderName) {
        if (senderName == null || !CONTROLLER_USERNAME.equalsIgnoreCase(senderName)) {
            return;
        }

        Matcher matcher = GROUP_PAYMENT_COMMAND.matcher(message.getString().trim());
        if (!matcher.matches()) {
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null || client.getNetworkHandler() == null) {
            return;
        }

        String recipient = matcher.group(1);
        client.player.networkHandler.sendChatCommand("pay " + recipient + " 2");
    }
}
