package net.companionbot.engine;

import net.companionbot.ai.BotBrain;
import net.companionbot.controller.InputState;
import net.companionbot.controller.PlayerController;
import net.companionbot.pathfinding.*;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Executes a path step-by-step by controlling the player's movement inputs.
 * Like Baritone's MovementHandler, it converts path nodes into WASD + mouse inputs.
 */
public class PathExecutor {

    private final BotBrain brain;
    private Path path;
    private int stepIndex;
    private boolean pathComplete = true;

    // Tolerance for reaching a waypoint (in blocks)
    private static final double WAYPOINT_TOLERANCE = 0.8;
    // Distance to trigger re-pathing
    private static final double REPATH_THRESHOLD = 3.0;
    // Stuck detection
    private Vec3d lastPos = Vec3d.ZERO;
    private int stuckTicks = 0;
    private static final int MAX_STUCK_TICKS = 60; // 3 seconds

    public PathExecutor(BotBrain brain) {
        this.brain = brain;
    }

    /**
     * Set a new path to execute.
     */
    public void setPath(Path path) {
        this.path = path;
        this.stepIndex = 0;
        this.pathComplete = false;
        this.stuckTicks = 0;
        this.lastPos = PlayerController.getInstance().getPlayerPos();
        brain.sendMsg("Following path (" + path.length() + " steps)");
    }

    /**
     * Stop executing the current path.
     */
    public void stop() {
        this.path = null;
        this.stepIndex = 0;
        this.pathComplete = true;
    }

    public boolean hasPath() {
        return path != null && !pathComplete;
    }

    /**
     * Get a string representing path progress.
     */
    public String getPathProgress() {
        if (path == null) return "none";
        return stepIndex + "/" + path.length();
    }

    /**
     * Tick the path executor — move towards the current waypoint.
     */
    public void tick() {
        if (path == null || pathComplete) return;

        PlayerController ctrl = PlayerController.getInstance();
        ClientPlayerEntity player = ctrl.getPlayer();
        if (player == null) return;

        // Check if path is complete
        if (stepIndex >= path.length()) {
            pathComplete = true;
            ctrl.stopMoving();
            brain.sendMsg("Path complete!");
            return;
        }

        // Get current target step
        MovementOption step = path.getStep(stepIndex);
        BlockPos target = step.destination();
        Vec3d targetCenter = Vec3d.ofCenter(target);

        // Check stuck detection
        Vec3d currentPos = ctrl.getPlayerPos();
        if (currentPos.distanceTo(lastPos) < 0.05) {
            stuckTicks++;
            if (stuckTicks >= MAX_STUCK_TICKS) {
                brain.sendMsg("Stuck! Re-pathing...");
                brain.calculatePathAsync(path.getEnd());
                stop();
                return;
            }
        } else {
            stuckTicks = 0;
            lastPos = currentPos;
        }

        // Calculate distance to target
        double horizontalDist = Math.sqrt(
            Math.pow(currentPos.x - (target.getX() + 0.5), 2) +
            Math.pow(currentPos.z - (target.getZ() + 0.5), 2)
        );
        double verticalDist = Math.abs(currentPos.y - target.getY());

        // Look at the target
        ctrl.lookAtPosition(targetCenter);

        // Execute movement based on type
        executeMovement(step, horizontalDist, verticalDist, ctrl);

        // Check if we've reached the waypoint
        if (horizontalDist < WAYPOINT_TOLERANCE && verticalDist < 1.5) {
            stepIndex++;
        }
    }

    /**
     * Execute movement based on the movement type of the current step.
     */
    private void executeMovement(MovementOption step, double hDist, double vDist, PlayerController ctrl) {
        MovementType type = step.type();
        InputState input = ctrl.getInputState();

        switch (type) {
            case WALK -> {
                ctrl.moveForward(hDist > 2.0 ? 1.0f : 0.5f);
            }
            case SPRINT -> {
                ctrl.sprintForward();
            }
            case JUMP_UP -> {
                ctrl.moveForward(1.0f);
                if (ctrl.isOnGround()) {
                    ctrl.jump();
                }
            }
            case DROP_DOWN -> {
                ctrl.moveForward(0.3f);
                // Just walk off the edge slowly
            }
            case LADDER_CLIMB -> {
                // Look at ladder and move forward + jump to climb
                ctrl.moveForward(1.0f);
                ctrl.jump();
            }
            case WATER_SWIM -> {
                ctrl.moveForward(1.0f);
                ctrl.jump();
            }
            case PARKOUR_JUMP -> {
                executeParkourJump(ctrl);
            }
            case PILLAR_JUMP -> {
                executePillarJump(ctrl);
            }
            case BRIDGE -> {
                executeBridge(ctrl);
            }
            case BLOCK_BREAK -> {
                executeBlockBreak(step, ctrl);
            }
            case COMBAT_DODGE -> {
                ctrl.strafeLeft(1.0f);
                ctrl.sprint(true);
            }
            case COMBAT_ATTACK -> {
                ctrl.moveForward(1.0f);
                ctrl.attack();
            }
            default -> {
                ctrl.moveForward(1.0f);
            }
        }
    }

    /**
     * Execute a parkour jump — sprint and time the jump at the edge.
     */
    private void executeParkourJump(PlayerController ctrl) {
        ctrl.sprintForward();

        // Jump timing: jump when near the edge for maximum distance
        if (ctrl.isOnGround()) {
            // Check if we're close to the edge (heuristic)
            ClientPlayerEntity player = ctrl.getPlayer();
            if (player != null) {
                Vec3d pos = player.getPos();
                // Simple edge detection — if the block ahead is air, jump
                double aheadX = pos.x + Math.sin(-Math.toRadians(player.getYaw())) * 0.5;
                double aheadZ = pos.z + Math.cos(-Math.toRadians(player.getYaw())) * 0.5;
                BlockPos ahead = BlockPos.ofFloored(new Vec3d(aheadX, pos.y - 1, aheadZ));
                if (player.getWorld().getBlockState(ahead).isAir()) {
                    ctrl.jump();
                }
            }
        }
    }

    /**
     * Execute a pillar jump — jump and place block underneath.
     */
    private void executePillarJump(PlayerController ctrl) {
        if (ctrl.isOnGround()) {
            ctrl.jump();
            // Block placement happens in the next tick when we're slightly above
        } else {
            ctrl.sneak(true);
            // Try to place block below
            ctrl.useItem();
        }
    }

    /**
     * Execute bridge building — sneak and place blocks while walking backward.
     */
    private void executeBridge(PlayerController ctrl) {
        ctrl.moveBackward(0.3f);
        ctrl.sneak(true);
        // Place block at edge
        ctrl.useItem();
    }

    /**
     * Execute block breaking — look at block and hold attack.
     */
    private void executeBlockBreak(MovementOption step, PlayerController ctrl) {
        BlockPos target = step.destination();
        ctrl.lookAtBlock(target);

        // Find best tool
        ClientPlayerEntity player = ctrl.getPlayer();
        if (player != null) {
            var state = player.getWorld().getBlockState(target);
            int toolSlot = ctrl.findBestToolForBlock(state);
            if (toolSlot >= 0) {
                ctrl.setHeldSlot(toolSlot);
            }
        }

        // Hold attack to break the block
        ctrl.attack();
    }
}
