package net.companionbot.ai;

import net.companionbot.controller.InputOverride;
import net.companionbot.controller.PlayerController;
import net.companionbot.engine.*;
import net.companionbot.pathfinding.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Central AI brain — the state machine that drives the player controller.
 * Like Baritone's BaritoneProcessManager, it manages tasks and delegates
 * to specialized engines based on the current TaskType.
 */
public class BotBrain {

    private static BotBrain instance;

    // AI state
    private TaskType currentTask = TaskType.IDLE;
    private String taskArgs = "";
    private boolean running = false;

    // Engines
    private final PathExecutor pathExecutor;
    private final MiningEngine miningEngine;
    private final CombatEngine combatEngine;
    private final ParkourEngine parkourEngine;
    private final FollowEngine followEngine;

    // Pathfinding
    private final PathFinder pathFinder;
    private CompletableFuture<Path> pathFuture;
    private final ExecutorService pathfindingThread;

    // Message cooldown (don't spam chat)
    private long lastMessageTick = 0;
    private static final long MESSAGE_COOLDOWN = 40; // 2 seconds

    // Task parameters
    private BlockPos targetPos = null;
    private net.minecraft.entity.Entity targetEntity = null;
    private String miningTarget = "";

    // Auto-defense system
    private TaskType previousTask = TaskType.IDLE;   // Task before combat interrupt
    private String previousTaskArgs = "";
    private LivingEntity threatTarget = null;        // Current threat we're fighting
    private int defenseTicks = 0;                     // Ticks spent in auto-defense
    private int lastDamageTick = -1000;               // Tick when we last took damage
    private float lastHealth = 20f;                   // Health last tick (for damage detection)
    private static final int DEFENSE_TIMEOUT = 200;   // 10 seconds max fighting before resuming
    private static final double THREAT_RANGE = 6.0;   // Range to detect threats
    private static final double SAFE_RANGE = 8.0;     // Range to consider area safe

    private BotBrain() {
        this.pathFinder = new PathFinder();
        this.pathExecutor = new PathExecutor(this);
        this.miningEngine = new MiningEngine(this);
        this.combatEngine = new CombatEngine(this);
        this.parkourEngine = new ParkourEngine(this);
        this.followEngine = new FollowEngine(this);
        this.pathfindingThread = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "CompanionBot-Pathfinder");
            t.setDaemon(true);
            return t;
        });
    }

    public static BotBrain getInstance() {
        if (instance == null) {
            instance = new BotBrain();
        }
        return instance;
    }

    // ── Task Management ──

    /**
     * Start a new task. Cancels any current task.
     */
    public void startTask(TaskType task, String args) {
        cancelCurrentTask();
        this.currentTask = task;
        this.taskArgs = args;
        this.running = true;

        PlayerController ctrl = PlayerController.getInstance();
        ctrl.startControl();
        InputOverride.getInstance().enable();

        sendMsg("Started task: " + task.name().toLowerCase() + (args.isEmpty() ? "" : " " + args));

        // Initialize task-specific state
        switch (task) {
            case MINE -> miningEngine.start(args);
            case PVP -> combatEngine.start();
            case PARKOUR -> parkourEngine.start(args);
            case FOLLOW -> followEngine.start();
            case GOTO -> {
                // args should be "x y z" — will be set separately via setTargetPos
                if (targetPos != null) {
                    calculatePathAsync(targetPos);
                }
            }
            default -> {}
        }
    }

    /**
     * Cancel the current task and return player control.
     */
    public void cancelCurrentTask() {
        if (pathFuture != null && !pathFuture.isDone()) {
            pathFuture.cancel(true);
            pathFuture = null;
        }

        pathExecutor.stop();
        miningEngine.stop();
        combatEngine.stop();
        parkourEngine.stop();
        followEngine.stop();

        currentTask = TaskType.IDLE;
        taskArgs = "";
        targetPos = null;
        targetEntity = null;
        miningTarget = "";
        running = false;

        PlayerController.getInstance().stopControl();
        InputOverride.getInstance().disable();
    }

    /**
     * Emergency stop — immediately halt everything.
     */
    public void emergencyStop() {
        cancelCurrentTask();
        sendMsg("EMERGENCY STOP - All tasks cancelled");
    }

    // ── Main Tick ──

    /**
     * Main AI tick — called every client tick from the mixin.
     * Handles auto-defense, auto-eat, then delegates to task engines.
     */
    public void tick() {
        if (!running) return;

        ClientPlayerEntity player = PlayerController.getInstance().getPlayer();
        if (player == null || player.isDead()) {
            cancelCurrentTask();
            sendMsg("Player is dead or null — stopping");
            return;
        }

        // ── Damage Detection ──
        float currentHealth = player.getHealth();
        if (currentHealth < lastHealth - 0.5f) {
            // We took damage!
            lastDamageTick = (int) (MinecraftClient.getInstance().world != null
                ? MinecraftClient.getInstance().world.getTime() : 0);
            forceMsg("§cTook damage! HP: " + String.format("%.0f", currentHealth));
        }
        lastHealth = currentHealth;

        // ── Auto-Eat ──
        if (PlayerController.getInstance().getHunger() < 8) {
            int foodSlot = PlayerController.getInstance().findFood();
            if (foodSlot >= 0) {
                PlayerController.getInstance().setHeldSlot(foodSlot);
                PlayerController.getInstance().useItem();
            }
        }

        // ── Auto-Defense System ──
        // If we're NOT in PvP mode and we detect a threat, interrupt to fight
        if (currentTask != TaskType.PVP && currentTask != TaskType.RETREAT) {
            LivingEntity threat = detectThreat(player);

            if (threat != null) {
                // We have a threat — enter auto-defense mode
                if (currentTask != TaskType.AUTO_DEFEND) {
                    // Save current task to resume later
                    previousTask = currentTask;
                    previousTaskArgs = taskArgs;
                    currentTask = TaskType.AUTO_DEFEND;
                    threatTarget = threat;
                    defenseTicks = 0;
                    forceMsg("§cThreat detected: " + threat.getName().getString() + " — fighting back!");
                }
            }
        }

        // ── Tick Current Task ──
        switch (currentTask) {
            case IDLE -> tickIdle();
            case FOLLOW -> followEngine.tick();
            case GOTO -> tickGoto();
            case MINE -> miningEngine.tick();
            case PVP -> combatEngine.tick();
            case PARKOUR -> parkourEngine.tick();
            case RETREAT -> tickRetreat();
            case AUTO_DEFEND -> tickAutoDefend(player);
            default -> {
                sendMsg("Unknown task type, stopping");
                cancelCurrentTask();
            }
        }

        // Apply controller state
        PlayerController.getInstance().tick();
    }

    // ── Threat Detection ──

    /**
     * Detect nearby threats — hostile mobs targeting us or players attacking us.
     * Returns the closest threat, or null if area is safe.
     */
    private LivingEntity detectThreat(ClientPlayerEntity player) {
        // Check if we recently took damage (within 3 seconds)
        long currentTick = MinecraftClient.getInstance().world != null
            ? MinecraftClient.getInstance().world.getTime() : 0;
        boolean recentlyDamaged = (currentTick - lastDamageTick) < 60; // 3 seconds

        // Find nearby hostile mobs
        LivingEntity closestThreat = null;
        double closestDist = recentlyDamaged ? THREAT_RANGE + 2 : THREAT_RANGE;

        for (LivingEntity entity : player.getWorld().getEntitiesByClass(
                LivingEntity.class, player.getBoundingBox().expand(THREAT_RANGE + 2), e -> true)) {

            if (entity == player) continue;
            if (!entity.isAlive()) continue;

            double dist = entity.squaredDistanceTo(player);

            // Threat conditions:
            // 1. Hostile mob that's targeting us
            if (entity instanceof MobEntity mob && mob.getTarget() == player) {
                if (dist < closestDist * closestDist) {
                    closestDist = Math.sqrt(dist);
                    closestThreat = entity;
                }
            }
            // 2. Any mob that recently hurt us (even if not targeting yet)
            else if (recentlyDamaged && entity instanceof MobEntity mob
                     && dist < (THREAT_RANGE + 2) * (THREAT_RANGE + 2)) {
                // Be more cautious — any mob near us when we took damage
                if (closestThreat == null || dist < closestThreat.squaredDistanceTo(player)) {
                    closestThreat = entity;
                    closestDist = Math.sqrt(dist);
                }
            }
        }

        return closestThreat;
    }

    /**
     * Auto-defense tick — fight the threat, then resume previous task.
     */
    private void tickAutoDefend(ClientPlayerEntity player) {
        defenseTicks++;

        // Check if threat is gone
        if (threatTarget == null || !threatTarget.isAlive()
            || threatTarget.squaredDistanceTo(player) > SAFE_RANGE * SAFE_RANGE) {
            // Threat eliminated or fled — resume previous task
            resumePreviousTask();
            return;
        }

        // Check if we've been fighting too long
        if (defenseTicks > DEFENSE_TIMEOUT) {
            forceMsg("§eDefense timeout — resuming task");
            resumePreviousTask();
            return;
        }

        // Check if health is critically low
        if (player.getHealth() < 5.0f) {
            forceMsg("§cLow HP during defense — retreating!");
            previousTask = currentTask;
            previousTaskArgs = taskArgs;
            startTask(TaskType.RETREAT, "");
            return;
        }

        // Fight the threat using combat engine logic
        PlayerController ctrl = PlayerController.getInstance();

        // Look at the threat
        ctrl.lookAtPosition(threatTarget.getEyePos());

        // Select best weapon
        int weaponSlot = ctrl.findBestWeapon();
        if (weaponSlot >= 0) {
            ctrl.setHeldSlot(weaponSlot);
        }

        double dist = player.getPos().distanceTo(threatTarget.getPos());

        if (dist > 3.5) {
            // Too far — close distance
            ctrl.sprintForward();
            if (ctrl.isOnGround()) {
                ctrl.jump();
            }
        } else {
            // In range — circle strafe and attack
            if (defenseTicks % 20 < 10) {
                ctrl.strafeRight(0.6f);
            } else {
                ctrl.strafeLeft(0.6f);
            }
            ctrl.moveForward(0.3f);

            // Attack with crit timing
            if (!player.isOnGround() && player.getVelocity().y < 0) {
                // Falling — crit hit!
                ctrl.attack();
                MinecraftClient client = MinecraftClient.getInstance();
                if (client.interactionManager != null) {
                    client.interactionManager.attackEntity(player, threatTarget);
                }
            } else if (player.isOnGround()) {
                // Jump to set up crit
                ctrl.jump();
                ctrl.attack();
            }
        }
    }

    /**
     * Resume the previous task after auto-defense.
     */
    private void resumePreviousTask() {
        threatTarget = null;
        defenseTicks = 0;

        if (previousTask != TaskType.IDLE && previousTask != TaskType.AUTO_DEFEND) {
            forceMsg("§aThreat eliminated — resuming " + previousTask.name().toLowerCase());
            TaskType resume = previousTask;
            String args = previousTaskArgs;
            previousTask = TaskType.IDLE;
            previousTaskArgs = "";
            // Restart the previous task
            startTask(resume, args);
        } else {
            currentTask = TaskType.IDLE;
            previousTask = TaskType.IDLE;
            previousTaskArgs = "";
            cancelCurrentTask();
        }
    }

    private void tickIdle() {
        // Do nothing — just stay put
        PlayerController.getInstance().stopMoving();
    }

    private void tickGoto() {
        if (targetPos == null) {
            sendMsg("No target position set");
            cancelCurrentTask();
            return;
        }

        // Check if we've arrived
        Vec3d playerPos = PlayerController.getInstance().getPlayerPos();
        double dist = playerPos.distanceTo(Vec3d.ofCenter(targetPos));
        if (dist < 2.0) {
            sendMsg("Arrived at destination!");
            cancelCurrentTask();
            return;
        }

        // If we have a path, execute it
        if (pathExecutor.hasPath()) {
            pathExecutor.tick();
            return;
        }

        // If we're waiting for a path, wait
        if (pathFuture != null && !pathFuture.isDone()) {
            // Still calculating — just wait
            return;
        }

        // Need a new path
        calculatePathAsync(targetPos);
    }

    private void tickRetreat() {
        // Run away from current position — move to higher ground or safe area
        // Simple: just sprint in the opposite direction of the nearest threat
        PlayerController.getInstance().sprintForward();
        PlayerController.getInstance().jump();

        // After 3 seconds of running, stop retreating
        if (PlayerController.getInstance().getHealth() > 10) {
            sendMsg("Safe enough, stopping retreat");
            cancelCurrentTask();
        }
    }

    // ── Pathfinding ──

    /**
     * Calculate a path asynchronously on the pathfinding thread.
     */
    public void calculatePathAsync(BlockPos destination) {
        ClientPlayerEntity player = PlayerController.getInstance().getPlayer();
        if (player == null) return;

        BlockPos start = player.getBlockPos();

        pathFuture = CompletableFuture.supplyAsync(() -> {
            try {
                return pathFinder.findPath(start, destination);
            } catch (Exception e) {
                return null;
            }
        }, pathfindingThread);

        pathFuture.thenAccept(path -> {
            if (path != null && !path.isEmpty()) {
                MinecraftClient.getInstance().execute(() -> {
                    pathExecutor.setPath(path);
                });
            } else {
                MinecraftClient.getInstance().execute(() -> {
                    sendMsg("No path found to " + destination.toShortString());
                    if (currentTask == TaskType.GOTO) {
                        cancelCurrentTask();
                    }
                });
            }
        });
    }

    // ── Getters ──

    public TaskType getCurrentTask() {
        return currentTask;
    }

    public boolean isRunning() {
        return running;
    }

    public PathFinder getPathFinder() {
        return pathFinder;
    }

    public PathExecutor getPathExecutor() {
        return pathExecutor;
    }

    public MiningEngine getMiningEngine() {
        return miningEngine;
    }

    public CombatEngine getCombatEngine() {
        return combatEngine;
    }

    public ParkourEngine getParkourEngine() {
        return parkourEngine;
    }

    public FollowEngine getFollowEngine() {
        return followEngine;
    }

    public BlockPos getTargetPos() {
        return targetPos;
    }

    public void setTargetPos(BlockPos pos) {
        this.targetPos = pos;
    }

    public net.minecraft.entity.Entity getTargetEntity() {
        return targetEntity;
    }

    public void setTargetEntity(net.minecraft.entity.Entity entity) {
        this.targetEntity = entity;
    }

    public String getMiningTarget() {
        return miningTarget;
    }

    public void setMiningTarget(String target) {
        this.miningTarget = target;
    }

    public String getTaskArgs() {
        return taskArgs;
    }

    // ── Status ──

    /**
     * Get a status string for the /bot status command.
     */
    public String getStatus() {
        if (!running) {
            return "Idle — no active task";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Task: ").append(currentTask.name().toLowerCase());
        if (!taskArgs.isEmpty()) {
            sb.append(" (").append(taskArgs).append(")");
        }

        Vec3d pos = PlayerController.getInstance().getPlayerPos();
        sb.append(" | Pos: ").append(String.format("%.0f, %.0f, %.0f", pos.x, pos.y, pos.z));
        sb.append(" | HP: ").append(String.format("%.0f/%.0f",
            PlayerController.getInstance().getHealth(), 20.0));

        if (pathExecutor.hasPath()) {
            sb.append(" | Path: ").append(pathExecutor.getPathProgress());
        }

        return sb.toString();
    }

    // ── Chat Messages ──

    /**
     * Send a message to the player's chat. Respects cooldown to avoid spam.
     */
    public void sendMsg(String message) {
        long currentTick = MinecraftClient.getInstance().world != null
            ? MinecraftClient.getInstance().world.getTime() : 0;

        if (currentTick - lastMessageTick < MESSAGE_COOLDOWN && !message.contains("EMERGENCY")) {
            return;
        }
        lastMessageTick = currentTick;

        MinecraftClient.getInstance().execute(() -> {
            if (MinecraftClient.getInstance().player != null) {
                MinecraftClient.getInstance().player.sendMessage(
                    Text.literal("§b[CompanionBot] §r" + message), false);
            }
        });
    }

    /**
     * Force send a message ignoring cooldown.
     */
    public void forceMsg(String message) {
        MinecraftClient.getInstance().execute(() -> {
            if (MinecraftClient.getInstance().player != null) {
                MinecraftClient.getInstance().player.sendMessage(
                    Text.literal("§b[CompanionBot] §r" + message), false);
            }
        });
    }
}
