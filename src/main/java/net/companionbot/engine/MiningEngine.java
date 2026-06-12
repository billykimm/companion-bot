package net.companionbot.engine;

import net.companionbot.ai.BotBrain;
import net.companionbot.controller.PlayerController;
import net.companionbot.pathfinding.PathFinder;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.*;

/**
 * Mining engine — finds and mines ores/blocks.
 * State machine: SEARCHING → PATHING → MINING → COLLECTING → RETURNING
 * Works with the client player's actual inventory and world.
 */
public class MiningEngine {

    private final BotBrain brain;
    private MiningState state = MiningState.IDLE;
    private String targetOre = "";
    private int targetCount = 1;
    private int collectedCount = 0;
    private BlockPos currentOrePos = null;
    private int searchCooldown = 0;
    private int miningTicks = 0;

    // Strip mining
    private boolean stripMining = false;
    private int stripDirection = 0; // 0=+X, 1=-X, 2=+Z, 3=-Z
    private int stripDistance = 0;
    private static final int STRIP_LENGTH = 64;

    // Ore → Item mappings (vanilla 1.21)
    private static final Map<String, List<Block>> ORE_BLOCKS = new HashMap<>();
    private static final Map<Block, Item> ORE_ITEMS = new HashMap<>();

    static {
        // Diamond
        ORE_BLOCKS.put("diamond", List.of(
            net.minecraft.block.Blocks.DEEPSLATE_DIAMOND_ORE,
            net.minecraft.block.Blocks.DIAMOND_ORE
        ));
        ORE_ITEMS.put(net.minecraft.block.Blocks.DEEPSLATE_DIAMOND_ORE, Items.DIAMOND);
        ORE_ITEMS.put(net.minecraft.block.Blocks.DIAMOND_ORE, Items.DIAMOND);

        // Iron
        ORE_BLOCKS.put("iron", List.of(
            net.minecraft.block.Blocks.DEEPSLATE_IRON_ORE,
            net.minecraft.block.Blocks.IRON_ORE
        ));
        ORE_ITEMS.put(net.minecraft.block.Blocks.DEEPSLATE_IRON_ORE, Items.RAW_IRON);
        ORE_ITEMS.put(net.minecraft.block.Blocks.IRON_ORE, Items.RAW_IRON);

        // Gold
        ORE_BLOCKS.put("gold", List.of(
            net.minecraft.block.Blocks.DEEPSLATE_GOLD_ORE,
            net.minecraft.block.Blocks.GOLD_ORE
        ));
        ORE_ITEMS.put(net.minecraft.block.Blocks.DEEPSLATE_GOLD_ORE, Items.RAW_GOLD);
        ORE_ITEMS.put(net.minecraft.block.Blocks.GOLD_ORE, Items.RAW_GOLD);

        // Coal
        ORE_BLOCKS.put("coal", List.of(
            net.minecraft.block.Blocks.DEEPSLATE_COAL_ORE,
            net.minecraft.block.Blocks.COAL_ORE
        ));
        ORE_ITEMS.put(net.minecraft.block.Blocks.DEEPSLATE_COAL_ORE, Items.COAL);
        ORE_ITEMS.put(net.minecraft.block.Blocks.COAL_ORE, Items.COAL);

        // Copper
        ORE_BLOCKS.put("copper", List.of(
            net.minecraft.block.Blocks.DEEPSLATE_COPPER_ORE,
            net.minecraft.block.Blocks.COPPER_ORE
        ));

        // Lapis
        ORE_BLOCKS.put("lapis", List.of(
            net.minecraft.block.Blocks.DEEPSLATE_LAPIS_ORE,
            net.minecraft.block.Blocks.LAPIS_ORE
        ));

        // Redstone
        ORE_BLOCKS.put("redstone", List.of(
            net.minecraft.block.Blocks.DEEPSLATE_REDSTONE_ORE,
            net.minecraft.block.Blocks.REDSTONE_ORE
        ));

        // Emerald
        ORE_BLOCKS.put("emerald", List.of(
            net.minecraft.block.Blocks.DEEPSLATE_EMERALD_ORE,
            net.minecraft.block.Blocks.EMERALD_ORE
        ));

        // Nether
        ORE_BLOCKS.put("netherite", List.of(net.minecraft.block.Blocks.ANCIENT_DEBRIS));
        ORE_BLOCKS.put("quartz", List.of(net.minecraft.block.Blocks.NETHER_QUARTZ_ORE));
        ORE_BLOCKS.put("nether_gold", List.of(net.minecraft.block.Blocks.NETHER_GOLD_ORE));
    }

    private enum MiningState {
        IDLE, SEARCHING, PATHING, MINING, COLLECTING, RETURNING
    }

    private static final int SEARCH_RANGE = 64;
    private static final int SEARCH_STEP = 2;
    private static final int MAX_MINING_TICKS = 200; // 10 seconds per block

    public MiningEngine(BotBrain brain) {
        this.brain = brain;
    }

    // ── Lifecycle ──

    public void start(String oreName) {
        String[] parts = oreName.split(" ");
        this.targetOre = parts[0].toLowerCase();
        this.targetCount = parts.length > 1 ? parseIntSafe(parts[1], 1) : 1;
        this.collectedCount = 0;
        this.state = MiningState.SEARCHING;
        this.stripMining = false;
        this.currentOrePos = null;
        brain.sendMsg("Mining " + targetCount + "x " + targetOre);
    }

    public void stop() {
        state = MiningState.IDLE;
        currentOrePos = null;
    }

    // ── Main Tick ──

    public void tick() {
        if (state == MiningState.IDLE) return;

        ClientPlayerEntity player = PlayerController.getInstance().getPlayer();
        if (player == null) return;

        switch (state) {
            case SEARCHING -> tickSearching(player);
            case PATHING -> tickPathing();
            case MINING -> tickMining(player);
            case COLLECTING -> tickCollecting(player);
            case RETURNING -> tickReturning(player);
        }
    }

    private void tickSearching(ClientPlayerEntity player) {
        if (searchCooldown > 0) {
            searchCooldown--;
            return;
        }

        BlockPos orePos = findNearestOre(player);
        if (orePos != null) {
            currentOrePos = orePos;
            brain.sendMsg("Found " + targetOre + " at " + orePos.toShortString());
            brain.calculatePathAsync(orePos);
            state = MiningState.PATHING;
        } else {
            // No ore found nearby — start strip mining
            if (!stripMining) {
                stripMining = true;
                stripDirection = player.getHorizontalFacing().ordinal() % 4;
                stripDistance = 0;
                brain.sendMsg("No ore found nearby — strip mining " + targetOre);
            }
            tickStripMine(player);
            searchCooldown = 20; // Wait 1 second between searches
        }
    }

    private void tickPathing() {
        // PathExecutor handles movement
        if (brain.getPathExecutor().hasPath()) {
            brain.getPathExecutor().tick();

            // Check if close enough to start mining
            if (currentOrePos != null) {
                double dist = PlayerController.getInstance().getPlayerPos()
                    .distanceTo(Vec3d.ofCenter(currentOrePos));
                if (dist < 5.0) {
                    state = MiningState.MINING;
                    miningTicks = 0;
                }
            }
        } else if (!brain.getPathExecutor().hasPath()) {
            // Path complete or no path — try mining if close
            if (currentOrePos != null) {
                double dist = PlayerController.getInstance().getPlayerPos()
                    .distanceTo(Vec3d.ofCenter(currentOrePos));
                if (dist < 6.0) {
                    state = MiningState.MINING;
                    miningTicks = 0;
                } else {
                    state = MiningState.SEARCHING;
                    searchCooldown = 40;
                }
            } else {
                state = MiningState.SEARCHING;
            }
        }
    }

    private void tickMining(ClientPlayerEntity player) {
        if (currentOrePos == null) {
            state = MiningState.SEARCHING;
            return;
        }

        // Check if block still exists
        BlockState blockState = player.getWorld().getBlockState(currentOrePos);
        if (blockState.isAir()) {
            // Block broken — collect
            collectedCount++;
            brain.sendMsg("Mined " + targetOre + " (" + collectedCount + "/" + targetCount + ")");

            if (collectedCount >= targetCount) {
                brain.sendMsg("Mining complete! Got " + targetCount + "x " + targetOre);
                brain.cancelCurrentTask();
                return;
            }

            this.state = MiningState.COLLECTING;
            return;
        }

        // Look at the block
        PlayerController ctrl = PlayerController.getInstance();
        ctrl.lookAtBlock(currentOrePos);

        // Select best tool
        int toolSlot = ctrl.findBestToolForBlock(blockState);
        if (toolSlot >= 0) {
            ctrl.setHeldSlot(toolSlot);
        }

        // Attack (hold to break)
        ctrl.attack();
        ctrl.moveForward(0f); // Don't walk into the block

        miningTicks++;
        if (miningTicks > MAX_MINING_TICKS) {
            brain.sendMsg("Mining taking too long, trying different approach");
            currentOrePos = null;
            this.state = MiningState.SEARCHING;
            searchCooldown = 20;
        }
    }

    private void tickCollecting(ClientPlayerEntity player) {
        // Pick up nearby items (walk towards dropped items)
        // For now, just continue searching for next ore
        state = MiningState.SEARCHING;
        searchCooldown = 10;
    }

    private void tickReturning(ClientPlayerEntity player) {
        // Walk back to a safe position
        brain.cancelCurrentTask();
    }

    // ── Strip Mining ──

    private void tickStripMine(ClientPlayerEntity player) {
        PlayerController ctrl = PlayerController.getInstance();

        // Mine forward in a straight line
        int dx = stripDirection == 0 ? 2 : stripDirection == 1 ? -2 : 0;
        int dz = stripDirection >= 2 ? (stripDirection == 2 ? 2 : -2) : 0;
        ctrl.lookAtBlock(player.getBlockPos().add(dx, 0, dz));
        ctrl.moveForward(1.0f);
        ctrl.attack(); // Break blocks ahead

        stripDistance++;
        if (stripDistance > STRIP_LENGTH) {
            // Change direction
            stripDirection = (stripDirection + 1) % 4;
            stripDistance = 0;
        }

        // Check inventory — if full, stop
        if (isInventoryFull(player)) {
            brain.sendMsg("Inventory full! Stopping mining");
            brain.cancelCurrentTask();
        }
    }

    // ── Ore Finding ──

    /**
     * Find the nearest ore block of the target type within loaded chunks.
     * Uses a scan of the world around the player.
     */
    private BlockPos findNearestOre(ClientPlayerEntity player) {
        List<Block> targetBlocks = ORE_BLOCKS.get(targetOre);
        if (targetBlocks == null || targetBlocks.isEmpty()) {
            brain.sendMsg("Unknown ore type: " + targetOre);
            return null;
        }

        World world = player.getWorld();
        BlockPos playerPos = player.getBlockPos();
        BlockPos closest = null;
        double closestDist = Double.MAX_VALUE;

        // Scan loaded chunks around player
        int range = Math.min(SEARCH_RANGE, 32); // Limit to render distance
        for (int x = -range; x <= range; x += SEARCH_STEP) {
            for (int y = world.getBottomY(); y < world.getTopY(); y += SEARCH_STEP) {
                for (int z = -range; z <= range; z += SEARCH_STEP) {
                    BlockPos pos = playerPos.add(x, y - playerPos.getY(), z);
                    BlockState bs = world.getBlockState(pos);
                    for (Block target : targetBlocks) {
                        if (bs.isOf(target)) {
                            double dist = pos.getSquaredDistance(playerPos);
                            if (dist < closestDist) {
                                closestDist = dist;
                                closest = pos;
                            }
                        }
                    }
                }
            }
        }

        return closest;
    }

    // ── Helpers ──

    private boolean isInventoryFull(ClientPlayerEntity player) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            if (inv.getStack(i).isEmpty()) return false;
        }
        return true;
    }

    private int parseIntSafe(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
