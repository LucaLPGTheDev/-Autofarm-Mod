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

public final class AutoFarmClient implements ClientModInitializer {
    private static KeyBinding openMenuKey;

    @Override
    public void onInitializeClient() {
        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autofarm.open_menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_CONTROL,
                KeyBinding.Category.create(Identifier.of("autofarm"))
        ));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenuKey.wasPressed()) {
                if (client.currentScreen instanceof AutoFarmScreen) client.setScreen(null);
                else client.setScreen(new AutoFarmScreen());
            }
        });
    }

    static boolean broadcast(String action, String value) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.getNetworkHandler() == null) return false;
        String command = switch (action) {
            case "pk", "kk" -> {
                if (!validName(value)) yield null;
                yield "!af " + action + " " + value;
            }
            case "mmk", "drop", "stop", "payon", "payoff" -> "!af " + action;
            case "st" -> {
                if (value == null || value.isBlank() || value.length() > 256
                        || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) yield null;
                yield "!af st " + encode(value.trim());
            }
            default -> null;
        };
        if (command == null || command.length() > 256) return false;
        client.getNetworkHandler().sendChatMessage(command);
        client.player.sendMessage(Text.literal("Controller: sent " + command), false);
        return true;
    }

    private static String encode(String input) {
        boolean isCommand = input.startsWith("/");
        String body = isCommand ? input.substring(1) : input;
        StringBuilder out = new StringBuilder();
        if (isCommand) out.append('/');
        boolean previousWasSpace = true;
        for (int i = 0; i < body.length(); i++) {
            char c = Character.toLowerCase(body.charAt(i));
            if (c == ' ') {
                if (!previousWasSpace && out.length() > (isCommand ? 1 : 0)) out.append('*');
                previousWasSpace = true;
            } else if (c >= 'a' && c <= 'z') {
                if (previousWasSpace && out.length() > (isCommand ? 1 : 0)
                        && out.charAt(out.length() - 1) != '*') out.append('*');
                else if (!previousWasSpace && out.length() > (isCommand ? 1 : 0)
                        && out.charAt(out.length() - 1) != '*') out.append('<');
                out.append(c - 'a' + 1);
                previousWasSpace = false;
            } else {
                if (!previousWasSpace && out.length() > (isCommand ? 1 : 0)
                        && out.charAt(out.length() - 1) != '*') out.append('<');
                out.append(c);
                previousWasSpace = false;
            }
        }
        while (out.length() > 0 && out.charAt(out.length() - 1) == '*') out.setLength(out.length() - 1);
        return out.toString();
    }

    private static boolean validName(String name) {
        return name != null && name.matches("[A-Za-z0-9_]{1,16}");
    }
}
