package dev.lucalpg.autofarm;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;

/**
 * Client-side automation requested for the AutoFarm mod.
 *
 * Timers advance only while the player is in a loaded world.
 */
public final class AutoFarmClient implements ClientModInitializer {
    private static final long TICKS_PER_SECOND = 20L;
    private static final long JUMP_INTERVAL = 30L * TICKS_PER_SECOND;
    private static final long PAYMENT_INTERVAL = 60L * TICKS_PER_SECOND;

    private long ticksSinceJump;
    private long ticksSincePayment;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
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
}
