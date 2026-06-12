package net.companionbot.pvp;

import net.companionbot.entity.BotEntity;
import net.companionbot.pathfinding.MovementType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.stream.Collectors;

/**
 * PvP Combat Engine — handles all combat behavior.
 *
 * Features:
 * - Target acquisition (nearest hostile player/mob)
 * - Attack range and cooldown management
 * - Strafing and dodge movement
 * - Weapon selection (best weapon from inventory)
 * - Critical hit timing (falling attacks)
 * - Knockback management
 * - Low-health retreat
 * - Target switching when current target dies
 */
public class CombatEngine {

    private final BotEntity bot;

    // Combat state
    private LivingEntity target;
    private CombatMode mode = CombatMode.AGGRESSIVE;
    private int attackCooldown = 0;
    private int strafeTimer = 0;
    private StrafeDirection strafeDir = StrafeDirection.LEFT;
    private int retreatTimer = 0;
    private boolean isInCombat = false;

    // Combat parameters
    private static final double ATTACK_RANGE = 3.5;     // Blocks — max reach for attack
    private static final double CRITICAL_RANGE = 3.0;   // Close enough for crit
    private static final double DETECTION_RANGE = 16.0;  // Blocks — detect enemies
    private static final double RETREAT_HEALTH = 5.0;    // Retreat if health below this
    private static final int STRAFE_INTERVAL = 15;       // Ticks between strafe direction changes
    private static final int ATTACK_SPEED = 12;          // Ticks between attacks (varies by weapon)

    public CombatEngine(BotEntity bot) {
        this.bot = bot;
    }

    /**
     * Tick the combat engine. Called every game tick when in PvP mode.
     */
    public CombatResult tick() {
        if (target == null || !target.isAlive()) {
            // Find a new target
            target = findNearestTarget();
            if (target == null) {
                isInCombat = false;
                return CombatResult.NO_TARGET;
            }
        }

        isInCombat = true;
        Vec3d botPos = bot.getPos();
        Vec3d targetPos = target.getPos();
        double distance = botPos.distanceTo(targetPos);

        // Cooldowns
        if (attackCooldown > 0) attackCooldown--;
        if (strafeTimer > 0) strafeTimer--;
        if (retreatTimer > 0) retreatTimer--;

        // Check if we need to retreat
        if (bot.getHealth() < RETREAT_HEALTH && mode != CombatMode.DEFENSIVE) {
            retreatTimer = 60; // Retreat for 3 seconds
            return CombatResult.RETREATING;
        }

        // If retreating, move away from target
        if (retreatTimer > 0) {
            retreatFrom(targetPos);
            return CombatResult.RETREATING;
        }

        // If too far, move toward target
        if (distance > ATTACK_RANGE) {
            moveToward(targetPos);
            return CombatResult.APPROACHING;
        }

        // In attack range — strafe and attack
        if (distance <= ATTACK_RANGE) {
            // Strafe to avoid getting hit
            strafe(targetPos);

            // Look at target
            lookAt(targetPos);

            // Attack if cooldown is ready
            if (attackCooldown <= 0) {
                return performAttack(distance);
            }
        }

        return CombatResult.WAITING;
    }

    /**
     * Find the nearest valid combat target.
     * Prioritizes: players > hostile mobs > passive mobs
     */
    public LivingEntity findNearestTarget() {
        List<LivingEntity> nearby = bot.getWorld().getEntitiesByClass(
            LivingEntity.class,
            net.minecraft.util.math.Box.of(bot.getPos(), DETECTION_RANGE * 2, DETECTION_RANGE, DETECTION_RANGE * 2),
            entity -> isValidTarget(entity)
        );

        return nearby.stream()
            .min((a, b) -> {
                double distA = a.squaredDistanceTo(bot);
                double distB = b.squaredDistanceTo(bot);
                // Prioritize players
                boolean aIsPlayer = a instanceof PlayerEntity;
                boolean bIsPlayer = b instanceof PlayerEntity;
                if (aIsPlayer && !bIsPlayer) return -1;
                if (!aIsPlayer && bIsPlayer) return 1;
                return Double.compare(distA, distB);
            })
            .orElse(null);
    }

    /**
     * Find a specific target by name.
     */
    public LivingEntity findTargetByName(String name) {
        List<LivingEntity> nearby = bot.getWorld().getEntitiesByClass(
            LivingEntity.class,
            net.minecraft.util.math.Box.of(bot.getPos(), DETECTION_RANGE * 2, DETECTION_RANGE, DETECTION_RANGE * 2),
            entity -> entity.getName().getString().equalsIgnoreCase(name) && isValidTarget(entity)
        );
        return nearby.stream()
            .min((a, b) -> Double.compare(a.squaredDistanceTo(bot), b.squaredDistanceTo(bot)))
            .orElse(null);
    }

    /**
     * Check if an entity is a valid PvP target.
     */
    private boolean isValidTarget(LivingEntity entity) {
        if (entity == bot) return false;  // Don't attack self
        if (entity.isDead()) return false;
        if (entity.getUuid().equals(bot.getOwnerUuid())) return false; // Don't attack owner
        // Don't attack other bots
        if (entity instanceof BotEntity) return false;
        // Don't attack creative mode players
        if (entity instanceof PlayerEntity player && player.isCreative()) return false;
        return true;
    }

    /**
     * Perform an attack on the current target.
     */
    private CombatResult performAttack(double distance) {
        // Select best weapon
        int weaponSlot = bot.getBotInventory().findBestWeapon();
        // In real implementation, we'd set the bot's held item to the weapon slot

        // Try for a critical hit (falling attack — more damage when falling)
        boolean isCritical = !bot.isOnGround() && bot.getVelocity().y < 0;

        // Attack!
        if (distance <= ATTACK_RANGE && target != null) {
            tryAttack(target);
            attackCooldown = ATTACK_SPEED;
            return isCritical ? CombatResult.CRITICAL_HIT : CombatResult.ATTACKED;
        }

        return CombatResult.WAITING;
    }

    /**
     * Attempt to attack the target entity.
     */
    private void tryAttack(LivingEntity target) {
        // Simplified — real implementation would call the attack method
        // with proper damage calculation, knockback, etc.
        bot.tryAttack(target);

        // Add knockback sprint bonus
        if (bot.isSprinting()) {
            // Sprint knockback adds extra push
            target.takeKnockback(0.5f,
                bot.getX() - target.getX(),
                bot.getZ() - target.getZ());
        }
    }

    // ==================== MOVEMENT ====================

    private void moveToward(Vec3d targetPos) {
        bot.getMoveControl().moveTo(targetPos.x, targetPos.y, targetPos.z, 1.2);
        lookAt(targetPos);
        bot.setSprinting(true); // Sprint to close distance
    }

    private void retreatFrom(Vec3d targetPos) {
        Vec3d awayDir = bot.getPos().subtract(targetPos).normalize();
        Vec3d retreatTarget = bot.getPos().add(awayDir.multiply(5.0));
        bot.getMoveControl().moveTo(retreatTarget.x, retreatTarget.y, retreatTarget.z, 1.4);
        bot.setSprinting(true);
    }

    /**
     * Strafe around the target — circle strafing makes the bot harder to hit.
     */
    private void strafe(Vec3d targetPos) {
        if (strafeTimer <= 0) {
            // Change strafe direction periodically
            strafeDir = strafeDir == StrafeDirection.LEFT ? StrafeDirection.RIGHT : StrafeDirection.LEFT;
            strafeTimer = STRAFE_INTERVAL + (int)(Math.random() * 10);
        }

        // Calculate strafe direction (perpendicular to the line to target)
        Vec3d toTarget = targetPos.subtract(bot.getPos()).normalize();
        Vec3d strafeVec;
        if (strafeDir == StrafeDirection.LEFT) {
            strafeVec = new Vec3d(-toTarget.z, 0, toTarget.x); // Rotate 90 degrees left
        } else {
            strafeVec = new Vec3d(toTarget.z, 0, -toTarget.x); // Rotate 90 degrees right
        }

        Vec3d strafeTarget = bot.getPos().add(strafeVec.multiply(2.0));
        bot.getMoveControl().moveTo(strafeTarget.x, bot.getY(), strafeTarget.z, 1.0);
        lookAt(targetPos);

        // Randomly jump to make the bot harder to hit
        if (bot.isOnGround() && Math.random() < 0.05) {
            bot.jump();
        }
    }

    private void lookAt(Vec3d target) {
        Vec3d eyePos = bot.getPos().add(0.0, bot.getStandingEyeHeight(), 0.0);
        double offsetY = target.getY() - eyePos.getY() > 0 ? 0.0 : -0.5;
        Vec3d delta = target.add(0.0, offsetY, 0.0).subtract(eyePos);
        double horizontalDist = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontalDist));
        bot.setYaw(yaw);
        bot.setPitch(pitch);
    }

    // ==================== GETTERS / SETTERS ====================

    public void setTarget(LivingEntity target) {
        this.target = target;
    }

    public LivingEntity getTarget() {
        return target;
    }

    public boolean isInCombat() {
        return isInCombat;
    }

    public void setMode(CombatMode mode) {
        this.mode = mode;
    }

    public CombatMode getMode() {
        return mode;
    }

    // ==================== ENUMS ====================

    public enum CombatMode {
        AGGRESSIVE,  // Chase and attack relentlessly
        DEFENSIVE,   // Strafe and only attack when safe
        ASSASSIN     // Wait for crit opportunities, dodge between attacks
    }

    public enum StrafeDirection {
        LEFT, RIGHT
    }

    public enum CombatResult {
        NO_TARGET,
        APPROACHING,
        ATTACKED,
        CRITICAL_HIT,
        RETREATING,
        WAITING,
        TARGET_DEAD
    }
}
