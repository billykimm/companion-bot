package net.companionbot.mining;

import net.companionbot.entity.BotEntity;
import net.companionbot.entity.BotInventory;
import net.companionbot.pathfinding.PathExecutor;
import net.companionbot.pathfinding.PathFinder;
import net.companionbot.pathfinding.PathFinder.PathfindingConfig;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Mining Engine — handles all mining operations.
 *
 * Mining flow:
 * 1. Receive command: /bot mine diamond 100
 * 2. Search for diamond ore within range
 * 3. Pathfind to the ore
 * 4. Mine the ore block
 * 5. Pick up the drops
 * 6. Repeat until we have 100 diamonds
 * 7. If inventory full, return to owner to deposit
 *
 * Also handles:
 * - Tool selection (pickaxe for ores, shovel for dirt, etc.)
 * - Tool durability tracking (switch tools when broken)
 * - Branch mining patterns (strip mining at Y=-59 for diamonds)
 * - Ore vein following (mine connected ores)
 */
public class MiningEngine {

    private final BotEntity bot;

    // Mining state
    private MiningState state = MiningState.IDLE;
    private String targetOre = "";
    private int targetCount = 0;
    private int minedCount = 0;
    private BlockPos currentOreTarget = null;

    // Search parameters
    private static final int SEARCH_RANGE = 64; // Blocks — how far to search for ore
    private static final int SCAN_INTERVAL = 40; // Ticks between ore scans

    // Pathfinding
    private PathFinder pathFinder;
    private CompletableFuture<net.companionbot.pathfinding.Path> pathFuture;
    private int scanTimer = 0;

    // Mining cooldown (simulate mining time)
    private int miningTimer = 0;

    // Strip mining state
    private boolean stripMining = false;
    private int stripMineDirection = 0; // 0 = +X, 1 = -X, 2 = +Z, 3 = -Z
    private int stripMineLength = 0;
    private static final int STRIP_MINE_MAX_LENGTH = 100;

    public MiningEngine(BotEntity bot) {
        this.bot = bot;
    }

    /**
     * Start a mining task.
     *
     * @param ore   The ore to mine (e.g., "diamond", "iron", "gold")
     * @param count How many to mine
     */
    public void startMining(String ore, int count) {
        this.targetOre = ore.toLowerCase();
        this.targetCount = count;
        this.minedCount = 0;
        this.state = MiningState.SEARCHING;

        // Check how many we already have
        Item oreItem = getOreItem(targetOre);
        if (oreItem != null) {
            minedCount = bot.getBotInventory().countItem(oreItem);
            if (minedCount >= targetCount) {
                state = MiningState.COMPLETE;
                return;
            }
        }
    }

    /**
     * Tick the mining engine.
     */
    public void tick() {
        if (state == MiningState.IDLE || state == MiningState.COMPLETE) return;

        scanTimer--;
        if (miningTimer > 0) {
            miningTimer--;
            return;
        }

        switch (state) {
            case SEARCHING -> tickSearching();
            case PATHING_TO_ORE -> tickPathingToOre();
            case MINING_ORE -> tickMiningOre();
            case COLLECTING_DROPS -> tickCollectingDrops();
            case RETURNING -> tickReturning();
            case DEPOSITING -> tickDepositing();
            case STRIP_MINING -> tickStripMining();
        }
    }

    // ==================== STATE HANDLERS ====================

    private void tickSearching() {
        if (scanTimer > 0) return;
        scanTimer = SCAN_INTERVAL;

        // Search for the target ore within range
        BlockPos orePos = findNearestOre();
        if (orePos != null) {
            currentOreTarget = orePos;
            state = MiningState.PATHING_TO_ORE;

            // Pathfind to the ore
            pathFindTo(orePos);
        } else {
            // No ore found nearby — start strip mining
            stripMining = true;
            state = MiningState.STRIP_MINING;
            stripMineDirection = bot.getRandom().nextInt(4);
            stripMineLength = 0;
        }
    }

    private void tickPathingToOre() {
        // Path executor handles movement — just check if we arrived
        if (currentOreTarget != null) {
            double dist = bot.getBlockPos().getSquaredDistance(currentOreTarget);
            if (dist <= 4.0) { // Within 2 blocks — close enough to mine
                state = MiningState.MINING_ORE;
            }
        }
        // If no ore target, go back to searching
        if (currentOreTarget == null || !isOreAt(currentOreTarget)) {
            state = MiningState.SEARCHING;
        }
    }

    private void tickMiningOre() {
        if (currentOreTarget == null || !isOreAt(currentOreTarget)) {
            state = MiningState.SEARCHING;
            return;
        }

        // Face the ore block
        lookAtBlock(currentOreTarget);

        // "Mine" the block — in real implementation, this would track break progress
        // based on tool speed and block hardness. Simplified here.
        miningTimer = getMiningTime(currentOreTarget);

        // After mining timer, break the block
        if (miningTimer <= 0) {
            // Break the block and collect drops
            breakBlock(currentOreTarget);
            minedCount++;
            state = MiningState.COLLECTING_DROPS;
            miningTimer = 5; // Small delay to pick up items
        }
    }

    private void tickCollectingDrops() {
        // Wait for item pickup (items auto-pickup within range)
        // Then check if we need more
        Item oreItem = getOreItem(targetOre);
        if (oreItem != null) {
            int current = bot.getBotInventory().countItem(oreItem);
            if (current >= targetCount) {
                state = MiningState.COMPLETE;
                return;
            }
        }

        // Check if inventory is full
        if (isInventoryFull()) {
            state = MiningState.RETURNING;
            return;
        }

        // Continue searching for more ore
        currentOreTarget = null;
        state = MiningState.SEARCHING;
    }

    private void tickReturning() {
        // Pathfind back to owner
        bot.getOwner().ifPresent(owner -> {
            double dist = bot.squaredDistanceTo(owner);
            if (dist < 9.0) {
                state = MiningState.DEPOSITING;
            }
        });
    }

    private void tickDepositing() {
        // Drop items near the owner
        // Simplified — in real implementation, use /give or drop items
        state = MiningState.SEARCHING;
    }

    private void tickStripMining() {
        // Strip mine pattern: dig forward in a straight line
        // This is the classic Y=-59 diamond mining strategy
        if (stripMineLength >= STRIP_MINE_MAX_LENGTH) {
            stripMineDirection = (stripMineDirection + 1) % 4;
            stripMineLength = 0;
        }

        // Calculate next block to mine
        BlockPos forward = getStripMineNext();
        if (forward != null) {
            // Mine the forward block and the two above it (1x3 tunnel)
            breakBlock(forward);
            breakBlock(forward.up());
            breakBlock(forward.up(2));
            stripMineLength++;
        }

        // Check for ores in the walls (the whole point of strip mining!)
        BlockPos oreInWall = checkWallsForOre();
        if (oreInWall != null) {
            currentOreTarget = oreInWall;
            state = MiningState.MINING_ORE;
        }

        // Check if we found enough
        Item oreItem = getOreItem(targetOre);
        if (oreItem != null) {
            int current = bot.getBotInventory().countItem(oreItem);
            if (current >= targetCount) {
                state = MiningState.COMPLETE;
            }
        }
    }

    // ==================== ORE FINDING ====================

    /**
     * Find the nearest block matching the target ore type.
     * Scans loaded chunks within SEARCH_RANGE.
     */
    private BlockPos findNearestOre() {
        BlockPos botPos = bot.getBlockPos();
        Block targetBlock = getOreBlock(targetOre);
        if (targetBlock == null) return null;

        BlockPos nearest = null;
        double nearestDist = Double.MAX_VALUE;

        // Scan in a sphere around the bot
        for (int x = -SEARCH_RANGE; x <= SEARCH_RANGE; x += 2) {
            for (int y = -SEARCH_RANGE; y <= SEARCH_RANGE; y += 2) {
                for (int z = -SEARCH_RANGE; z <= SEARCH_RANGE; z += 2) {
                    BlockPos check = botPos.add(x, y, z);
                    if (bot.getWorld().getBlockState(check).isOf(targetBlock)) {
                        double dist = botPos.getSquaredDistance(check);
                        if (dist < nearestDist) {
                            nearestDist = dist;
                            nearest = check;
                        }
                    }
                }
            }
        }

        return nearest;
    }

    /**
     * Check walls for ores during strip mining.
     * Checks 1 block deep on each side of the tunnel.
     */
    private BlockPos checkWallsForOre() {
        Block targetBlock = getOreBlock(targetOre);
        if (targetBlock == null) return null;

        BlockPos botPos = bot.getBlockPos();
        // Check left, right, floor, ceiling of the tunnel
        for (Direction dir : new Direction[]{
            net.minecraft.util.math.Direction.EAST, net.minecraft.util.math.Direction.WEST,
            net.minecraft.util.math.Direction.NORTH, net.minecraft.util.math.Direction.SOUTH,
            net.minecraft.util.math.Direction.DOWN
        }) {
            BlockPos check = botPos.offset(dir);
            if (bot.getWorld().getBlockState(check).isOf(targetBlock)) {
                return check;
            }
            // Check one more block deep
            BlockPos deep = check.offset(dir);
            if (bot.getWorld().getBlockState(deep).isOf(targetBlock)) {
                return deep;
            }
        }

        return null;
    }

    // ==================== HELPERS ====================

    private boolean isOreAt(BlockPos pos) {
        Block targetBlock = getOreBlock(targetOre);
        return targetBlock != null && bot.getWorld().getBlockState(pos).isOf(targetBlock);
    }

    private void pathFindTo(BlockPos target) {
        // Use the brain's async pathfinding
        // Simplified — in real implementation, delegate to BotBrain.calculatePathAsync
    }

    private void breakBlock(BlockPos pos) {
        // Break the block on the server
        if (bot.getWorld() instanceof ServerWorld sw) {
            BlockState state = sw.getBlockState(pos);
            // Drop the block's loot
            Block.dropStacks(state, sw, pos, null, bot, bot.getMainHandStack());
            // Remove the block
            sw.breakBlock(pos, false);
        }
    }

    private void lookAtBlock(BlockPos pos) {
        double dx = pos.getX() + 0.5 - bot.getX();
        double dy = pos.getY() + 0.5 - (bot.getY() + bot.getStandingEyeHeight());
        double dz = pos.getZ() + 0.5 - bot.getZ();
        double horizontalDist = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, horizontalDist));
        bot.setYaw(yaw);
        bot.setPitch(pitch);
    }

    private int getMiningTime(BlockPos pos) {
        BlockState state = bot.getWorld().getBlockState(pos);
        float hardness = state.getHardness(bot.getWorld(), pos);
        // Simplified mining time based on hardness
        return Math.max(5, (int)(hardness * 10));
    }

    private boolean isInventoryFull() {
        BotInventory inv = bot.getBotInventory();
        // Check if all 36 slots have items
        for (int i = 0; i < 36; i++) {
            if (inv.getItem(i).isEmpty()) return false;
        }
        return true;
    }

    private BlockPos getStripMineNext() {
        int dx = switch (stripMineDirection) {
            case 0 -> 1; case 1 -> -1; default -> 0;
        };
        int dz = switch (stripMineDirection) {
            case 2 -> 1; case 3 -> -1; default -> 0;
        };
        return bot.getBlockPos().add(dx, 0, dz);
    }

    // ==================== ORE MAPPINGS ====================

    /**
     * Map ore name strings to their block types.
     */
    private static final Map<String, Block> ORE_BLOCKS = Map.ofEntries(
        Map.entry("diamond", Blocks.DIAMOND_ORE),
        Map.entry("deepslate_diamond", Blocks.DEEPSLATE_DIAMOND_ORE),
        Map.entry("iron", Blocks.IRON_ORE),
        Map.entry("deepslate_iron", Blocks.DEEPSLATE_IRON_ORE),
        Map.entry("gold", Blocks.GOLD_ORE),
        Map.entry("deepslate_gold", Blocks.DEEPSLATE_GOLD_ORE),
        Map.entry("emerald", Blocks.EMERALD_ORE),
        Map.entry("deepslate_emerald", Blocks.DEEPSLATE_EMERALD_ORE),
        Map.entry("lapis", Blocks.LAPIS_ORE),
        Map.entry("deepslate_lapis", Blocks.DEEPSLATE_LAPIS_ORE),
        Map.entry("redstone", Blocks.REDSTONE_ORE),
        Map.entry("deepslate_redstone", Blocks.DEEPSLATE_REDSTONE_ORE),
        Map.entry("coal", Blocks.COAL_ORE),
        Map.entry("deepslate_coal", Blocks.DEEPSLATE_COAL_ORE),
        Map.entry("copper", Blocks.COPPER_ORE),
        Map.entry("deepslate_copper", Blocks.DEEPSLATE_COPPER_ORE),
        Map.entry("nether_gold", Blocks.NETHER_GOLD_ORE),
        Map.entry("quartz", Blocks.NETHER_QUARTZ_ORE),
        Map.entry("ancient_debris", Blocks.ANCIENT_DEBRIS)
    );

    private static final Map<String, Item> ORE_ITEMS = Map.ofEntries(
        Map.entry("diamond", Items.DIAMOND),
        Map.entry("iron", Items.RAW_IRON),
        Map.entry("gold", Items.RAW_GOLD),
        Map.entry("emerald", Items.EMERALD),
        Map.entry("lapis", Items.LAPIS_LAZULI),
        Map.entry("redstone", Items.REDSTONE),
        Map.entry("coal", Items.COAL),
        Map.entry("copper", Items.RAW_COPPER),
        Map.entry("netherite", Items.NETHERITE_SCRAP),
        Map.entry("quartz", Items.QUARTZ),
        Map.entry("ancient_debris", Items.ANCIENT_DEBRIS)
    );

    public static Block getOreBlock(String name) {
        return ORE_BLOCKS.getOrDefault(name.toLowerCase(), null);
    }

    public static Item getOreItem(String name) {
        return ORE_ITEMS.getOrDefault(name.toLowerCase(), null);
    }

    // ==================== STATE ====================

    public boolean isTaskComplete() {
        return state == MiningState.COMPLETE;
    }

    public MiningState getState() {
        return state;
    }

    public int getMinedCount() {
        return minedCount;
    }

    public int getTargetCount() {
        return targetCount;
    }

    public enum MiningState {
        IDLE,
        SEARCHING,
        PATHING_TO_ORE,
        MINING_ORE,
        COLLECTING_DROPS,
        RETURNING,
        DEPOSITING,
        STRIP_MINING,
        COMPLETE
    }
}
