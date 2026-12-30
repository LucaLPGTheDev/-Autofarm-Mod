package dev.lucalpg.autofarm;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/** Controller-only client. It broadcasts requests; it never runs worker actions locally. */
public final class AutoFarmClient implements ClientModInitializer {
    private static KeyBinding openMenuKey;

    @Override
    public void onInitializeClient() {
        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autofarm.open_menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_SHIFT,
                KeyBinding.Category.create(Identifier.of("autofarm"))
        ));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenuKey.wasPressed()) {
                if (client.currentScreen instanceof AutoFarmScreen) client.setScreen(null);
                else client.setScreen(new AutoFarmScreen());
            }
        });
    }

    static boolean broadcast(String action, String target) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.getNetworkHandler() == null) return false;
        String command = switch (action) {
            case "pk", "kk" -> {
                if (!validName(target)) yield null;
                yield "!afctl " + action + " " + target;
            }
            case "mmk", "drop", "stop", "payon", "payoff" -> "!afctl " + action;
            default -> null;
        };
        if (command == null) return false;
        // A public chat packet lets modded worker clients receive the request.
        // This is not hidden from the server or other players.
        client.getNetworkHandler().sendChatMessage(command);
        client.player.sendMessage(Text.literal("Controller: sent " + command), false);
        return true;
    }

    private static boolean validName(String name) {
        return name != null && name.matches("[A-Za-z0-9_]{1,16}");
    }
}
