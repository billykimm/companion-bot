package net.companionbot.entity;

import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Identifier;

/**
 * Renders the BotEntity using the player model.
 */
public class BotEntityRenderer extends MobEntityRenderer<BotEntity, PlayerEntityModel<BotEntity>> {

    private static final Identifier TEXTURE = Identifier.of("companion-bot", "textures/entity/bot.png");

    public BotEntityRenderer(EntityRendererFactory.Context ctx) {
        // Use the default player model layer — no custom layer registration needed
        super(ctx, new PlayerEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER), false), 0.5f);
    }

    @Override
    public Identifier getTexture(BotEntity entity) {
        return TEXTURE;
    }
}
