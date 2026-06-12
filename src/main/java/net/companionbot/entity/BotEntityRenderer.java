package net.companionbot.entity;

import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Identifier;

/**
 * Renders the BotEntity as a player-like biped.
 * Uses the player model so the companion looks like another character.
 */
public class BotEntityRenderer extends BipedEntityRenderer<BotEntity, PlayerEntityModel<BotEntity>> {

    private static final Identifier TEXTURE = Identifier.of("companion-bot", "textures/entity/bot.png");

    public BotEntityRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new PlayerEntityModel<>(ctx.getPart(net.companionbot.CompanionBotClient.BOT_MODEL_LAYER), false), 0.5f);
        // Add armor rendering
        this.addFeature(new net.minecraft.client.render.entity.feature.ArmorFeatureRenderer<>(
            this, new PlayerEntityModel<>(ctx.getPart(net.companionbot.CompanionBotClient.BOT_MODEL_LAYER), true),
            new PlayerEntityModel<>(ctx.getPart(net.companionbot.CompanionBotClient.BOT_MODEL_LAYER), true)
        ));
        this.addFeature(new net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer<>(this));
    }

    @Override
    public Identifier getTexture(BotEntity entity) {
        return TEXTURE;
    }
}
