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
            case "announce" -> {
                if (value == null || value.isBlank() || value.length() > 256
                        || value.indexOf('\\n') >= 0 || value.indexOf('\\r') >= 0) yield null;
                String encoded = java.util.Base64.getUrlEncoder().withoutPadding()
                        .encodeToString(value.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                yield "!af say " + encoded;
            }
            case "st" -> {
                if (value == null || value.isBlank() || value.length() > 256
                        || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) yield null;
                String encoded = encode(value.trim());
                if (encoded == null) yield null;
                yield "!af st " + encoded;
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
        // Cipher alphabet supports letters and spaces only; reject punctuation/digits rather than corrupting it.
        if (body.isEmpty() || !body.matches("(?i)[a-z]+(?: [a-z]+)*")) return null;
        StringBuilder out = new StringBuilder();
        if (isCommand) out.append('/');
        String[] words = body.toLowerCase(java.util.Locale.ROOT).split(" ");
        for (int w = 0; w < words.length; w++) {
            if (w > 0) out.append('*');
            for (int i = 0; i < words[w].length(); i++) {
                if (i > 0) out.append('<');
                out.append(words[w].charAt(i) - 'a' + 1);
            }
        }
        return out.toString();
    }

    private static boolean validName(String name) {
        return name != null && name.matches("[A-Za-z0-9_]{1,16}");
    }
}
