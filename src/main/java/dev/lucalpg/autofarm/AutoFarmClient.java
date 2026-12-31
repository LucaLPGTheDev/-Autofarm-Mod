package dev.lucalpg.autofarm;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.item.Items;
import net.minecraft.item.AxeItem;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AutoFarmClient implements ClientModInitializer {
    private static final long PAYMENT_INTERVAL = 60L * 20L;
    private static String paymentRecipient = "TheLucaLPG";
    private static final String CONTROLLER_USERNAME = "TheLucaLPG";
    private static final Pattern COINS_CHAT_FILTER = Pattern.compile(
            "(?i)^\\s*COINS\\s*[»>]\\s*You have\\b.*\\bcoins?\\s*\\.?\\s*$"
    );
    private static final java.util.Set<String> PK_AUTHORIZED_SENDERS = java.util.Set.of(
            "feliznavided2321",
            "minuetechkids823",
            "maybeprincezam23",
            "TimothySigma545",
            "Princezamskid293",
            "maybealzheimer93"
    );
    private static final Pattern CONTROLLER_SYSTEM_CHAT_COMMAND = Pattern.compile(
            "(?i)^\\s*(?:\\[[^\\]]{1,32}\\]\\s*)?"
                    + "([A-Za-z0-9_]{1,16})"
                    + "(?:\\s*[:»>]\\s*|\\s*[➜→]\\s*)(.*)$"
    );
    private static final Pattern REMOTE_COMMAND = Pattern.compile(
            "(?i)^!af\\s+(?:(pk|kk)\\s+([A-Za-z0-9_]{1,16})|(mmk)|(switch)\\s+([A-Za-z0-9_]{1,16})|(stop))$"
    );
    private static final Pattern PRIVATE_MESSAGE = Pattern.compile(
            "^\\s*([A-Za-z0-9_]{1,16})\\s*[➜→»]\\s*([A-Za-z0-9_]{1,16})\\s*:\\s*(.*?)\\s*$"
    );
    private static int mmkSettleTicks;
    private static int deployMenuStage = -1;
    private static int deployMenuDelay;
    private static int deployMenuWaitTicks;
    private static int deployClickAttempts;
    private static int deployPreviousSyncId = -1;
    private static String deployPreviousTitle = "";
    private static final Pattern EXACT_COINS = Pattern.compile(
            "(?i)\\bYou have\\s+([0-9][0-9,]*(?:\\.[0-9])?k?)\\s+coins?\\b"
    );
    private static final int[] ARMOR_SLOT_IDS = {5, 6, 7, 8};

    public enum Mode { IDLE, PK, KK, MMK }

    private static Mode mode = Mode.IDLE;
    private static boolean autoPayEnabled = true;
    private static long ticksSincePayment;
    private static String pendingAllInRecipient;
    private static String lastAllInAmount;
    private static int allInRecheckTicks;
    private static int allInChecks;
    private static String pkTarget;
    private static boolean armorUnequippedForTarget;
    private static int kkAttackCooldown;
    private static boolean respawnRequested;
    private static int respawnDeployDelayTicks;
    private static int kkPotionStage = -1;
    private static int kkPotionWaitTicks;
    private static float kkSavedPitch;
    private static boolean kkRestorePitch;
    private static boolean kkPaymentSent;
    private static boolean kkShieldRaised;
    private static int kkPreviousSlot = -1;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
        // Keep /coins and server-formatted messages whose visible sender prefix is TheLucaLPG.
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            if (overlay) return true;
            String content = message.getString();
            if (content == null) return false;

            // Some servers deliver public player chat as server-formatted game messages
            // instead of signed CHAT events. Process commands only when the visible
            // sender prefix explicitly identifies the configured controller.
            Matcher controllerMessage = CONTROLLER_SYSTEM_CHAT_COMMAND.matcher(content);
            if (controllerMessage.matches() && isAuthorizedRemoteSender(controllerMessage.group(1))) {
                handleRemoteCommand(controllerMessage.group(2), controllerMessage.group(1));
                return true;
            }

            if (COINS_CHAT_FILTER.matcher(content).matches()) {
                handleCoinsMessage(message);
                return false;
            }
            return true;
        });

        // Signed player chat is authenticated by the actual sender profile.
        ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signedMessage, sender, params, receptionTimestamp) ->
                sender != null && isAuthorizedRemoteSender(sender.name())
        );
        ClientReceiveMessageEvents.CHAT.register((message, signedMessage, sender, params, receptionTimestamp) -> {
            if (sender == null || !isAuthorizedRemoteSender(sender.name())) return;
            String content = signedMessage == null ? message.getString() : signedMessage.getContent().getString();
            handleRemoteCommand(content, sender.name());
        });
        ClientSendMessageEvents.ALLOW_CHAT.register(message -> !handleLocalCommand(message));
    }

    private static boolean isAuthorizedRemoteSender(String senderName) {
        if (senderName == null) return false;
        if (CONTROLLER_USERNAME.equalsIgnoreCase(senderName)) return true;
        return PK_AUTHORIZED_SENDERS.stream().anyMatch(name -> name.equalsIgnoreCase(senderName));
    }

    private void handleRemoteCommand(String messageContent, String senderName) {
        if (!isAuthorizedRemoteSender(senderName)) return;
        String rawMessage = messageContent == null ? "" : messageContent.trim();
        Matcher matcher = REMOTE_COMMAND.matcher(rawMessage);
        if (!matcher.matches()) return;
        String movement = matcher.group(1);
        String target = matcher.group(2);
        if (!CONTROLLER_USERNAME.equalsIgnoreCase(senderName)
                && (!"pk".equalsIgnoreCase(movement) || target == null)) return;
        String simple = matcher.group(3);
        String switchCommand = matcher.group(4);
        String newRecipient = matcher.group(5);
        String stopCommand = matcher.group(6);
        if (movement != null) {
            if ("pk".equalsIgnoreCase(movement)) startPk(target);
            else startKk(target);
        } else if (simple != null) {
            startMmk();
        } else if (switchCommand != null) {
            setPaymentRecipient(newRecipient);
        } else if (stopCommand != null) {
            stopModes();
            tell("PK/KK stop command received; MMK is unaffected.");
        }
    }

    private boolean handleLocalCommand(String message) {
        if (message == null || !message.startsWith("!af")) return false;
        String[] parts = message.trim().split("\\s+", 3);
        if (parts.length < 2) return false;
        if (message.trim().equalsIgnoreCase("!af all in")) {
            requestAllIn("TheLucaLPG");
            return true;
        }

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
            case "lok" -> {
                if (parts.length == 3) {
                    String[] messageParts = parts[2].trim().split("\\s+", 2);
                    if (messageParts.length == 2
                            && messageParts[0].matches("[A-Za-z0-9_]{1,16}")
                            && !messageParts[1].isBlank()) {
                        sendPrivateMessage(messageParts[0], messageParts[1]);
                    } else {
                        tell("Usage: !af lok <user> <msg>");
                    }
                } else {
                    tell("Usage: !af lok <user> <msg>");
                }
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
            case "switch" -> {
                if (parts.length == 3 && parts[2].matches("[A-Za-z0-9_]{1,16}")) {
                    setPaymentRecipient(parts[2]);
                } else {
                    tell("Usage: !af switch <user>");
                }
                return true;
            }
            case "stop" -> {
                stopModes();
                tell("PK/KK stopped; MMK is unaffected.");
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

    private void onClientTick(MinecraftClient client) {
        if (client.player == null || client.world == null) {
            lowerKkShield(client);
            releaseMovement(client);
            return;
        }

        // Keep the selected mode through death. Request respawn once, then restart its server command.
        if (client.player.isDead() || client.player.getHealth() <= 0.0F) {
            lowerKkShield(client);
            releaseMovement(client);
            if (!respawnRequested && client.currentScreen instanceof net.minecraft.client.gui.screen.DeathScreen) {
                respawnRequested = true;
                respawnDeployDelayTicks = 0;
                client.player.requestRespawn();
            }
            return;
        }
        // Wait three full seconds after the player becomes alive before opening /deploy.
        // This gives the respawn screen and server-side player state time to settle.
        if (respawnRequested) {
            respawnDeployDelayTicks++;
            if (respawnDeployDelayTicks < 60) {
                releaseMovement(client);
                return;
            }
            respawnRequested = false;
            respawnDeployDelayTicks = 0;
            if (mode == Mode.MMK) {
                client.player.networkHandler.sendChatCommand("afk");
                return;
            } else if (mode == Mode.KK) {
                armorUnequippedForTarget = false;
                kkAttackCooldown = 0;
                PlayerEntity nearbyTarget = findKkTarget(client);
                if (nearbyTarget != null && client.player.squaredDistanceTo(nearbyTarget) <= 29.5 * 29.5) {
                    client.player.networkHandler.sendChatCommand(
                            "msg TheLucaLPG Target In Spawn Stopped kk and Going Back Afk"
                    );
                    startMmk();
                    return;
                } else {
                    beginDeploySequence(client);
                }
            } else if (mode == Mode.PK) {
                armorUnequippedForTarget = false;
                beginDeploySequence(client);
            }
        }

        tickDeployMenu(client);

        if (allInRecheckTicks > 0 && --allInRecheckTicks == 0
                && pendingAllInRecipient != null && client.getNetworkHandler() != null) {
            client.getNetworkHandler().sendChatCommand("coins");
        }

        if (mmkSettleTicks > 0) {
            mmkSettleTicks--;
            if (mmkSettleTicks == 0) {
                tell("AFK command has had 3 seconds to complete.");
            }
        }

        if (mode == Mode.KK && kkPotionStage >= 0) {
            tickKkPotions(client);
        } else if ((mode == Mode.PK || mode == Mode.KK) && pkTarget != null
                && (client.currentScreen == null
                || client.currentScreen instanceof net.minecraft.client.gui.screen.GameMenuScreen)) {
            if (mode == Mode.PK) tickPkMovement(client);
            else tickKkMovement(client);
        } else {
            releaseMovement(client);
        }

        if (kkAttackCooldown > 0) kkAttackCooldown--;
        if (autoPayEnabled && mode != Mode.PK && mode != Mode.KK) {
            ticksSincePayment++;
            if (ticksSincePayment >= PAYMENT_INTERVAL) {
                client.player.networkHandler.sendChatCommand("pay " + paymentRecipient + " 2");
                ticksSincePayment = 0L;
            }
        }
    }

    private static void beginDeploySequence(MinecraftClient client) {
        if (client.player == null || client.player.networkHandler == null) return;

        // After respawning, the server can leave the previous deploy GUI (often
        // the final Barrier screen) open. Close that stale container before
        // issuing /deploy so the new sequence starts from its first menu.
        if (client.currentScreen instanceof HandledScreen<?>) {
            client.setScreen(null);
        }

        deployMenuStage = 0;
        deployMenuDelay = 0;
        deployMenuWaitTicks = 0;
        deployClickAttempts = 0;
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
            boolean menuChanged = !(client.currentScreen instanceof HandledScreen<?> screen);
            int barrierSlot = -1;
            if (client.currentScreen instanceof HandledScreen<?> screen) {
                String title = screen.getTitle().getString();
                int syncId = client.player.currentScreenHandler.syncId;
                menuChanged = syncId != deployPreviousSyncId || !title.equals(deployPreviousTitle);
                // Locate the barrier by item, rather than assuming the server always
                // leaves the final button in slot 15.
                for (int i = 0; i < client.player.currentScreenHandler.slots.size(); i++) {
                    if (client.player.currentScreenHandler.slots.get(i).getStack().isOf(Items.BARRIER)) {
                        barrierSlot = i;
                        break;
                    }
                }
                // The server may keep the same menu open after accepting the final
                // button. If the barrier has disappeared, treat the selection as done.
                if (barrierSlot < 0) menuChanged = true;
            }
            if (menuChanged) {
                deployMenuStage = -1;
                deployMenuWaitTicks = 0;
                deployClickAttempts = 0;
                tell("Deploy sequence confirmed. Starting " + mode + " for " + pkTarget + ".");
                if (mode == Mode.KK) beginKkPotions(client);
                return;
            }
            // Post-sequence watchdog: every 500 ms, inspect the still-open deploy
            // menu, identify the Barrier by its actual item (not a hard-coded slot),
            // and click it again until the server closes/advances the menu.
            deployMenuWaitTicks++;
            if (deployMenuWaitTicks % 10 == 0 && barrierSlot >= 0) {
                client.interactionManager.clickSlot(
                        client.player.currentScreenHandler.syncId, barrierSlot, 0, SlotActionType.PICKUP, client.player
                );
                deployClickAttempts++;
            }
            if (deployMenuWaitTicks > 2400) {
                abortDeploySequence("deploy menu remained open; final Barrier was retried every 500 ms for 2 minutes");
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
            deployMenuWaitTicks++;
            int previousStage = deployMenuStage - 1;
            int retrySlot = previousStage == 0 ? 13 : 15;
            boolean retryItemPresent = handler.slots.size() > retrySlot
                    && switch (previousStage) {
                        case 0 -> handler.slots.get(retrySlot).getStack().isOf(Items.NETHERITE_SWORD);
                        case 1 -> handler.slots.get(retrySlot).getStack().isOf(Items.LIME_STAINED_GLASS_PANE);
                        case 2 -> handler.slots.get(retrySlot).getStack().isOf(Items.BARRIER);
                        default -> false;
                    };
            if (deployMenuWaitTicks % 10 == 0 && deployClickAttempts < 50 && retryItemPresent) {
                client.interactionManager.clickSlot(
                        handler.syncId, retrySlot, 0, SlotActionType.PICKUP, client.player
                );
                deployClickAttempts++;
            }
            if (deployMenuWaitTicks > 600) {
                abortDeploySequence("server did not advance after 50 click attempts");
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
        deployClickAttempts = 1;
        client.interactionManager.clickSlot(handler.syncId, slot, 0, SlotActionType.PICKUP, client.player);
        deployMenuStage++;
        deployMenuDelay = 2;

        // The Barrier is the final deploy-menu action. Send its click first, then
        // close the client-side handled screen immediately so a stale server GUI
        // cannot trap the player on the Barrier page after respawn.
        if (deployMenuStage == 3) {
            client.setScreen(null);
            deployMenuStage = -1;
            deployMenuWaitTicks = 0;
            deployClickAttempts = 0;
            tell("Deploy Barrier clicked; closing the menu and starting " + mode + ".");
            if (mode == Mode.KK) beginKkPotions(client);
        }
    }

    private static void abortDeploySequence(String reason) {
        deployMenuStage = -1;
        deployMenuWaitTicks = 0;
        deployClickAttempts = 0;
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
        if (distanceSquared <= 100.0) {
            releaseMovement(client);
            if (!armorUnequippedForTarget) {
                for (int slot : ARMOR_SLOT_IDS) {
                    client.interactionManager.clickSlot(
                            player.playerScreenHandler.syncId, slot, 1, SlotActionType.THROW, player
                    );
                }
                armorUnequippedForTarget = true;
                player.sendMessage(Text.literal("AutoFarm: within 10 blocks of " + pkTarget + "; armor dropped on the ground."), false);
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

    private static void beginKkPotions(MinecraftClient client) {
        if (client.player == null) return;
        kkSavedPitch = client.player.getPitch();
        kkRestorePitch = true;
        kkPotionStage = 0;
        kkPotionWaitTicks = 0;
        tell("Preparing splash potions: Fire Resistance, Speed, Strength.");
    }

    private static void tickKkPotions(MinecraftClient client) {
        if (client.player == null || client.interactionManager == null) return;
        if (kkPotionWaitTicks > 0) {
            kkPotionWaitTicks--;
            return;
        }
        if (kkPotionStage >= 3) {
            if (kkRestorePitch) client.player.setPitch(kkSavedPitch);
            kkRestorePitch = false;
            kkPotionStage = -1;
            selectKkSword(client);
            tell("Potion sequence complete. Diamond Sword selected; starting target tracking.");
            return;
        }

        String[] wanted = {"Fire Resistance", "Speed", "Strength"};
        RegistryEntry<StatusEffect>[] effects = new RegistryEntry[] {
                StatusEffects.FIRE_RESISTANCE, StatusEffects.SPEED, StatusEffects.STRENGTH
        };
        int foundSlot = -1;
        for (int slot = 0; slot < 9; slot++) {
            var stack = client.player.getInventory().getStack(slot);
            if (!stack.isOf(Items.SPLASH_POTION)) continue;
            PotionContentsComponent contents = stack.get(DataComponentTypes.POTION_CONTENTS);
            if (contents == null) continue;
            boolean matches = false;
            for (StatusEffectInstance effect : contents.getEffects()) {
                if (effect.getEffectType().equals(effects[kkPotionStage])) {
                    matches = true;
                    break;
                }
            }
            if (matches) {
                foundSlot = slot;
                break;
            }
        }
        if (foundSlot < 0) {
            tell("Missing " + wanted[kkPotionStage] + " splash potion in hotbar; skipping it.");
            kkPotionStage++;
            kkPotionWaitTicks = 2;
            return;
        }

        client.player.getInventory().setSelectedSlot(foundSlot);
        client.player.setPitch(90.0F);
        client.interactionManager.interactItem(client.player, Hand.MAIN_HAND);
        kkPotionStage++;
        kkPotionWaitTicks = 12;
    }

    private static PlayerEntity findKkTarget(MinecraftClient client) {
        if (client.player == null || client.world == null || pkTarget == null) return null;
        return client.world.getPlayers().stream()
                .filter(candidate -> candidate != client.player)
                .filter(candidate -> candidate.getGameProfile().name().equalsIgnoreCase(pkTarget))
                .filter(candidate -> client.player.squaredDistanceTo(candidate) <= 500.0 * 500.0)
                .findFirst().orElse(null);
    }

    private void tickKkMovement(MinecraftClient client) {
        PlayerEntity player = client.player;
        PlayerEntity target = findKkTarget(client);

        // Defend against nearby airborne mace users and TNT minecarts, regardless of target.
        boolean nearbyMaceThreat = client.world.getPlayers().stream()
                .filter(candidate -> candidate != player)
                .filter(candidate -> player.squaredDistanceTo(candidate) <= 8.0 * 8.0)
                .anyMatch(candidate -> !candidate.isOnGround()
                        && (candidate.getMainHandStack().isOf(Items.MACE)
                        || candidate.getOffHandStack().isOf(Items.MACE)));
        boolean nearbyTntMinecart = !client.world.getEntitiesByClass(
                net.minecraft.entity.Entity.class,
                player.getBoundingBox().expand(5.0),
                entity -> entity.getType() == net.minecraft.entity.EntityType.TNT_MINECART
        ).isEmpty();
        boolean defensiveThreat = nearbyMaceThreat || nearbyTntMinecart;

        if (defensiveThreat) raiseKkShield(client);
        else lowerKkShield(client);

        if (target == null) {
            releaseMovement(client);
            return;
        }

        if (target.isDead() || target.getHealth() <= 0.0F) {
            releaseMovement(client);
            lowerKkShield(client);
            if (!kkPaymentSent && client.getNetworkHandler() != null) {
                kkPaymentSent = true;
                client.getNetworkHandler().sendChatCommand("pay TheLucaLPG 15");
                tell("Target defeated. Sent /pay TheLucaLPG 15.");
                mode = Mode.IDLE;
                pkTarget = null;
            }
            return;
        }

        double distanceSquared = player.squaredDistanceTo(target);
        double dx = target.getX() - player.getX();
        double dy = target.getEyeY() - player.getEyeY();
        double dz = target.getZ() - player.getZ();
        double horizontalDistance = Math.sqrt(dx * dx + dz * dz);
        player.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
        player.setPitch((float) -Math.toDegrees(Math.atan2(dy, horizontalDistance)));

        if (defensiveThreat) {
            if (distanceSquared > 3.0 * 3.0) {
                client.options.forwardKey.setPressed(true);
                client.options.sprintKey.setPressed(false);
                client.options.jumpKey.setPressed(false);
            } else {
                client.options.forwardKey.setPressed(false);
                client.options.sprintKey.setPressed(false);
                client.options.jumpKey.setPressed(false);
            }
            return;
        }

        if (target.isBlocking()) selectKkAxe(client);
        else selectKkSword(client);

        if (distanceSquared > 3.0 * 3.0) {
            client.options.forwardKey.setPressed(true);
            client.options.sprintKey.setPressed(true);
            client.options.jumpKey.setPressed(player.isOnGround());
            return;
        }

        client.options.forwardKey.setPressed(false);
        client.options.sprintKey.setPressed(false);

        // Jump repeatedly and attack during descent to attempt critical hits instead of sweeps.
        if (player.isOnGround()) {
            client.options.jumpKey.setPressed(true);
            return;
        }

        client.options.jumpKey.setPressed(false);
        if (player.getVelocity().y < -0.02 && kkAttackCooldown == 0
                && client.interactionManager != null) {
            client.interactionManager.attackEntity(player, target);
            player.swingHand(Hand.MAIN_HAND);
            kkAttackCooldown = 10;
        }
    }

    private static int findKkHotbarSlot(MinecraftClient client,
            java.util.function.Predicate<net.minecraft.item.ItemStack> test) {
        if (client.player == null) return -1;
        for (int slot = 0; slot < 9; slot++) {
            if (test.test(client.player.getInventory().getStack(slot))) return slot;
        }
        return -1;
    }

    private static void selectKkSword(MinecraftClient client) {
        int slot = findKkHotbarSlot(client, stack -> stack.isOf(Items.DIAMOND_SWORD));
        if (slot >= 0 && client.player != null && !kkShieldRaised) {
            client.player.getInventory().setSelectedSlot(slot);
        }
    }

    private static void selectKkAxe(MinecraftClient client) {
        int slot = findKkHotbarSlot(client, stack -> stack.getItem() instanceof AxeItem);
        if (slot >= 0 && client.player != null && !kkShieldRaised) {
            client.player.getInventory().setSelectedSlot(slot);
        } else if (slot < 0) {
            selectKkSword(client);
        }
    }

    private static void raiseKkShield(MinecraftClient client) {
        if (client.player == null) return;
        if (!kkShieldRaised) {
            kkPreviousSlot = client.player.getInventory().getSelectedSlot();
            int shieldSlot = findKkHotbarSlot(client, stack -> stack.isOf(Items.SHIELD));
            if (shieldSlot >= 0) client.player.getInventory().setSelectedSlot(shieldSlot);
            else if (!client.player.getOffHandStack().isOf(Items.SHIELD)) return;
            kkShieldRaised = true;
        }
        client.options.useKey.setPressed(true);
    }

    private static void lowerKkShield(MinecraftClient client) {
        if (!kkShieldRaised) return;
        client.options.useKey.setPressed(false);
        if (client.player != null && kkPreviousSlot >= 0 && kkPreviousSlot < 9) {
            client.player.getInventory().setSelectedSlot(kkPreviousSlot);
        }
        kkPreviousSlot = -1;
        kkShieldRaised = false;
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
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || target == null || !target.matches("[A-Za-z0-9_]{1,16}")) return;
        mode = Mode.KK;
        respawnRequested = false;
        pkTarget = target;
        armorUnequippedForTarget = false;
        pendingAllInRecipient = null;
        kkAttackCooldown = 0;
        kkPotionStage = -1;
        kkPaymentSent = false;
        kkShieldRaised = false;
        kkPreviousSlot = -1;
        beginDeploySequence(client);
        client.player.sendMessage(Text.literal("AutoFarm: KK target set to " + target + ". Opening deploy menus."), false);
    }

    static void startMmk() {
        MinecraftClient client = MinecraftClient.getInstance();
        mode = Mode.MMK;
        mmkSettleTicks = 60;
        respawnRequested = false;
        respawnDeployDelayTicks = 0;
        pkTarget = null;
        kkAttackCooldown = 0;
        kkPotionStage = -1;
        kkPaymentSent = false;
        pendingAllInRecipient = null;
        lowerKkShield(client);
        releaseMovement(client);
        if (client.player != null) {
            client.player.networkHandler.sendChatCommand("afk");
            client.player.sendMessage(Text.literal("AutoFarm: MMK/AFK mode enabled."), false);
        }
    }

    static void stopModes() {
        if (mode != Mode.PK && mode != Mode.KK) return;
        mode = Mode.IDLE;
        deployMenuStage = -1;
        respawnRequested = false;
        pkTarget = null;
        kkAttackCooldown = 0;
        kkPotionStage = -1;
        kkPotionWaitTicks = 0;
        kkRestorePitch = false;
        kkPaymentSent = false;
        armorUnequippedForTarget = false;
        mmkSettleTicks = 0;
        allInRecheckTicks = 0;
        allInChecks = 0;
        lowerKkShield(MinecraftClient.getInstance());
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

    private static void setPaymentRecipient(String recipient) {
        if (recipient == null || !recipient.matches("[A-Za-z0-9_]{1,16}")) return;
        paymentRecipient = recipient;
        tell("Automatic payment recipient changed to " + paymentRecipient + ".");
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
        if (client.player == null || client.getNetworkHandler() == null
                || recipient == null || !recipient.matches("[A-Za-z0-9_]{1,16}")) return;
        pendingAllInRecipient = recipient;
        lastAllInAmount = null;
        allInRecheckTicks = 0;
        allInChecks = 0;
        client.getNetworkHandler().sendChatCommand("coins");
        client.player.sendMessage(Text.literal("AutoFarm: checking /coins and transferring the displayed balance to " + recipient + "."), false);
    }

    private void handleCoinsMessage(Text message) {
        if (pendingAllInRecipient == null) return;
        Matcher matcher = EXACT_COINS.matcher(message.getString());
        if (!matcher.find()) return;

        String amount = matcher.group(1);
        String numeric = amount.replace(",", "").replaceAll("(?i)k$", "");
        if (numeric.matches("0+(?:\\.0)?")) {
            pendingAllInRecipient = null;
            lastAllInAmount = null;
            allInRecheckTicks = 0;
            return;
        }

        if (!amount.matches("[0-9][0-9,]*(?:\\.[0-9])?k?")) return;
        if (amount.equalsIgnoreCase(lastAllInAmount)) {
            tell("All-in stopped because /coins returned the same balance again; avoiding a duplicate payment.");
            pendingAllInRecipient = null;
            allInRecheckTicks = 0;
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.getNetworkHandler() == null || client.player == null) return;
        lastAllInAmount = amount;
        allInChecks++;
        client.getNetworkHandler().sendChatCommand("pay " + pendingAllInRecipient + " " + amount);
        tell("Sent /pay " + pendingAllInRecipient + " " + amount + ". Checking the remaining balance next.");

        if (allInChecks >= 10) {
            pendingAllInRecipient = null;
            allInRecheckTicks = 0;
            tell("All-in stopped after 10 checks as a safety limit.");
        } else {
            allInRecheckTicks = 20;
        }
    }
}
