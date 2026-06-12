package net.companionbot.engine;

import net.companionbot.ai.BotBrain;
import net.companionbot.controller.PlayerController;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Parkour engine — performs sprint-jumps, gap traversal, and clutch moves.
 * Like Baritone's parkour module but more aggressive and feature-rich.
 */
public class ParkourEngine {

    private final BotBrain brain;
    private ParkourState state = ParkourState.IDLE;
    private int jumpTicks = 0;          // Ticks since last jump
    private int sprintTicks = 0;        // Ticks sprinting (for momentum)
    private boolean hasMomentum = false; // Full sprint momentum (10+ ticks)
    private BlockPos landingTarget = null;
    private int gapSize = 0;

    // Water bucket clutch state
    private boolean clutchingWater = false;
    private int clutchTimer = 0;

    private enum ParkourState {
        IDLE,
        APPROACHING,  // Sprinting towards the gap
        JUMPING,      // In the air, crossing the gap
        LANDING,      // Landing on the other side
        CLUTCHING     // Water bucket clutch
    }

    // Sprint momentum thresholds (in ticks)
    private static final int FULL_MOMENTUM_TICKS = 10;
    private static final int PARTIAL_MOMENTUM_TICKS = 5;

    // Gap distance thresholds
    private static final double GAP_2_MIN = 2.0;
    private static final double GAP_3_MIN = 3.0;
    private static final double GAP_4_MIN = 4.0;
    private static final double MAX_GAP = 4.5;

    public ParkourEngine(BotBrain brain) {
        this.brain = brain;
    }

    public void start(String args) {
        brain.sendMsg("Parkour mode active");
        state = ParkourState.APPROACHING;
        sprintTicks = 0;
        hasMomentum = false;
    }

    public void stop() {
        state = ParkourState.IDLE;
        clutchingWater = false;
    }

    // ── Main Tick ──

    public void tick() {
        ClientPlayerEntity player = PlayerController.getInstance().getPlayer();
        if (player == null) return;

        PlayerController ctrl = PlayerController.getInstance();

        // Track sprint momentum
        if (ctrl.getInputState().sprinting) {
            sprintTicks++;
            hasMomentum = sprintTicks >= FULL_MOMENTUM_TICKS;
        } else {
            sprintTicks = 0;
            hasMomentum = false;
        }

        switch (state) {
            case IDLE -> tickIdle(ctrl);
            case APPROACHING -> tickApproaching(player, ctrl);
            case JUMPING -> tickJumping(player, ctrl);
            case LANDING -> tickLanding(player, ctrl);
            case CLUTCHING -> tickClutching(player, ctrl);
        }
    }

    private void tickIdle(PlayerController ctrl) {
        // Auto-detect parkour opportunities
        ClientPlayerEntity player = ctrl.getPlayer();
        if (player == null) return;

        // Check if there's a gap ahead
        BlockPos lookTarget = getBlockLookingAt(player, 5);
        if (lookTarget != null) {
            // Check if the path ahead has a gap
            BlockPos ahead = player.getBlockPos().offset(player.getHorizontalFacing(), 3);
            if (player.getWorld().getBlockState(ahead).isAir() &&
                player.getWorld().getBlockState(ahead.down()).isAir()) {
                // Gap detected — try to parkour
                state = ParkourState.APPROACHING;
                ctrl.sprintForward();
            }
        }

        // Check for long fall — water bucket clutch
        if (!player.isOnGround() && player.getVelocity().y < -0.5) {
            startWaterBucketClutch(ctrl);
        }
    }

    private void tickApproaching(ClientPlayerEntity player, PlayerController ctrl) {
        ctrl.sprintForward();

        // Build momentum
        if (!hasMomentum) {
            return; // Keep sprinting to build momentum
        }

        // Check if we're at the edge
        BlockPos feetPos = player.getBlockPos();
        BlockPos ahead = feetPos.offset(player.getHorizontalFacing());

        if (player.getWorld().getBlockState(ahead).isAir() &&
            player.getWorld().getBlockState(ahead.down()).isAir()) {
            // At the edge — JUMP!
            ctrl.jump();
            jumpTicks = 0;
            state = ParkourState.JUMPING;
            brain.sendMsg("Parkour jump!");
        }
    }

    private void tickJumping(ClientPlayerEntity player, PlayerController ctrl) {
        jumpTicks++;

        // Keep sprinting forward in the air
        ctrl.sprintForward();

        // Check for water bucket clutch (falling too far)
        if (player.getVelocity().y < -0.8 && player.fallDistance > 3) {
            startWaterBucketClutch(ctrl);
            return;
        }

        // Check if we've landed
        if (player.isOnGround() && jumpTicks > 5) {
            state = ParkourState.LANDING;
            brain.sendMsg("Landed!");
        }

        // Safety timeout
        if (jumpTicks > 60) { // 3 seconds in air
            brain.sendMsg("Parkour failed — in air too long");
            startWaterBucketClutch(ctrl);
        }
    }

    private void tickLanding(ClientPlayerEntity player, PlayerController ctrl) {
        ctrl.moveForward(0.5f); // Walk forward briefly to secure landing
        jumpTicks = 0;
        sprintTicks = 0;
        state = ParkourState.IDLE;
    }

    // ── Water Bucket Clutch ──

    private void startWaterBucketClutch(PlayerController ctrl) {
        clutchingWater = true;
        clutchTimer = 0;
        state = ParkourState.CLUTCHING;

        // Find water bucket in hotbar
        ClientPlayerEntity player = ctrl.getPlayer();
        if (player != null) {
            for (int i = 0; i < 9; i++) {
                var stack = player.getInventory().getStack(i);
                if (stack.getItem() == net.minecraft.item.Items.WATER_BUCKET) {
                    ctrl.setHeldSlot(i);
                    break;
                }
            }
        }

        brain.sendMsg("Water bucket clutch!");
    }

    private void tickClutching(ClientPlayerEntity player, PlayerController ctrl) {
        clutchTimer++;

        // Look straight down
        ctrl.lookAt(player.getYaw(), 90f);

        // Place water just before landing (3 ticks before impact)
        if (clutchTimer >= 2 && player.getVelocity().y < -0.3) {
            ctrl.useItem(); // Place water
            brain.sendMsg("Water placed!");

            // After landing, pick up water
            if (player.isOnGround()) {
                ctrl.useItem(); // Pick up water
                clutchingWater = false;
                state = ParkourState.LANDING;
            }
        }

        // Safety timeout
        if (clutchTimer > 100) {
            clutchingWater = false;
            state = ParkourState.IDLE;
        }
    }

    // ── Neo Jump ──

    /**
     * Perform a neo jump — jump at the last possible tick for maximum distance.
     * This is a 2-block jump done at the very edge of a block.
     */
    public void performNeoJump(PlayerController ctrl) {
        ClientPlayerEntity player = ctrl.getPlayer();
        if (player == null) return;

        // Sprint to build momentum
        ctrl.sprintForward();

        // Wait until the very last moment to jump
        if (player.isOnGround()) {
            // Check if we're at the absolute edge
            Vec3d pos = player.getPos();
            double fractionalX = pos.x - Math.floor(pos.x);
            double fractionalZ = pos.z - Math.floor(pos.z);

            // Jump when we're very close to the edge
            boolean atEdge = fractionalX > 0.6 || fractionalX < 0.4 ||
                            fractionalZ > 0.6 || fractionalZ < 0.4;

            if (atEdge && hasMomentum) {
                ctrl.jump();
            }
        }
    }

    // ── Helpers ──

    private BlockPos getBlockLookingAt(ClientPlayerEntity player, int maxDist) {
        var result = player.raycast(maxDist, 0, false);
        if (result != null && result.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK) {
            return ((net.minecraft.util.hit.BlockHitResult) result).getBlockPos();
        }
        return null;
    }

    /**
     * Calculate the maximum jump distance with current momentum.
     */
    public double getMaxJumpDistance() {
        if (hasMomentum) return 4.0;    // Full sprint: 4 blocks
        if (sprintTicks >= PARTIAL_MOMENTUM_TICKS) return 3.0; // Partial: 3 blocks
        return 2.0; // Standing: 2 blocks
    }
}
