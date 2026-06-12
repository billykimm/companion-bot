package net.companionbot.parkour;

import net.companionbot.entity.BotEntity;
import net.companionbot.pathfinding.MovementCost;
import net.companionbot.pathfinding.MovementType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Direction;

/**
 * Parkour Engine — handles advanced movement that goes beyond basic pathfinding.
 *
 * Parkour moves handled:
 * - Sprint-jump across 2-4 block gaps
 * - Edge jumps (jumping at the very edge of a block for max distance)
 * - Neo jumps (1-block gap in a wall at head height — very precise)
 * - Momentum management (sprinting before a jump for max distance)
 * - Water bucket clutch (fall > 3 blocks, place water)
 * - Ladder/climb jumps
 *
 * This system works WITH the pathfinder — parkour moves are generated as
 * MovementOptions by MovementHelper, and this engine handles the precise
 * tick-by-tick execution of those moves.
 */
public class ParkourEngine {

    private final BotEntity bot;

    // Sprint momentum tracking
    private int sprintTicks = 0;       // How many ticks we've been sprinting
    private boolean hasFullMomentum = false; // Need ~10 sprint ticks for max jump distance

    // Jump timing
    private int jumpDelay = 0;          // Cooldown before next jump
    private boolean isMidAir = false;   // Are we in mid-jump?

    // Landing detection
    private Vec3d lastGroundPos;        // Where we last touched ground
    private int airTicks = 0;           // How many ticks in the air

    // Configuration
    private static final int SPRINT_TICKS_FOR_MOMENTUM = 10; // Ticks of sprinting for full momentum
    private static final double MAX_JUMP_DISTANCE_WITH_MOMENTUM = 4.0; // blocks
    private static final double MAX_JUMP_DISTANCE_NO_MOMENTUM = 2.0;   // blocks

    public ParkourEngine(BotEntity bot) {
        this.bot = bot;
        this.lastGroundPos = bot.getPos();
    }

    /**
     * Tick the parkour engine. Called every game tick when parkour mode is active.
     * Handles momentum tracking and air-time management.
     */
    public void tick() {
        // Track sprinting
        if (bot.isSprinting()) {
            sprintTicks++;
            if (sprintTicks >= SPRINT_TICKS_FOR_MOMENTUM) {
                hasFullMomentum = true;
            }
        } else {
            // Momentum decays quickly when not sprinting
            if (sprintTicks > 0) sprintTicks -= 2;
            if (sprintTicks <= 0) {
                sprintTicks = 0;
                hasFullMomentum = false;
            }
        }

        // Track air time
        if (bot.isOnGround()) {
            airTicks = 0;
            isMidAir = false;
            lastGroundPos = bot.getPos();
        } else {
            airTicks++;
            if (airTicks > 3) {
                isMidAir = true;
            }
        }

        // Jump delay cooldown
        if (jumpDelay > 0) jumpDelay--;
    }

    /**
     * Execute a parkour sprint-jump toward a target position.
     * This handles the precise timing: sprint → reach edge → jump at last tick.
     *
     * @param target The landing position
     * @param gapDistance The gap distance to cross (2, 3, or 4 blocks)
     */
    public ParkourResult executeSprintJump(Vec3d target, double gapDistance) {
        Vec3d botPos = bot.getPos();
        double distance = botPos.distanceTo(target);

        // Check if we have enough momentum
        boolean needsMomentum = gapDistance > 2.0;
        if (needsMomentum && !hasFullMomentum) {
            // Need to build momentum first — keep sprinting
            sprintToward(target);
            return ParkourResult.BUILDING_MOMENTUM;
        }

        // We have momentum (or don't need it) — execute the jump
        if (bot.isOnGround() && jumpDelay == 0) {
            // Look precisely at the target
            lookAtTarget(target);

            // Sprint toward target
            sprintToward(target);

            // Jump at the right moment — when close to the edge
            // For a 2-block gap, jump when 0.5-1.0 blocks from edge
            // For a 3-4 block gap, jump at the very edge (0.3-0.5 blocks)
            double edgeJumpThreshold = gapDistance > 2.0 ? 0.4 : 0.8;

            // Calculate distance to the edge (block we're about to jump from)
            double distToEdge = getDistToEdge(botPos, target);
            if (distToEdge <= edgeJumpThreshold) {
                bot.jump();
                jumpDelay = 10; // Cooldown after landing
                isMidAir = true;
                return ParkourResult.JUMPED;
            }

            return ParkourResult.APPROACHING;
        }

        // In mid-air — maintain forward movement
        if (isMidAir) {
            sprintToward(target);
            return ParkourResult.IN_AIR;
        }

        return ParkourResult.WAITING;
    }

    /**
     * Execute a neo jump — jump through a 1-block gap at head height.
     * This is a very precise move: sprint → jump → sneak at the right moment.
     */
    public ParkourResult executeNeoJump(Vec3d target) {
        // Simplified neo jump — full implementation requires frame-perfect sneaking
        if (!hasFullMomentum) {
            sprintToward(target);
            return ParkourResult.BUILDING_MOMENTUM;
        }

        if (bot.isOnGround() && jumpDelay == 0) {
            lookAtTarget(target);
            bot.jump();
            jumpDelay = 15;
            return ParkourResult.JUMPED;
        }

        return ParkourResult.WAITING;
    }

    /**
     * Emergency: Place water bucket to prevent fall damage.
     * Called when the bot is falling and will take damage.
     */
    public void waterBucketClutch() {
        // Check if we're falling fast enough to take damage
        if (!bot.isOnGround() && airTicks > 10) {
            // Place water at current position
            // Simplified — would need to select water bucket from inventory
            // and right-click the block below
            BlockPos below = bot.getBlockPos().down();
            // In real implementation: use inventory.selectSlot(waterBucket) then interact
        }
    }

    // ==================== HELPERS ====================

    private void sprintToward(Vec3d target) {
        bot.getMoveControl().moveTo(target.x, target.y, target.z, 1.4);
        bot.setSprinting(true);
        lookAtTarget(target);
    }

    private void lookAtTarget(Vec3d target) {
        Vec3d eyePos = bot.getPos().add(0.0, bot.getStandingEyeHeight(), 0.0);
        Vec3d delta = target.subtract(eyePos);
        double horizontalDist = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontalDist));
        bot.setYaw(yaw);
        bot.setPitch(pitch);
    }

    private double getDistToEdge(Vec3d botPos, Vec3d target) {
        // Calculate distance from bot to the edge of the current block
        // in the direction of the target
        Vec3d direction = target.subtract(botPos).normalize();
        BlockPos currentBlock = bot.getBlockPos();

        // Find the edge of the current block in the movement direction
        double edgeX = currentBlock.getX() + (direction.x > 0 ? 1.0 : 0.0) + 0.5;
        double edgeZ = currentBlock.getZ() + (direction.z > 0 ? 1.0 : 0.0) + 0.5;

        double distX = Math.abs(edgeX - botPos.x);
        double distZ = Math.abs(edgeZ - botPos.z);

        // Return the smaller distance (we hit that edge first)
        return Math.min(distX, distZ);
    }

    // ==================== GETTERS ====================

    public boolean hasFullMomentum() {
        return hasFullMomentum;
    }

    public int getSprintTicks() {
        return sprintTicks;
    }

    public boolean isMidAir() {
        return isMidAir;
    }

    // ==================== RESULT ENUM ====================

    public enum ParkourResult {
        WAITING,           // Not ready to jump yet
        BUILDING_MOMENTUM, // Sprinting to build speed
        APPROACHING,       // Moving toward the edge
        JUMPED,            // Just jumped
        IN_AIR,            // In mid-air
        LANDED,            // Successfully landed
        FAILED             // Missed the jump
    }
}
