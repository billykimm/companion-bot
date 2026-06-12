package net.companionbot.pathfinding;

/**
 * Movement costs in ticks. Tuned to match vanilla Minecraft mechanics.
 *
 * Key reference values:
 * - Walking: 4.317 blocks/sec → ~4.6 ticks per block
 * - Sprinting: 5.612 blocks/sec → ~3.5 ticks per block
 * - Jumping adds ~5 ticks of cooldown
 * - Block breaking varies by tool and block hardness
 */
public final class MovementCost {

    // Walking
    public static final double WALK = 4.6;           // Normal walk, 1 block
    public static final double WALK_DIAGONAL = 5.5;   // Diagonal walk (sqrt(2) * WALK, slightly less efficient)
    public static final double SPRINT = 3.5;          // Sprint, 1 block (faster but costs hunger)

    // Jumping
    public static final double JUMP_UP = 10.0;        // Jump up 1 block (walk + jump cooldown)
    public static final double PILLAR_JUMP = 15.0;    // Place block + jump (higher cost due to block place)

    // Falling
    public static final double FALL_1 = 1.0;          // Safe fall, 1 block
    public static final double FALL_2 = 3.0;          // 2-block fall (small risk)
    public static final double FALL_3 = 6.0;          // 3-block fall (possible damage)

    // Ladders
    public static final double LADDER_UP = 12.0;      // Climb ladder up 1 block (slow!)
    public static final double LADDER_DOWN = 6.0;     // Climb ladder down 1 block

    // Water
    public static final double WATER_SWIM = 15.0;     // Swim 1 block in water (slow!)

    // Parkour (sprint-jump costs — higher because of precision and risk)
    public static final double PARKOUR_2_GAP = 8.0;   // Jump across 2-block gap
    public static final double PARKOUR_3_GAP = 12.0;  // Jump across 3-block gap (requires sprint)
    public static final double PARKOUR_4_GAP = 18.0;  // Jump across 4-block gap (requires perfect momentum)
    public static final double PARKOUR_ELEVATED = 15.0; // Jump to elevated platform across gap

    // Block interaction
    public static final double BREAK_BLOCK_BASE = 20.0; // Base cost to break a block (modified by hardness)
    public static final double PLACE_BLOCK = 5.0;       // Place a block (quick)

    private MovementCost() {} // No instantiation
}
