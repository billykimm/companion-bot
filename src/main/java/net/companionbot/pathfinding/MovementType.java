package net.companionbot.pathfinding;

/**
 * Types of movements the bot can perform.
 * Each type maps to specific input sequences in the PathExecutor.
 */
public enum MovementType {
    WALK,           // Normal walking on flat ground
    WALK_DIAGONAL,  // Diagonal walking
    JUMP_UP,        // Jump up 1 block
    DROP_DOWN,      // Drop down 1-3 blocks
    LADDER_CLIMB,   // Climb a ladder or vine
    WATER_SWIM,     // Swim through water
    PARKOUR_JUMP,   // Sprint-jump across a gap (2-4 blocks)
    PILLAR_JUMP,    // Place block beneath and jump up
    BRIDGE,         // Place block ahead and walk (bridge over gap)
    BLOCK_BREAK,    // Break a block to pass through
    SPRINT,         // Sprint on flat ground (faster but costs more hunger)
    COMBAT_DODGE,   // Strafe/dodge during PvP
    COMBAT_ATTACK,  // Move toward target for attack
}
