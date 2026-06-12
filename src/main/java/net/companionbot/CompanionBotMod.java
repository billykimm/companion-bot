package net.companionbot;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.companionbot.command.BotCommandManager;
import net.companionbot.entity.BotEntity;
import net.companionbot.ai.BotManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CompanionBotMod implements ModInitializer {
    public static final String MOD_ID = "companion-bot";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        LOGGER.info("Companion Bot initializing...");

        // Register the bot entity
        BotEntity.register();

        // Register commands
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            BotCommandManager.registerAll(dispatcher);
        });

        // Initialize the bot manager
        BotManager.getInstance().initialize();

        LOGGER.info("Companion Bot ready! Use /bot spawn to create your companion.");
    }
}
