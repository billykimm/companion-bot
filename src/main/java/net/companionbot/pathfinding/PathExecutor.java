package net.companionbot.pathfinding;

import net.companionbot.entity.BotEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Executes a calculated path by moving the BotEntity through each step.
 *
 * Handles:
 * - Walking to target positions
 * - Jumping when needed
 * - Sprinting for parkour
 * - Breaking/placing blocks along the path
 * - Re-snap to path if the bot gets bumped off
 */
public class PathExecutor {

    private final BotEntity bot;
    private Path currentPath;
    private boolean isExecuting = false;

    // Tolerance for "close enough" to a waypoint
    private static final double WAYPOINT_TOLERANCE = 0.5;
    // How far off-path before we need to recalculate
    private static final double REPATH_THRESHOLD = 2.0;

    public PathExecutor(BotEntity bot) {
        this.bot = bot;
    }

    /**
     * Start executing a path.
     */
    public void execute(Path path) {
        this.currentPath = path;
        this.isExecuting = true;
    }

    /**
     * Stop executing.
     */
    public void stop() {
        this.isExecuting = false;
        this.currentPath = null;
        // Reset bot movement
        bot.getMoveControl().moveTo(bot.getX(), bot.getY(), bot.getZ(), 0);
    }

    /**
     * Tick the executor — call every game tick.
     * Returns true if still executing, false if path is complete.
     */
    public boolean tick() {
        if (!isExecuting || currentPath == null || currentPath.isFinished()) {
            isExecuting = false;
            return false;
        }

        MovementOption current = currentPath.current();
        if (current == null) {
            isExecuting = false;
            return false;
        }

        BlockPos target = current.destination;
        Vec3d targetVec = new Vec3d(target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
        Vec3d botPos = bot.getPos();
        double distance = botPos.distanceTo(targetVec);

        // Execute movement based on type
        MovementType type = current.type;
        if (type == MovementType.WALK || type == MovementType.WALK_DIAGONAL) {
            executeWalk(targetVec, distance);
        } else if (type == MovementType.JUMP_UP) {
            executeJumpUp(targetVec, distance);
        } else if (type == MovementType.DROP_DOWN) {
            executeDropDown(targetVec, distance);
        } else if (type == MovementType.PARKOUR_JUMP) {
            executeParkourJump(targetVec, distance);
        } else if (type == MovementType.PILLAR_JUMP) {
            executePillarJump(target);
        } else if (type == MovementType.BRIDGE) {
            executeBridge(target);
        } else if (type == MovementType.BLOCK_BREAK) {
            executeBlockBreak(target);
        } else if (type == MovementType.LADDER_CLIMB) {
            executeLadderClimb(targetVec, distance);
        } else if (type == MovementType.SPRINT) {
            executeSprint(targetVec, distance);
        } else {
            executeWalk(targetVec, distance);
        }

        // Check if we've reached the waypoint
        if (distance < WAYPOINT_TOLERANCE) {
            currentPath.advance();
        }

        // Check if we're too far off-path (might need recalculation)
        if (distance > REPATH_THRESHOLD && bot.canRecalcPath()) {
            bot.setPathRecalcCooldown(40); // Don't spam recalc
            return true; // Signal to the brain that we might need a new path
        }

        return true;
    }

    // ==================== MOVEMENT EXECUTORS ====================

    private void executeWalk(Vec3d target, double distance) {
        // Use Minecraft's built-in move control to walk toward target
        bot.getMoveControl().moveTo(target.x, target.y, target.z, 1.0);
        // Look toward target
        lookAt(target);
    }

    private void executeSprint(Vec3d target, double distance) {
        bot.getMoveControl().moveTo(target.x, target.y, target.z, 1.4); // Sprint speed
        bot.setSprinting(true);
        lookAt(target);
    }

    private void executeJumpUp(Vec3d target, double distance) {
        bot.getMoveControl().moveTo(target.x, target.y, target.z, 1.0);
        if (bot.isOnGround() && distance < 1.5) {
            bot.jump();
        }
        lookAt(target);
    }

    private void executeDropDown(Vec3d target, double distance) {
        bot.getMoveControl().moveTo(target.x, target.y, target.z, 1.0);
        lookAt(target);
    }

    private void executeParkourJump(Vec3d target, double distance) {
        // Sprint toward the edge
        bot.getMoveControl().moveTo(target.x, target.y, target.z, 1.4);
        bot.setSprinting(true);
        lookAt(target);

        // Jump when close to the edge (at the right moment)
        if (bot.isOnGround() && distance < 2.5) {
            bot.jump();
            bot.setParkourCooldown(10);
        }
    }

    private void executePillarJump(BlockPos target) {
        // Place a block beneath us and jump
        // This is simplified — real implementation would use item from inventory
        if (bot.isOnGround()) {
            bot.jump();
        }
        bot.getMoveControl().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
    }

    private void executeBridge(BlockPos target) {
        // Place a block ahead and walk onto it
        // Simplified — real implementation places from inventory
        bot.getMoveControl().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 0.5);
        lookAt(new Vec3d(target.getX() + 0.5, target.getY(), target.getZ() + 0.5));
    }

    private void executeBlockBreak(BlockPos target) {
        // Face the block and "mine" it
        lookAt(new Vec3d(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5));
        // Simplified — real implementation would break the block over time
        // and add it to inventory
    }

    private void executeLadderClimb(Vec3d target, double distance) {
        bot.getMoveControl().moveTo(target.x, target.y, target.z, 1.0);
        // On ladders, we need to hold jump to climb up
        if (target.y > bot.getY()) {
            bot.jump();
        }
    }

    // ==================== HELPERS ====================

    private void lookAt(Vec3d target) {
        Vec3d eyePos = bot.getPos().add(0.0, bot.getStandingEyeHeight(), 0.0);
        Vec3d delta = target.subtract(eyePos);
        double horizontalDist = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontalDist));
        bot.setYaw(yaw);
        bot.setPitch(pitch);
    }

    // ==================== GETTERS ====================

    public boolean isExecuting() {
        return isExecuting;
    }

    public Path getCurrentPath() {
        return currentPath;
    }
}
