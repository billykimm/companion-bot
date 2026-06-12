package net.companionbot.pathfinding;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/**
 * Generates possible movements from a given position.
 * This is the movement cost model — the heart of what makes the bot smart.
 *
 * Movements include:
 * - Walk (flat ground, 1 block step)
 * - Jump up (1 block height)
 * - Drop down (1-3 blocks)
 * - Sprint-jump (2-4 block gap — parkour!)
 * - Diagonal walk
 * - Ladder climb
 * - Water swim
 * - Block break (mine through obstacle)
 * - Block place (bridge over gap)
 */
public class MovementHelper {

    private final World world;
    private final PathFinder.PathfindingConfig config;

    public MovementHelper(World world, PathFinder.PathfindingConfig config) {
        this.world = world;
        this.config = config;
    }

    /**
     * Get all possible movements from a given position.
     * Each movement has a destination and an associated cost (in ticks).
     */
    public List<MovementOption> getPossibleMovements(BlockPos pos, BlockPos goal) {
        List<MovementOption> moves = new ArrayList<>();

        // Cardinal directions (N, S, E, W)
        for (Direction dir : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            addWalkMoves(moves, pos, dir, goal);
        }

        // Diagonal movements
        addDiagonalMoves(moves, pos, goal);

        // Jump up
        addJumpUpMoves(moves, pos, goal);

        // Drop down
        addDropDownMoves(moves, pos, goal);

        // Ladder/vine climbing
        addLadderMoves(moves, pos, goal);

        // Parkour sprint-jumps (if enabled)
        if (config.isAllowParkour()) {
            addParkourMoves(moves, pos, goal);
        }

        // Block place (bridging)
        if (config.isAllowBlockPlace()) {
            addBridgeMoves(moves, pos, goal);
        }

        return moves;
    }

    // ==================== WALK ====================

    private void addWalkMoves(List<MovementOption> moves, BlockPos pos, Direction dir, BlockPos goal) {
        BlockPos adjacent = pos.offset(dir);

        // Can we walk on flat ground?
        if (isWalkable(adjacent) && isStandable(adjacent.up()) && isStandable(adjacent.up(2))) {
            double cost = MovementCost.WALK;
            // Check for water
            if (isWater(adjacent)) cost *= config.getWaterCostMultiplier();
            moves.add(new MovementOption(adjacent, cost, MovementType.WALK));
        }

        // Can we step up 1 block?
        BlockPos stepUp = adjacent.up();
        if (isWalkable(stepUp) && isStandable(stepUp.up()) && isStandable(stepUp.up(2))
            && isStandable(adjacent) && isStandable(adjacent.up())) {
            double cost = MovementCost.JUMP_UP;
            moves.add(new MovementOption(stepUp, cost, MovementType.JUMP_UP));
        }

        // Can we step down 1 block?
        BlockPos stepDown = adjacent.down();
        if (isWalkable(stepDown) && isStandable(stepDown.up()) && isStandable(stepDown.up(2))) {
            double cost = MovementCost.WALK + MovementCost.FALL_1;
            moves.add(new MovementOption(stepDown, cost, MovementType.DROP_DOWN));
        }
    }

    // ==================== DIAGONAL ====================

    private void addDiagonalMoves(List<MovementOption> moves, BlockPos pos, BlockPos goal) {
        Direction[] cardinals = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        Direction[][] diagonals = {
            {Direction.NORTH, Direction.EAST},
            {Direction.NORTH, Direction.WEST},
            {Direction.SOUTH, Direction.EAST},
            {Direction.SOUTH, Direction.WEST}
        };

        for (Direction[] diag : diagonals) {
            BlockPos diagPos = pos.offset(diag[0]).offset(diag[1]);
            // Check both cardinal paths are clear (can't cut corners)
            BlockPos path1 = pos.offset(diag[0]);
            BlockPos path2 = pos.offset(diag[1]);

            if (isWalkable(diagPos) && isStandable(diagPos.up()) && isStandable(diagPos.up(2))
                && isStandable(path1.up()) && isStandable(path2.up())
                && isStandable(path1.up(2)) && isStandable(path2.up(2))) {
                double cost = MovementCost.WALK_DIAGONAL;
                moves.add(new MovementOption(diagPos, cost, MovementType.WALK));
            }
        }
    }

    // ==================== JUMP UP ====================

    private void addJumpUpMoves(List<MovementOption> moves, BlockPos pos, BlockPos goal) {
        BlockPos above = pos.up(2);
        if (isWalkable(pos.up()) && isStandable(above) && isStandable(above.up())) {
            // Pillar jump (place block beneath)
            if (config.isAllowBlockPlace()) {
                double cost = MovementCost.JUMP_UP + config.getPlaceBlockCost();
                moves.add(new MovementOption(pos.up(), cost, MovementType.PILLAR_JUMP));
            }
        }
    }

    // ==================== DROP DOWN ====================

    private void addDropDownMoves(List<MovementOption> moves, BlockPos pos, BlockPos goal) {
        // Drop 2 blocks
        BlockPos drop2 = pos.down(2);
        if (isWalkable(drop2) && isStandable(drop2.up()) && isStandable(drop2.up(2))
            && isClearBelow(pos, 2)) {
            double cost = MovementCost.WALK + MovementCost.FALL_2;
            if (!config.isAvoidFallDamage()) {
                moves.add(new MovementOption(drop2, cost, MovementType.DROP_DOWN));
            }
        }

        // Drop 3 blocks (takes fall damage without feather falling)
        BlockPos drop3 = pos.down(3);
        if (isWalkable(drop3) && isStandable(drop3.up()) && isStandable(drop3.up(2))
            && isClearBelow(pos, 3)) {
            double cost = MovementCost.WALK + MovementCost.FALL_3;
            if (!config.isAvoidFallDamage()) {
                moves.add(new MovementOption(drop3, cost, MovementType.DROP_DOWN));
            }
        }
    }

    // ==================== LADDER ====================

    private void addLadderMoves(List<MovementOption> moves, BlockPos pos, BlockPos goal) {
        // Climb up ladder
        BlockPos above = pos.up();
        if (isLadder(above) && isStandable(above.up())) {
            moves.add(new MovementOption(above, MovementCost.LADDER_UP, MovementType.LADDER_CLIMB));
        }

        // Climb down ladder
        BlockPos below = pos.down();
        if (isLadder(below) || isLadder(pos)) {
            if (isWalkable(below) && isStandable(below.up())) {
                moves.add(new MovementOption(below, MovementCost.LADDER_DOWN, MovementType.LADDER_CLIMB));
            }
        }
    }

    // ==================== PARKOUR ====================

    /**
     * Parkour sprint-jumps! These are the movements that make the bot pro.
     * - 2-block gap: Easy sprint-jump
     * - 3-block gap: Sprint-jump (requires precise timing)
     * - 4-block gap: Sprint-jump with momentum (max possible in vanilla)
     * - 1.5-block elevated jump: Jump to a higher platform across a gap
     */
    private void addParkourMoves(List<MovementOption> moves, BlockPos pos, BlockPos goal) {
        for (Direction dir : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            // 2-block gap (land 3 blocks away)
            addParkourJump(moves, pos, dir, 3, MovementCost.PARKOUR_2_GAP, "2-block gap");

            // 3-block gap (land 4 blocks away) — requires sprint
            addParkourJump(moves, pos, dir, 4, MovementCost.PARKOUR_3_GAP, "3-block gap");

            // 4-block gap (land 5 blocks away) — requires perfect sprint momentum
            if (config.getParkourJumpDistance() >= 4.0) {
                addParkourJump(moves, pos, dir, 5, MovementCost.PARKOUR_4_GAP, "4-block gap");
            }

            // Elevated parkour — jump to a platform 1 block higher across a 2-block gap
            BlockPos elevated = pos.offset(dir, 3).up();
            if (isWalkable(elevated) && isStandable(elevated.up()) && isStandable(elevated.up(2))) {
                // Check the gap is clear
                BlockPos gap1 = pos.offset(dir);
                BlockPos gap2 = pos.offset(dir, 2);
                if (isStandable(gap1) && isStandable(gap1.up()) && isStandable(gap2) && isStandable(gap2.up())) {
                    moves.add(new MovementOption(elevated, MovementCost.PARKOUR_ELEVATED, MovementType.PARKOUR_JUMP));
                }
            }
        }
    }

    private void addParkourJump(List<MovementOption> moves, BlockPos pos, Direction dir,
                                 int distance, double cost, String label) {
        BlockPos landing = pos.offset(dir, distance);
        // Landing spot must be walkable
        if (isWalkable(landing) && isStandable(landing.up()) && isStandable(landing.up(2))) {
            // Gap must be clear (no blocks in the way at feet/head level)
            boolean gapClear = true;
            for (int i = 1; i < distance; i++) {
                BlockPos gapPos = pos.offset(dir, i);
                if (!isStandable(gapPos) || !isStandable(gapPos.up())) {
                    gapClear = false;
                    break;
                }
            }
            if (gapClear) {
                moves.add(new MovementOption(landing, cost, MovementType.PARKOUR_JUMP));
            }
        }
    }

    // ==================== BRIDGE (BLOCK PLACE) ====================

    private void addBridgeMoves(List<MovementOption> moves, BlockPos pos, BlockPos goal) {
        for (Direction dir : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            BlockPos adjacent = pos.offset(dir);
            // If there's a gap (no ground), place a block
            if (!isWalkable(adjacent) && isStandable(adjacent) && isStandable(adjacent.up())) {
                BlockPos bridgeTarget = adjacent;
                double cost = MovementCost.WALK + config.getPlaceBlockCost();
                moves.add(new MovementOption(bridgeTarget, cost, MovementType.BRIDGE));
            }
        }
    }

    // ==================== BLOCK BREAK ====================

    /**
     * Check if we can break a block to walk through.
     * Adds a movement with break cost if allowed.
     */
    private void addBreakMoves(List<MovementOption> moves, BlockPos pos, Direction dir, BlockPos goal) {
        if (!config.isAllowBlockBreak()) return;

        BlockPos target = pos.offset(dir);
        BlockState state = world.getBlockState(target);

        if (!state.isAir() && state.getHardness(world, target) >= 0) { // Breakable block
            double breakCost = config.getBreakBlockCost() * getBlockHardnessMultiplier(state);
            double totalCost = MovementCost.WALK + breakCost;
            moves.add(new MovementOption(target, totalCost, MovementType.BLOCK_BREAK));
        }
    }

    // ==================== HELPERS ====================

    /**
     * Can a player stand on this block? (Solid top surface)
     */
    private boolean isWalkable(BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        return state.isSolidBlock(world, pos) && !state.isAir();
    }

    /**
     * Is this position passable (air, grass, flower, etc.)?
     */
    private boolean isStandable(BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        return state.isAir() || !state.isSolidBlock(world, pos) ||
               state.isOf(Blocks.WATER) || state.isOf(Blocks.LAVA) ||
               isLadder(pos);
    }

    private boolean isWater(BlockPos pos) {
        return world.getBlockState(pos).getFluidState().isIn(FluidTags.WATER);
    }

    private boolean isLava(BlockPos pos) {
        return world.getBlockState(pos).getFluidState().isIn(FluidTags.LAVA);
    }

    private boolean isLadder(BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        return state.isOf(Blocks.LADDER) || state.isOf(Blocks.VINE) || state.isOf(Blocks.SCAFFOLDING);
    }

    private boolean isClearBelow(BlockPos pos, int depth) {
        for (int i = 1; i <= depth; i++) {
            if (!isStandable(pos.down(i)) && !isWalkable(pos.down(i))) return false;
        }
        return true;
    }

    private double getBlockHardnessMultiplier(BlockState state) {
        float hardness = state.getHardness(world, BlockPos.ORIGIN);
        if (hardness <= 0) return 0.1;  // Instant break
        if (hardness < 1.0) return 0.5; // Soft (dirt, sand)
        if (hardness < 3.0) return 1.0; // Medium (stone)
        if (hardness < 10.0) return 2.0; // Hard (iron, diamond ore)
        return 5.0; // Very hard (obsidian)
    }
}
