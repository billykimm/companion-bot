package net.companionbot.engine;

import net.companionbot.ai.BotBrain;
import net.companionbot.controller.PlayerController;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.Comparator;

/**
 * Follow engine — follows the closest player or a specific entity.
 * Maintains a comfortable distance and re-pathfinds if the target moves.
 */
public class FollowEngine {

    private final BotBrain brain;
    private Entity followTarget = null;
    private int rePathCooldown = 0;
    private static final double FOLLOW_DISTANCE = 3.0;  // Stop when this close
    private static final double MAX_FOLLOW_DIST = 20.0;   // Re-pathfind if this far
    private static final int REPATH_INTERVAL = 40;         // Re-path every 2 seconds

    public FollowEngine(BotBrain brain) {
        this.brain = brain;
    }

    public void start() {
        followTarget = null;
        brain.sendMsg("Follow mode — looking for players to follow");
    }

    public void stop() {
        followTarget = null;
    }

    // ── Main Tick ──

    public void tick() {
        ClientPlayerEntity player = PlayerController.getInstance().getPlayer();
        if (player == null) return;

        PlayerController ctrl = PlayerController.getInstance();

        // Find target if we don't have one
        if (followTarget == null || !followTarget.isAlive()) {
            followTarget = findNearestPlayer(player);
            if (followTarget == null) {
                brain.sendMsg("No players to follow");
                ctrl.stopMoving();
                return;
            }
            brain.sendMsg("Following: " + followTarget.getName().getString());
        }

        double dist = player.getPos().distanceTo(followTarget.getPos());

        // Close enough — stop moving
        if (dist < FOLLOW_DISTANCE) {
            ctrl.stopMoving();
            return;
        }

        // Too far — re-pathfind
        if (dist > MAX_FOLLOW_DIST) {
            rePathCooldown--;
            if (rePathCooldown <= 0) {
                brain.calculatePathAsync(followTarget.getBlockPos());
                rePathCooldown = REPATH_INTERVAL;
            }
        }

        // Walk towards target
        ctrl.lookAtPosition(followTarget.getPos());
        if (dist > FOLLOW_DISTANCE * 2) {
            ctrl.sprintForward();
        } else {
            ctrl.moveForward(0.8f);
        }

        // Jump over obstacles
        if (ctrl.isOnGround() && isObstructed(player)) {
            ctrl.jump();
        }
    }

    // ── Helpers ──

    private Entity findNearestPlayer(ClientPlayerEntity self) {
        return self.getWorld().getPlayers().stream()
            .filter(p -> p != self && p.isAlive())
            .min(Comparator.comparingDouble(p -> p.squaredDistanceTo(self)))
            .orElse(null);
    }

    private boolean isObstructed(ClientPlayerEntity player) {
        // Check if the block ahead is solid
        var ahead = player.getBlockPos().offset(player.getHorizontalFacing());
        return !player.getWorld().getBlockState(ahead).isAir();
    }
}
