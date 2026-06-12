package net.companionbot;

import net.companionbot.command.BotCommandManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/**
 * CompanionBot — A Baritone-like client-side automation mod for Fabric 1.21.
 * Takes over the player's movement to perform mining, PvP, parkour, and more.
 *
 * This is the client-side entry point. It registers commands and event hooks.
 * Since all logic is client-side (like Baritone), the mod works in both
 * singleplayer and multiplayer.
 */
public class CompanionBotClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        // Register /bot commands (client-side)
        BotCommandManager.register();

        // Register client tick event for AI processing
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // The main AI tick is handled by the ClientPlayerEntityMixin,
            // but we handle cleanup here (e.g., when disconnecting)
            if (client.player == null) {
                // Player disconnected — make sure AI stops
                net.companionbot.ai.BotBrain brain = net.companionbot.ai.BotBrain.getInstance();
                if (brain.isRunning()) {
                    brain.cancelCurrentTask();
                }
            }
        });

        System.out.println("[CompanionBot] Client initialized — /bot help for commands");
    }
}
