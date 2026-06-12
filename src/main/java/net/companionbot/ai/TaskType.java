package net.companionbot.ai;

/**
 * Task types for the AI brain.
 * Each task type maps to a specific engine that handles the behavior.
 */
public enum TaskType {
    IDLE,           // Doing nothing
    FOLLOW,         // Following the player or an entity
    GOTO,           // Going to a specific coordinate
    MINE,           // Mining a specific ore/block
    PVP,            // Fighting entities or players (manual mode)
    PARKOUR,        // Performing parkour moves
    AUTO_DEFEND,    // Auto-defense — fighting back when attacked during another task
    BUILD,          // Building structures (future)
    FARM,           // Farming crops (future)
    EXPLORE,        // Exploring the world (future)
    RETREAT         // Running away from danger
}
