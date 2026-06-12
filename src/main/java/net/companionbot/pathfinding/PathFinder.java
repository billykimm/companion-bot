package net.companionbot.pathfinding;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.*;

/**
 * A* Pathfinding Engine — the core of the bot's movement intelligence.
 *
 * Features:
 * - Standard A* with configurable heuristics
 * - Movement cost model (walking, jumping, block breaking/placing, falling)
 * - Async-friendly design (can run on a separate thread)
 * - Supports parkour-enhanced movements when enabled
 * - Handles water, lava, ladders, scaffolding
 */
public class PathFinder {

    private final World world;
    private final PathfindingConfig config;
    private final MovementHelper movementHelper;

    public PathFinder(World world, PathfindingConfig config) {
        this.world = world;
        this.config = config;
        this.movementHelper = new MovementHelper(world, config);
    }

    public PathfindingConfig getConfig() {
        return config;
    }

    /**
     * Calculate a path from start to goal.
     * Returns a Path object, or null if no path found within budget.
     */
    public Path calculatePath(BlockPos start, BlockPos goal) {
        return calculatePath(start, goal, config.getMaxNodeCount());
    }

    public Path calculatePath(BlockPos start, BlockPos goal, int maxNodes) {
        long startTime = System.currentTimeMillis();

        // Priority queue ordered by f-score (g + h)
        PriorityQueue<AStarNode> openSet = new PriorityQueue<>(Comparator.comparingDouble(n -> n.fScore));
        Map<BlockPos, AStarNode> allNodes = new HashMap<>();

        // Closed set — positions we've already explored
        Set<BlockPos> closedSet = new HashSet<>();

        // Initialize with the start node
        AStarNode startNode = new AStarNode(start, 0, heuristic(start, goal), null, null);
        openSet.add(startNode);
        allNodes.put(start, startNode);

        int nodesExplored = 0;

        while (!openSet.isEmpty() && nodesExplored < maxNodes) {
            AStarNode current = openSet.poll();

            // Check if we reached the goal
            if (current.pos.equals(goal) || current.pos.getSquaredDistance(goal) < 2.0) {
                Path path = reconstructPath(current);
                path.setComputeTimeMs(System.currentTimeMillis() - startTime);
                path.setNodesExplored(nodesExplored);
                return path;
            }

            // Skip if already processed
            if (closedSet.contains(current.pos)) continue;
            closedSet.add(current.pos);
            nodesExplored++;

            // Generate all possible movements from current position
            List<MovementOption> moves = movementHelper.getPossibleMovements(current.pos, goal);

            for (MovementOption move : moves) {
                BlockPos nextPos = move.destination;

                if (closedSet.contains(nextPos)) continue;

                double tentativeG = current.gScore + move.cost;

                AStarNode existing = allNodes.get(nextPos);
                if (existing != null && tentativeG >= existing.gScore) {
                    continue; // Not a better path
                }

                // This is a better path — create or update the node
                AStarNode nextNode = new AStarNode(nextPos, tentativeG, tentativeG + heuristic(nextPos, goal), current, move);
                allNodes.put(nextPos, nextNode);
                openSet.add(nextNode);
            }
        }

        // No path found — return the best partial path
        if (!allNodes.isEmpty()) {
            AStarNode best = allNodes.values().stream()
                .min(Comparator.comparingDouble(n -> n.pos.getSquaredDistance(goal)))
                .orElse(null);
            if (best != null) {
                Path partialPath = reconstructPath(best);
                partialPath.setPartial(true);
                partialPath.setComputeTimeMs(System.currentTimeMillis() - startTime);
                partialPath.setNodesExplored(nodesExplored);
                return partialPath;
            }
        }

        return null; // Complete failure
    }

    /**
     * Heuristic function — Euclidean distance.
     * Admissible (never overestimates), guaranteeing optimal paths.
     */
    private double heuristic(BlockPos from, BlockPos to) {
        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dz = to.getZ() - from.getZ();
        // Weighted — vertical movement is more expensive
        return Math.sqrt(dx * dx + dy * dy * 1.5 + dz * dz);
    }

    /**
     * Reconstruct the path from goal back to start by following parent links.
     */
    private Path reconstructPath(AStarNode goalNode) {
        List<MovementOption> movements = new ArrayList<>();
        AStarNode current = goalNode;

        while (current.parent != null) {
            movements.add(0, current.movement);
            current = current.parent;
        }

        return new Path(movements, goalNode.gScore);
    }

    // ==================== INNER CLASSES ====================

    /**
     * A node in the A* search space.
     */
    public static class AStarNode {
        public final BlockPos pos;
        public final double gScore; // Cost from start to this node
        public final double fScore; // gScore + heuristic
        public final AStarNode parent;
        public final MovementOption movement; // The movement that got us here

        public AStarNode(BlockPos pos, double gScore, double fScore, AStarNode parent, MovementOption movement) {
            this.pos = pos;
            this.gScore = gScore;
            this.fScore = fScore;
            this.parent = parent;
            this.movement = movement;
        }
    }

    /**
     * Configuration for the pathfinder.
     */
    public static class PathfindingConfig {
        private int maxNodeCount = 500_000;
        private boolean allowParkour = false;
        private boolean allowBlockBreak = true;
        private boolean allowBlockPlace = true;
        private boolean avoidLava = true;
        private boolean avoidFallDamage = true;
        private double maxFallDistance = 3.0;
        private double parkourJumpDistance = 4.0; // Max sprint-jump gap (in blocks)
        private double waterCostMultiplier = 5.0;
        private double lavaCostMultiplier = Double.MAX_VALUE; // Avoid lava by default
        private double breakBlockCost = 20.0; // Ticks to break a typical block
        private double placeBlockCost = 5.0;  // Ticks to place a block

        // Getters and setters
        public int getMaxNodeCount() { return maxNodeCount; }
        public boolean isAllowParkour() { return allowParkour; }
        public void setAllowParkour(boolean v) { this.allowParkour = v; }
        public boolean isAllowBlockBreak() { return allowBlockBreak; }
        public boolean isAllowBlockPlace() { return allowBlockPlace; }
        public boolean isAvoidLava() { return avoidLava; }
        public boolean isAvoidFallDamage() { return avoidFallDamage; }
        public double getMaxFallDistance() { return maxFallDistance; }
        public double getParkourJumpDistance() { return parkourJumpDistance; }
        public void setParkourJumpDistance(double d) { this.parkourJumpDistance = d; }
        public double getWaterCostMultiplier() { return waterCostMultiplier; }
        public double getLavaCostMultiplier() { return lavaCostMultiplier; }
        public double getBreakBlockCost() { return breakBlockCost; }
        public double getPlaceBlockCost() { return placeBlockCost; }
    }
}
