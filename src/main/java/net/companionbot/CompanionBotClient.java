package net.companionbot;

import net.fabricmc.api.ClientModInitializer;
import net.companionbot.entity.BotEntityRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public class CompanionBotClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        // Register the bot entity renderer — uses simple mob renderer as base
        EntityRendererRegistry.register(BotEntity.BOT_ENTITY_TYPE, BotEntityRenderer::new);
    }
}
