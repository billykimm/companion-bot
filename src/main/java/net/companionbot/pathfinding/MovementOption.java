package net.companionbot.pathfinding;

import net.minecraft.util.math.BlockPos;

/**
 * A single movement option in the path.
 * Contains the destination, cost, and type of movement.
 */
public class MovementOption {

    /** The block position we're moving to */
    public final BlockPos destination;

    /** Cost of this movement in ticks */
    public final double cost;

    /** Type of movement (for the executor to know how to animate/execute) */
    public final MovementType type;

    public MovementOption(BlockPos destination, double cost, MovementType type) {
        this.destination = destination;
        this.cost = cost;
        this.type = type;
    }
}
