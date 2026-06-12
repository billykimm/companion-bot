package net.companionbot.pathfinding;

import net.minecraft.util.math.BlockPos;

/**
 * A single movement option in the path.
 * Contains the destination, cost, and type of movement.
 * Uses Java record for clean immutable data.
 */
public record MovementOption(BlockPos destination, double cost, MovementType type) {
}
