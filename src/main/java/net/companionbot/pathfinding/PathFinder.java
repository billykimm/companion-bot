package net.companionbot.pathfinding;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.*;

/**
 * A* Pathfinding Engine — the core movement intelligence.
 * Works client-side by accessing the world from MinecraftClient.
 *
 * Features:
 * - Standard A* with configurable heuristics
 * - Movement cost model (walking, jumping, block breaking/placing, falling)
 * - Async-friendly design (runs on a separate thread)
 * - Supports parkour-enhanced movements when enabled
 * - Handles water, lava, ladders, scaffolding
 */
public class PathFinder {

    private final PathfindingConfig config;
    private MovementHelper movementHelper;

    public PathFinder() {
        this.config = new PathfindingConfig();
    }

    public PathFinder(PathfindingConfig config) {
        this.config = config;
    }

    public PathfindingConfig getConfig() {
        return config;
    }

    /**
     * Get the client-side world (may be null if not in-game).
     */
    private World getWorld() {
        MinecraftClient client = MinecraftClient.getInstance();
        return client != null ? client.world : null;
    }

    /**
     * Calculate a path from start to goal.
     * Returns a Path object, or null if no path found within budget.
     */
    public Path findPath(BlockPos start, BlockPos goal) {
        return findPath(start, goal, config.getMaxNodeCount());
    }

    public Path findPath(BlockPos start, BlockPos goal, int maxNodes) {
        World world = getWorld();
        if (world == null) return null;

        // Create movement helper with current world
        this.movementHelper = new MovementHelper(world, config);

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
                BlockPos nextPos = move.destination();

                if (closedSet.contains(nextPos)) continue;

                double tentativeG = current.gScore + move.cost();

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
     * Heuristic function — Euclidean distance with vertical weighting.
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
        private double parkourJumpDistance = 4.0;
        private double waterCostMultiplier = 5.0;
        private double lavaCostMultiplier = Double.MAX_VALUE;
        private double breakBlockCost = 20.0;
        private double placeBlockCost = 5.0;

        public int getMaxNodeCount() { return maxNodeCount; }
        public void setMaxNodeCount(int v) { this.maxNodeCount = v; }
        public boolean isAllowParkour() { return allowParkour; }
        public void setAllowParkour(boolean v) { this.allowParkour = v; }
        public boolean isAllowBlockBreak() { return allowBlockBreak; }
        public void setAllowBlockBreak(boolean v) { this.allowBlockBreak = v; }
        public boolean isAllowBlockPlace() { return allowBlockPlace; }
        public void setAllowBlockPlace(boolean v) { this.allowBlockPlace = v; }
        public boolean isAvoidLava() { return avoidLava; }
        public void setAvoidLava(boolean v) { this.avoidLava = v; }
        public boolean isAvoidFallDamage() { return avoidFallDamage; }
        public void setAvoidFallDamage(boolean v) { this.avoidFallDamage = v; }
        public double getMaxFallDistance() { return maxFallDistance; }
        public void setMaxFallDistance(double v) { this.maxFallDistance = v; }
        public double getParkourJumpDistance() { return parkourJumpDistance; }
        public void setParkourJumpDistance(double d) { this.parkourJumpDistance = d; }
        public double getWaterCostMultiplier() { return waterCostMultiplier; }
        public void setWaterCostMultiplier(double v) { this.waterCostMultiplier = v; }
        public double getLavaCostMultiplier() { return lavaCostMultiplier; }
        public void setLavaCostMultiplier(double v) { this.lavaCostMultiplier = v; }
        public double getBreakBlockCost() { return breakBlockCost; }
        public void setBreakBlockCost(double v) { this.breakBlockCost = v; }
        public double getPlaceBlockCost() { return placeBlockCost; }
        public void setPlaceBlockCost(double v) { this.placeBlockCost = v; }
    }
}
