package net.companionbot.ai;

import net.companionbot.controller.InputOverride;
import net.companionbot.controller.PlayerController;
import net.companionbot.engine.*;
import net.companionbot.pathfinding.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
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
     * Delegates to the appropriate engine based on current task.
     */
    public void tick() {
        if (!running) return;

        ClientPlayerEntity player = PlayerController.getInstance().getPlayer();
        if (player == null || player.isDead()) {
            cancelCurrentTask();
            sendMsg("Player is dead or null — stopping");
            return;
        }

        // Auto-eat if hungry
        if (PlayerController.getInstance().getHunger() < 8) {
            int foodSlot = PlayerController.getInstance().findFood();
            if (foodSlot >= 0) {
                PlayerController.getInstance().setHeldSlot(foodSlot);
                PlayerController.getInstance().useItem();
            }
        }

        // Tick the current task engine
        switch (currentTask) {
            case IDLE -> tickIdle();
            case FOLLOW -> followEngine.tick();
            case GOTO -> tickGoto();
            case MINE -> miningEngine.tick();
            case PVP -> combatEngine.tick();
            case PARKOUR -> parkourEngine.tick();
            case RETREAT -> tickRetreat();
            default -> {
                sendMsg("Unknown task type, stopping");
                cancelCurrentTask();
            }
        }

        // Apply controller state
        PlayerController.getInstance().tick();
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
