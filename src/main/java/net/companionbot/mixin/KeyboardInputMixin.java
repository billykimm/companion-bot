package net.companionbot.mixin;

import net.companionbot.controller.InputOverride;
import net.companionbot.controller.PlayerController;
import net.minecraft.client.input.KeyboardInput;
import net.minecraft.client.option.GameOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin into KeyboardInput to override player movement inputs when the AI is active.
 * When InputOverride is enabled, we replace the vanilla key-press-based inputs
 * with our AI-calculated InputState values.
 *
 * This is the core mechanism that makes Baritone-style control work —
 * we intercept the input tick and substitute our own movement values.
 */
@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin {

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void onTick(GameOptions options, CallbackInfo ci) {
        if (!InputOverride.getInstance().isOverriding()) {
            return; // Let vanilla handle input
        }

        // AI is controlling — override all movement inputs
        PlayerController ctrl = PlayerController.getInstance();
        var input = ctrl.getInputState();

        // Cast to KeyboardInput to access fields
        KeyboardInput self = (KeyboardInput) (Object) this;

        // Override movement values
        self.pressingForward = input.forward > 0;
        self.pressingBack = input.backward > 0;
        self.pressingLeft = input.left > 0;
        self.pressingRight = input.right > 0;

        // Set movement amounts (supports analog-like values for smooth control)
        self.movementForward = input.forward - input.backward;
        self.movementSideways = input.left - input.right;

        // Override jump and sneak
        self.jumping = input.jumping;
        self.sneaking = input.sneaking;

        // Handle sprinting
        if (input.sprinting) {
            ctrl.getPlayer().setSprinting(true);
        }

        // Cancel vanilla tick — we've set everything ourselves
        ci.cancel();
    }
}
