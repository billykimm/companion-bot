package net.companionbot.controller;

/**
 * Represents the current input state that the AI wants to apply to the player.
 * This mirrors Minecraft's Input class but is controlled by our AI.
 * When InputOverride is active, these values replace the player's keyboard inputs.
 */
public class InputState {
    public float forward = 0f;
    public float backward = 0f;
    public float left = 0f;
    public float right = 0f;
    public boolean jumping = false;
    public boolean sneaking = false;
    public boolean sprinting = false;

    // Camera control
    public float targetYaw = 0f;
    public float targetPitch = 0f;
    public boolean overrideCamera = false;

    // Action flags (consumed on use)
    public boolean attacking = false;
    public boolean usingItem = false;
    public boolean droppingItem = false;

    /**
     * Reset all inputs to default (no input).
     */
    public void reset() {
        forward = 0f;
        backward = 0f;
        left = 0f;
        right = 0f;
        jumping = false;
        sneaking = false;
        sprinting = false;
        overrideCamera = false;
        attacking = false;
        usingItem = false;
        droppingItem = false;
    }

    /**
     * Set forward movement (0.0 to 1.0).
     */
    public InputState moveForward(float amount) {
        this.forward = amount;
        this.backward = 0f;
        return this;
    }

    /**
     * Set backward movement (0.0 to 1.0).
     */
    public InputState moveBackward(float amount) {
        this.backward = amount;
        this.forward = 0f;
        return this;
    }

    /**
     * Set left strafe (0.0 to 1.0).
     */
    public InputState strafeLeft(float amount) {
        this.left = amount;
        this.right = 0f;
        return this;
    }

    /**
     * Set right strafe (0.0 to 1.0).
     */
    public InputState strafeRight(float amount) {
        this.right = amount;
        this.left = 0f;
        return this;
    }

    /**
     * Full forward movement at sprint speed.
     */
    public InputState sprintForward() {
        this.forward = 1.0f;
        this.backward = 0f;
        this.sprinting = true;
        return this;
    }

    /**
     * Look at a specific yaw and pitch.
     */
    public InputState lookAt(float yaw, float pitch) {
        this.targetYaw = yaw;
        this.targetPitch = pitch;
        this.overrideCamera = true;
        return this;
    }

    /**
     * Stop all movement input but keep camera override if set.
     */
    public InputState stopMoving() {
        forward = 0f;
        backward = 0f;
        left = 0f;
        right = 0f;
        jumping = false;
        sneaking = false;
        sprinting = false;
        return this;
    }

    /**
     * Check if any movement input is active.
     */
    public boolean hasMovementInput() {
        return forward > 0 || backward > 0 || left > 0 || right > 0;
    }

    @Override
    public String toString() {
        return String.format("InputState{fwd=%.1f,back=%.1f,left=%.1f,right=%.1f,jump=%s,sneak=%s,sprint=%s,cam=%s}",
            forward, backward, left, right, jumping, sneaking, sprinting, overrideCamera);
    }
}
