package net.companionbot.controller;

import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;

/**
 * Manages the input override state.
 * When active, player keyboard/mouse inputs are replaced by the AI's InputState.
 * This is the bridge between the AI brain and Minecraft's input system.
 */
public class InputOverride {

    private static InputOverride instance;
    private boolean overriding = false;

    private InputOverride() {}

    public static InputOverride getInstance() {
        if (instance == null) {
            instance = new InputOverride();
        }
        return instance;
    }

    /**
     * Check if we're currently overriding player input.
     */
    public boolean isOverriding() {
        return overriding;
    }

    /**
     * Enable input override — AI takes control.
     */
    public void enable() {
        this.overriding = true;
        // Unpress all vanilla keys so they don't interfere
        KeyBinding.unpressAll();
    }

    /**
     * Disable input override — player regains control.
     */
    public void disable() {
        this.overriding = false;
        // Reset AI input state
        PlayerController.getInstance().getInputState().reset();
        // Re-enable normal key bindings
        KeyBinding.unpressAll();
    }

    /**
     * Apply the AI input state to Minecraft's input system.
     * Called from KeyboardInputMixin to replace normal input processing.
     *
     * @param pressingForward  vanilla key state
     * @param pressingBack     vanilla key state
     * @param pressingLeft     vanilla key state
     * @param pressingRight    vanilla key state
     * @return modified input values as float array [forward, backward, left, right]
     */
    public float[] applyInput(boolean pressingForward, boolean pressingBack,
                              boolean pressingLeft, boolean pressingRight) {
        if (!overriding) {
            // Not overriding — use vanilla inputs
            return new float[]{
                pressingForward ? 1f : 0f,
                pressingBack ? 1f : 0f,
                pressingLeft ? 1f : 0f,
                pressingRight ? 1f : 0f
            };
        }

        InputState state = PlayerController.getInstance().getInputState();
        return new float[]{state.forward, state.backward, state.left, state.right};
    }
}
