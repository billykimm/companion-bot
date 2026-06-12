package net.companionbot.controller;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * High-level API for controlling the client player.
 * Provides methods for movement, camera, actions, and inventory management.
 * The actual input injection happens via KeyboardInputMixin.
 */
public class PlayerController {

    private static PlayerController instance;
    private final InputState inputState = new InputState();
    private boolean controlling = false;

    // Smooth camera interpolation
    private float yawSpeed = 12f; // degrees per tick
    private float pitchSpeed = 12f;

    private PlayerController() {}

    public static PlayerController getInstance() {
        if (instance == null) {
            instance = new PlayerController();
        }
        return instance;
    }

    // ── Control Toggle ──

    public boolean isControlling() {
        return controlling;
    }

    public void startControl() {
        this.controlling = true;
    }

    public void stopControl() {
        this.controlling = false;
        inputState.reset();
        // Release all pressed keys
        ClientPlayerEntity player = getPlayer();
        if (player != null) {
            KeyBinding.unpressAll();
        }
    }

    public InputState getInputState() {
        return inputState;
    }

    // ── Movement ──

    public void moveForward() {
        inputState.moveForward(1.0f);
    }

    public void moveForward(float amount) {
        inputState.moveForward(amount);
    }

    public void moveBackward() {
        inputState.moveBackward(1.0f);
    }

    public void moveBackward(float amount) {
        inputState.moveBackward(amount);
    }

    public void strafeLeft() {
        inputState.strafeLeft(1.0f);
    }

    public void strafeLeft(float amount) {
        inputState.strafeLeft(amount);
    }

    public void strafeRight() {
        inputState.strafeRight(1.0f);
    }

    public void strafeRight(float amount) {
        inputState.strafeRight(amount);
    }

    public void sprintForward() {
        inputState.sprintForward();
    }

    public void jump() {
        inputState.jumping = true;
    }

    public void sneak(boolean sneak) {
        inputState.sneaking = sneak;
    }

    public void sprint(boolean sprint) {
        inputState.sprinting = sprint;
    }

    public void stopMoving() {
        inputState.stopMoving();
    }

    // ── Camera ──

    /**
     * Instantly set the player's look direction.
     */
    public void lookAt(float yaw, float pitch) {
        inputState.lookAt(yaw, MathHelper.clamp(pitch, -90f, 90f));
    }

    /**
     * Smoothly rotate towards a yaw/pitch over multiple ticks.
     * Returns true when the target is reached.
     */
    public boolean lookTowards(float targetYaw, float targetPitch) {
        ClientPlayerEntity player = getPlayer();
        if (player == null) return true;

        float currentYaw = player.getYaw();
        float currentPitch = player.getPitch();

        float yawDiff = MathHelper.wrapDegrees(targetYaw - currentYaw);
        float pitchDiff = MathHelper.wrapDegrees(targetPitch - currentPitch);

        boolean yawDone = Math.abs(yawDiff) < 1.5f;
        boolean pitchDone = Math.abs(pitchDiff) < 1.5f;

        float newYaw = yawDone ? targetYaw : currentYaw + MathHelper.clamp(yawDiff, -yawSpeed, yawSpeed);
        float newPitch = pitchDone ? targetPitch : currentPitch + MathHelper.clamp(pitchDiff, -pitchSpeed, pitchSpeed);

        inputState.lookAt(newYaw, MathHelper.clamp(newPitch, -90f, 90f));
        return yawDone && pitchDone;
    }

    /**
     * Look towards a world position.
     */
    public boolean lookAtPosition(Vec3d target) {
        ClientPlayerEntity player = getPlayer();
        if (player == null) return true;

        Vec3d eyePos = player.getEyePos();
        Vec3d delta = target.subtract(eyePos);

        double horizontalDist = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float targetYaw = (float) (Math.toDegrees(Math.atan2(-delta.x, delta.z)));
        float targetPitch = (float) (Math.toDegrees(Math.atan2(-delta.y, horizontalDist)));

        return lookTowards(targetYaw, targetPitch);
    }

    /**
     * Look towards a block position (center of block).
     */
    public boolean lookAtBlock(BlockPos pos) {
        return lookAtPosition(Vec3d.ofCenter(pos));
    }

    // ── Actions ──

    public void attack() {
        inputState.attacking = true;
    }

    public void useItem() {
        inputState.usingItem = true;
    }

    // ── Inventory ──

    /**
     * Switch the player's held item slot (0-8 for hotbar).
     */
    public void setHeldSlot(int slot) {
        ClientPlayerEntity player = getPlayer();
        if (player != null && slot >= 0 && slot <= 8) {
            player.getInventory().selectedSlot = slot;
        }
    }

    /**
     * Get the player's current hotbar slot (0-8).
     */
    public int getHeldSlot() {
        ClientPlayerEntity player = getPlayer();
        return player != null ? player.getInventory().selectedSlot : 0;
    }

    /**
     * Find the best tool in the hotbar for mining a specific block.
     * Returns the slot index, or -1 if none found.
     */
    public int findBestToolForBlock(net.minecraft.block.BlockState state) {
        ClientPlayerEntity player = getPlayer();
        if (player == null) return -1;

        int bestSlot = -1;
        float bestSpeed = 1.0f;

        for (int i = 0; i < 9; i++) {
            var stack = player.getInventory().getStack(i);
            if (stack.isEmpty()) continue;
            float speed = stack.getMiningSpeedMultiplier(state);
            if (speed > bestSpeed) {
                bestSpeed = speed;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    /**
     * Find the best weapon in the hotbar.
     * Checks for swords, axes, and other weapons by item type.
     * Returns the slot index, or current slot if none better.
     */
    public int findBestWeapon() {
        ClientPlayerEntity player = getPlayer();
        if (player == null) return 0;

        int bestSlot = player.getInventory().selectedSlot;
        int bestPriority = getWeaponPriority(player.getInventory().getStack(bestSlot));

        for (int i = 0; i < 9; i++) {
            var stack = player.getInventory().getStack(i);
            int priority = getWeaponPriority(stack);
            if (priority > bestPriority) {
                bestPriority = priority;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    /**
     * Get weapon priority for an item stack (higher = better).
     */
    private int getWeaponPriority(net.minecraft.item.ItemStack stack) {
        if (stack.isEmpty()) return 0;
        var item = stack.getItem();
        // Netherite > Diamond > Iron > Stone/Gold > Wood
        if (item instanceof net.minecraft.item.SwordItem sword) {
            return 50 + (int) sword.getMaterial().getAttackDamage();
        }
        if (item instanceof net.minecraft.item.AxeItem axe) {
            return 40 + (int) axe.getMaterial().getAttackDamage();
        }
        if (item instanceof net.minecraft.item.TridentItem) return 45;
        if (item instanceof net.minecraft.item.MaceItem) return 48;
        return 0;
    }

    /**
     * Find food in the hotbar.
     * Returns the slot index, or -1 if none found.
     */
    public int findFood() {
        ClientPlayerEntity player = getPlayer();
        if (player == null) return -1;

        for (int i = 0; i < 9; i++) {
            var stack = player.getInventory().getStack(i);
            if (stack.contains(net.minecraft.component.DataComponentTypes.FOOD)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Swap item from a non-hotbar slot to the hotbar.
     */
    public void swapToHotbar(int fromSlot, int hotbarSlot) {
        ClientPlayerEntity player = getPlayer();
        if (player == null) return;
        var handler = MinecraftClient.getInstance().interactionManager;
        if (handler != null) {
            // Pick up item from source, swap with hotbar
            handler.clickSlot(player.currentScreenHandler.syncId, fromSlot + 9, hotbarSlot,
                net.minecraft.screen.slot.SlotActionType.SWAP, player);
        }
    }

    // ── Player State ──

    public ClientPlayerEntity getPlayer() {
        return MinecraftClient.getInstance().player;
    }

    public Vec3d getPlayerPos() {
        ClientPlayerEntity player = getPlayer();
        return player != null ? player.getPos() : Vec3d.ZERO;
    }

    public BlockPos getPlayerBlockPos() {
        ClientPlayerEntity player = getPlayer();
        return player != null ? player.getBlockPos() : BlockPos.ORIGIN;
    }

    public float getPlayerYaw() {
        ClientPlayerEntity player = getPlayer();
        return player != null ? player.getYaw() : 0f;
    }

    public float getPlayerPitch() {
        ClientPlayerEntity player = getPlayer();
        return player != null ? player.getPitch() : 0f;
    }

    public boolean isOnGround() {
        ClientPlayerEntity player = getPlayer();
        return player != null && player.isOnGround();
    }

    public double getHealth() {
        ClientPlayerEntity player = getPlayer();
        return player != null ? player.getHealth() : 0;
    }

    public double getHunger() {
        ClientPlayerEntity player = getPlayer();
        return player != null ? player.getHungerManager().getFoodLevel() : 0;
    }

    /**
     * Tick the controller — applies input state to the player.
     * Called every client tick from our mixin.
     */
    public void tick() {
        if (!controlling) return;

        ClientPlayerEntity player = getPlayer();
        if (player == null) {
            stopControl();
            return;
        }

        // Apply camera override
        if (inputState.overrideCamera) {
            player.setYaw(inputState.targetYaw);
            player.setPitch(inputState.targetPitch);
            player.prevYaw = inputState.targetYaw;
            player.prevPitch = inputState.targetPitch;
        }

        // Handle attack action
        if (inputState.attacking) {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.interactionManager != null) {
                client.interactionManager.attackEntity(player, client.targetedEntity);
            }
            inputState.attacking = false;
        }

        // Handle use item action
        if (inputState.usingItem) {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.interactionManager != null) {
                var result = client.crosshairTarget;
                if (result != null) {
                    client.interactionManager.interactItem(player, net.minecraft.util.Hand.MAIN_HAND);
                }
            }
            inputState.usingItem = false;
        }
    }
}
