package net.companionbot;

import net.fabricmc.api.ClientModInitializer;
import net.companionbot.entity.BotEntityRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Identifier;

public class CompanionBotClient implements ClientModInitializer {
    public static final EntityModelLayer BOT_MODEL_LAYER =
        new EntityModelLayer(Identifier.of(MOD_ID, "bot"), "main");

    @Override
    public void onInitializeClient() {
        // Register the bot entity renderer so it looks like a player
        EntityRendererRegistry.register(BotEntity.BOT_ENTITY_TYPE, BotEntityRenderer::new);
    }

    public static final String MOD_ID = CompanionBotMod.MOD_ID;
}
