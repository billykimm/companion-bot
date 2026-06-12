package net.companionbot.engine;

import net.companionbot.ai.BotBrain;
import net.companionbot.ai.TaskType;
import net.companionbot.controller.PlayerController;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Comparator;

/**
 * PvP combat engine — fights entities and players with advanced tactics.
 * Features: target acquisition, circle strafing, crit timing, weapon selection, retreat.
 */
public class CombatEngine {

    private final BotBrain brain;
    private LivingEntity currentTarget = null;
    private int strafeTimer = 0;
    private int strafeDirection = 1; // 1 = right, -1 = left
    private int attackCooldown = 0;
    private boolean wasOnGround = true;

    // Combat constants
    private static final double ATTACK_RANGE = 3.5;
    private static final double DETECTION_RANGE = 16.0;
    private static final double RETREAT_HEALTH = 5.0;
    private static final int STRAFE_INTERVAL = 20; // ticks between direction changes
    private static final int ATTACK_COOLDOWN_TICKS = 12; // sword cooldown

    public CombatEngine(BotBrain brain) {
        this.brain = brain;
    }

    public void start() {
        brain.sendMsg("PvP mode active — looking for targets");
        strafeTimer = 0;
        attackCooldown = 0;
    }

    public void stop() {
        currentTarget = null;
    }

    // ── Main Tick ──

    public void tick() {
        ClientPlayerEntity player = PlayerController.getInstance().getPlayer();
        if (player == null) return;

        // Check health — retreat if low
        if (player.getHealth() <= RETREAT_HEALTH) {
            brain.sendMsg("Low health! Retreating...");
            brain.startTask(TaskType.RETREAT, "");
            return;
        }

        // Auto-eat if hungry
        if (player.getHungerManager().getFoodLevel() < 10) {
            int foodSlot = PlayerController.getInstance().findFood();
            if (foodSlot >= 0) {
                PlayerController.getInstance().setHeldSlot(foodSlot);
                PlayerController.getInstance().useItem();
                return;
            }
        }

        // Find or validate target
        if (currentTarget == null || !isTargetValid(currentTarget)) {
            currentTarget = findTarget(player);
            if (currentTarget == null) {
                brain.sendMsg("No targets found");
                PlayerController.getInstance().stopMoving();
                return;
            }
            brain.sendMsg("Engaging: " + currentTarget.getName().getString());
        }

        // Execute combat
        executeCombat(player, currentTarget);
    }

    // ── Target Acquisition ──

    /**
     * Find the best target within detection range.
     * Prioritizes: closest hostile mob > closest player
     */
    private LivingEntity findTarget(ClientPlayerEntity player) {
        return player.getWorld().getEntitiesByClass(LivingEntity.class,
            player.getBoundingBox().expand(DETECTION_RANGE), this::isValidTarget)
            .stream()
            .min(Comparator
                .comparingDouble((LivingEntity e) -> e instanceof MobEntity ? 0 : 1) // Hostile mobs first
                .thenComparingDouble(e -> e.squaredDistanceTo(player)))
            .orElse(null);
    }

    private boolean isValidTarget(LivingEntity entity) {
        if (entity instanceof ClientPlayerEntity) return false; // Don't target self
        if (!entity.isAlive()) return false;
        if (entity.isSpectator()) return false;
        // Target hostile mobs and other players
        return entity instanceof MobEntity mob && mob.getTarget() != null
            || entity instanceof PlayerEntity;
    }

    private boolean isTargetValid(LivingEntity target) {
        return target.isAlive() && target.squaredDistanceTo(
            PlayerController.getInstance().getPlayer()) < DETECTION_RANGE * DETECTION_RANGE;
    }

    // ── Combat Execution ──

    private void executeCombat(ClientPlayerEntity player, LivingEntity target) {
        PlayerController ctrl = PlayerController.getInstance();
        double dist = player.getPos().distanceTo(target.getPos());

        // Look at target
        ctrl.lookAtPosition(target.getEyePos());

        // Select best weapon
        int weaponSlot = ctrl.findBestWeapon();
        if (weaponSlot >= 0) {
            ctrl.setHeldSlot(weaponSlot);
        }

        if (dist > ATTACK_RANGE) {
            // Too far — close distance
            approachTarget(player, target, ctrl);
        } else {
            // In range — strafe and attack
            strafeTimer++;
            if (strafeTimer >= STRAFE_INTERVAL) {
                strafeDirection *= -1;
                strafeTimer = 0;
            }

            // Circle strafe
            if (strafeDirection > 0) {
                ctrl.strafeRight(0.8f);
            } else {
                ctrl.strafeLeft(0.8f);
            }
            ctrl.moveForward(0.3f); // Maintain some forward movement

            // Attack timing
            attackCooldown--;
            if (attackCooldown <= 0) {
                attemptCritAndAttack(player, target, ctrl);
                attackCooldown = ATTACK_COOLDOWN_TICKS;
            }
        }
    }

    /**
     * Approach target — run towards them.
     */
    private void approachTarget(ClientPlayerEntity player, LivingEntity target, PlayerController ctrl) {
        ctrl.sprintForward();

        // Jump over obstacles
        if (ctrl.isOnGround()) {
            // Check if there's a block in the way
            Vec3d toTarget = target.getPos().subtract(player.getPos()).normalize();
            BlockPos ahead = BlockPos.ofFloored(player.getPos().add(toTarget.multiply(1.5)));
            if (ahead != null && !player.getWorld().getBlockState(ahead).isAir()) {
                ctrl.jump();
            }
        }
    }

    /**
     * Attempt a critical hit by attacking during a fall.
     * In Minecraft, crits happen when attacking while falling (not on ground).
     */
    private void attemptCritAndAttack(ClientPlayerEntity player, LivingEntity target, PlayerController ctrl) {
        boolean canCrit = !player.isOnGround() && player.getVelocity().y < 0;

        if (!canCrit && player.isOnGround()) {
            // Jump to set up a crit
            ctrl.jump();
            // Attack will land on the way down
        }

        // Attack
        ctrl.attack();

        // Also interact (hit) via interaction manager
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.interactionManager != null) {
            client.interactionManager.attackEntity(player, target);
        }
    }
}
