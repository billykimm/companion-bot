package net.companionbot.ai;

import net.companionbot.CompanionBotMod;
import net.companionbot.entity.BotEntity;
import net.companionbot.entity.BotInventory;
import net.companionbot.mining.MiningEngine;
import net.companionbot.parkour.ParkourEngine;
import net.companionbot.pathfinding.PathExecutor;
import net.companionbot.pathfinding.PathFinder;
import net.companionbot.pathfinding.PathFinder.PathfindingConfig;
import net.companionbot.pathfinding.Path;
import net.companionbot.pvp.CombatEngine;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * BotBrain — the central AI state machine that drives all bot behavior.
 *
 * Architecture:
 * - Each tick, the brain checks its current task
 * - Based on the task, it delegates to the appropriate engine
 * - Tasks can be queued (e.g., "mine 100 diamonds" → multiple mining trips)
 * - State machine transitions are handled cleanly
 *
 * Task flow example: /bot mine diamond 100
 *   1. Brain receives MINE task with args "diamond:100"
 *   2. MiningEngine finds nearest diamond ore
 *   3. PathFinder calculates path to ore
 *   4. PathExecutor walks the bot there
 *   5. MiningEngine mines the ore
 *   6. Repeat until 100 diamonds collected
 *   7. Path back to owner, deposit items
 */
public class BotBrain {

    private final BotEntity bot;

    // Current task state
    private TaskType currentTask = TaskType.IDLE;
    private String taskArgs = "";
    private int taskProgress = 0;
    private int taskTarget = 0;

    // Task queue for sequential operations
    private final LinkedList<QueuedTask> taskQueue = new LinkedList<>();

    // Engines
    private final PathFinder pathFinder;
    private final PathExecutor pathExecutor;
    private final ParkourEngine parkourEngine;
    private final CombatEngine combatEngine;
    private final MiningEngine miningEngine;

    // Async pathfinding
    private CompletableFuture<Path> pathFuture;
    private static final ExecutorService PATH_THREAD = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "CompanionBot-Pathfinder");
        t.setDaemon(true);
        return t;
    });

    // Parkour mode flag
    private boolean parkourEnabled = false;

    // Path recalculation timer
    private int recalcTimer = 0;

    // Message cooldown (don't spam the owner)
    private int messageCooldown = 0;

    public BotBrain(BotEntity bot) {
        this.bot = bot;

        PathfindingConfig config = new PathfindingConfig();
        config.setAllowParkour(parkourEnabled);

        this.pathFinder = new PathFinder(bot.getWorld(), config);
        this.pathExecutor = new PathExecutor(bot);
        this.parkourEngine = new ParkourEngine(bot);
        this.combatEngine = new CombatEngine(bot);
        this.miningEngine = new MiningEngine(bot);
    }

    // ==================== MAIN TICK ====================

    /**
     * Called every game tick. Delegates to the appropriate engine based on current task.
     */
    public void tick() {
        // Cooldowns
        if (messageCooldown > 0) messageCooldown--;
        if (recalcTimer > 0) recalcTimer--;

        // Tick parkour engine always (for momentum tracking)
        if (parkourEnabled) {
            parkourEngine.tick();
        }

        // Delegate based on current task
        switch (currentTask) {
            case IDLE -> tickIdle();
            case FOLLOW -> tickFollow();
            case GOTO -> tickGoto();
            case MINE -> tickMine();
            case PVP -> tickPvP();
            case PARKOUR -> tickParkour();
            default -> tickIdle();
        }
    }

    // ==================== TASK HANDLERS ====================

    private void tickIdle() {
        // Just stand there, look at owner occasionally
        if (messageCooldown <= 0) {
            // Nothing to do
        }
    }

    private void tickFollow() {
        Optional<PlayerEntity> owner = bot.getOwner();
        if (owner.isEmpty()) return;

        PlayerEntity player = owner.get();
        double distance = bot.squaredDistanceTo(player);

        // If close enough, just stand near the owner
        if (distance < 9.0) { // Within 3 blocks
            bot.getMoveControl().moveTo(bot.getX(), bot.getY(), bot.getZ(), 0);
            return;
        }

        // If path executor is running, continue
        if (pathExecutor.isExecuting()) {
            pathExecutor.tick();
            return;
        }

        // Calculate a new path to the owner
        if (recalcTimer <= 0 && bot.canRecalcPath()) {
            calculatePathAsync(player.getBlockPos());
            recalcTimer = 40; // Recalculate every 2 seconds
            bot.setPathRecalcCooldown(20);
        }
    }

    private void tickGoto() {
        // Parse target coordinates from taskArgs
        String[] parts = taskArgs.split(":");
        if (parts.length != 3) {
            sendMessageToOwner("§cInvalid goto target!");
            setIdle();
            return;
        }

        BlockPos target = new BlockPos(
            Integer.parseInt(parts[0]),
            Integer.parseInt(parts[1]),
            Integer.parseInt(parts[2])
        );

        // If path executor is running, continue
        if (pathExecutor.isExecuting()) {
            pathExecutor.tick();

            // Check if we arrived
            if (bot.getBlockPos().getSquaredDistance(target) < 4.0) {
                sendMessageToOwner("§aArrived at destination!");
                finishCurrentTask();
            }
            return;
        }

        // Calculate path
        if (recalcTimer <= 0 && bot.canRecalcPath()) {
            calculatePathAsync(target);
            recalcTimer = 60;
            bot.setPathRecalcCooldown(30);
        }
    }

    private void tickMine() {
        miningEngine.tick();

        // Check if mining task is complete
        if (miningEngine.isTaskComplete()) {
            // Return to owner with the goods
            Optional<PlayerEntity> owner = bot.getOwner();
            if (owner.isPresent()) {
                sendMessageToOwner("§aDone mining! Coming back with the goods.");
                setTask(TaskType.FOLLOW, owner.get().getName().getString());
            } else {
                setIdle();
            }
        }
    }

    private void tickPvP() {
        CombatEngine.CombatResult result = combatEngine.tick();

        switch (result) {
            case NO_TARGET -> {
                sendMessageToOwner("§7No targets nearby. PvP mode waiting.");
            }
            case TARGET_DEAD -> {
                sendMessageToOwner("§aTarget eliminated!");
                finishCurrentTask();
            }
            case RETREATING -> {
                // Low health — running away
            }
            default -> {
                // Combat ongoing
            }
        }

        // Set combat target on the entity for rendering
        if (combatEngine.getTarget() != null) {
            bot.setCombatTarget(combatEngine.getTarget());
        }
    }

    private void tickParkour() {
        // Parkour mode is more of a modifier on pathfinding
        // The actual parkour moves are handled by MovementHelper + ParkourEngine
        // This just ensures parkour is enabled during pathfinding
        parkourEnabled = true;
    }

    // ==================== TASK MANAGEMENT ====================

    /**
     * Set the current task. Cancels any ongoing path execution.
     */
    public void setTask(TaskType task, String args) {
        // Cancel current task
        if (pathExecutor.isExecuting()) {
            pathExecutor.stop();
        }

        this.currentTask = task;
        this.taskArgs = args;
        this.taskProgress = 0;

        // Initialize task-specific state
        switch (task) {
            case MINE -> {
                // Parse: "diamond:100"
                String[] parts = args.split(":");
                if (parts.length == 2) {
                    taskTarget = Integer.parseInt(parts[1]);
                    miningEngine.startMining(parts[0], taskTarget);
                }
                sendMessageToOwner("§eMining task started: " + args);
            }
            case PVP -> {
                if (!args.equals("nearest")) {
                    LivingEntity target = combatEngine.findTargetByName(args);
                    if (target != null) {
                        combatEngine.setTarget(target);
                    } else {
                        sendMessageToOwner("§cCouldn't find target: " + args);
                    }
                }
                sendMessageToOwner("§cPvP mode engaged!");
            }
            case FOLLOW -> {
                sendMessageToOwner("§aFollowing you!");
            }
            case GOTO -> {
                sendMessageToOwner("§aGoing to " + args.replace(":", ", "));
            }
        }

        // Update parkour setting on pathfinder
        pathFinder.getConfig().setAllowParkour(parkourEnabled);
    }

    /**
     * Set the bot to idle mode.
     */
    public void setIdle() {
        if (pathExecutor.isExecuting()) {
            pathExecutor.stop();
        }
        this.currentTask = TaskType.IDLE;
        this.taskArgs = "";
        this.taskProgress = 0;
        this.taskTarget = 0;
        bot.setSprinting(false);
    }

    /**
     * Finish the current task and start the next queued task (if any).
     */
    public void finishCurrentTask() {
        setIdle();

        // Check for queued tasks
        if (!taskQueue.isEmpty()) {
            QueuedTask next = taskQueue.poll();
            setTask(next.type, next.args);
        }
    }

    /**
     * Queue a task for later execution.
     */
    public void queueTask(TaskType type, String args) {
        taskQueue.add(new QueuedTask(type, args));
    }

    /**
     * Toggle parkour mode. Returns the new state.
     */
    public boolean toggleParkour() {
        parkourEnabled = !parkourEnabled;
        pathFinder.getConfig().setAllowParkour(parkourEnabled);
        return parkourEnabled;
    }

    // ==================== PATHFINDING ====================

    /**
     * Calculate a path asynchronously (on a separate thread).
     * The result will be picked up on the next tick.
     */
    private void calculatePathAsync(BlockPos target) {
        BlockPos start = bot.getBlockPos();

        pathFuture = CompletableFuture.supplyAsync(() -> {
            try {
                return pathFinder.calculatePath(start, target);
            } catch (Exception e) {
                CompanionBotMod.LOGGER.error("Pathfinding error", e);
                return null;
            }
        }, PATH_THREAD);

        pathFuture.thenAccept(path -> {
            if (path != null) {
                // Execute on main thread
                if (bot.getWorld() instanceof ServerWorld sw) {
                    sw.getServer().execute(() -> {
                        pathExecutor.execute(path);
                    });
                }
            } else {
                sendMessageToOwner("§cCan't find a path there!");
            }
        });
    }

    // ==================== MESSAGING ====================

    private void sendMessageToOwner(String message) {
        if (messageCooldown > 0) return;
        bot.getOwner().ifPresent(owner -> {
            owner.sendMessage(Text.literal("§7[Bot] " + message), false);
            messageCooldown = 40; // 2 second cooldown between messages
        });
    }

    // ==================== NBT ====================

    public void writeToNbt(NbtCompound nbt) {
        nbt.putString("CurrentTask", currentTask.name());
        nbt.putString("TaskArgs", taskArgs);
        nbt.putInt("TaskProgress", taskProgress);
        nbt.putInt("TaskTarget", taskTarget);
        nbt.putBoolean("ParkourEnabled", parkourEnabled);
    }

    public void readFromNbt(NbtCompound nbt) {
        try {
            currentTask = TaskType.valueOf(nbt.getString("CurrentTask"));
        } catch (IllegalArgumentException e) {
            currentTask = TaskType.IDLE;
        }
        taskArgs = nbt.getString("TaskArgs");
        taskProgress = nbt.getInt("TaskProgress");
        taskTarget = nbt.getInt("TaskTarget");
        parkourEnabled = nbt.getBoolean("ParkourEnabled");
    }

    // ==================== GETTERS ====================

    public TaskType getCurrentTask() {
        return currentTask;
    }

    public String getTaskArgs() {
        return taskArgs;
    }

    public int getTaskProgress() {
        return taskProgress;
    }

    public int getTaskTarget() {
        return taskTarget;
    }

    public boolean isParkourEnabled() {
        return parkourEnabled;
    }

    public PathFinder getPathFinder() {
        return pathFinder;
    }

    public PathExecutor getPathExecutor() {
        return pathExecutor;
    }

    public ParkourEngine getParkourEngine() {
        return parkourEngine;
    }

    public CombatEngine getCombatEngine() {
        return combatEngine;
    }

    public MiningEngine getMiningEngine() {
        return miningEngine;
    }

    // ==================== INNER CLASS ====================

    private record QueuedTask(TaskType type, String args) {}
}
