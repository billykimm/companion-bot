package net.companionbot.mixin;

import net.companionbot.ai.BotBrain;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin into ClientPlayerEntity to inject our AI tick.
 * Every client tick, if the AI brain is active, we tick it
 * to update movement, pathfinding, combat, etc.
 */
@Mixin(ClientPlayerEntity.class)
public abstract class ClientPlayerEntityMixin {

    @Inject(method = "tick", at = @At("TAIL"))
    private void onTick(CallbackInfo ci) {
        // Tick the AI brain every player tick
        BotBrain brain = BotBrain.getInstance();
        if (brain.isRunning()) {
            brain.tick();
        }
    }
}
