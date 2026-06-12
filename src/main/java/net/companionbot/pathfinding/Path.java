package net.companionbot.pathfinding;

import net.minecraft.util.math.BlockPos;

import java.util.List;

/**
 * A calculated path — a sequence of movements from A to B.
 */
public class Path {

    private final List<MovementOption> movements;
    private final double totalCost;
    private boolean isPartial;
    private long computeTimeMs;
    private int nodesExplored;
    private int currentStep;

    public Path(List<MovementOption> movements, double totalCost) {
        this.movements = movements;
        this.totalCost = totalCost;
        this.currentStep = 0;
    }

    public List<MovementOption> getMovements() {
        return movements;
    }

    public double getTotalCost() {
        return totalCost;
    }

    public boolean isPartial() {
        return isPartial;
    }

    public void setPartial(boolean partial) {
        isPartial = partial;
    }

    public long getComputeTimeMs() {
        return computeTimeMs;
    }

    public void setComputeTimeMs(long ms) {
        this.computeTimeMs = ms;
    }

    public int getNodesExplored() {
        return nodesExplored;
    }

    public void setNodesExplored(int nodes) {
        this.nodesExplored = nodes;
    }

    /**
     * Get the current movement step.
     */
    public MovementOption current() {
        if (currentStep < movements.size()) {
            return movements.get(currentStep);
        }
        return null;
    }

    /**
     * Advance to the next movement step.
     */
    public boolean advance() {
        currentStep++;
        return currentStep < movements.size();
    }

    /**
     * Is the path complete (all steps executed)?
     */
    public boolean isFinished() {
        return currentStep >= movements.size();
    }

    /**
     * Get the final position in the path.
     */
    public BlockPos getDestination() {
        if (movements.isEmpty()) return null;
        return movements.get(movements.size() - 1).destination();
    }

    /**
     * Get remaining step count.
     */
    public int remainingSteps() {
        return movements.size() - currentStep;
    }

    /**
     * Get total path length in blocks.
     */
    public int length() {
        return movements.size();
    }

    /**
     * Check if the path has any steps.
     */
    public boolean isEmpty() {
        return movements.isEmpty();
    }

    /**
     * Get a specific step by index.
     */
    public MovementOption getStep(int index) {
        if (index >= 0 && index < movements.size()) {
            return movements.get(index);
        }
        return null;
    }

    /**
     * Get the end position of the path.
     */
    public BlockPos getEnd() {
        return getDestination();
    }

    @Override
    public String toString() {
        return String.format("Path{steps=%d, cost=%.1f, partial=%s, time=%dms, nodes=%d}",
            movements.size(), totalCost, isPartial, computeTimeMs, nodesExplored);
    }
}
