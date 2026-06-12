package net.companionbot.ai;

/**
 * Task types the bot can perform.
 */
public enum TaskType {
    IDLE,           // Standing still, doing nothing
    FOLLOW,         // Following the owner
    GOTO,           // Pathfinding to specific coordinates
    MINE,           // Mining specific ores/blocks
    PVP,            // Fighting a target
    PARKOUR,        // Parkour challenge mode (pathfind with parkour enabled)
    BUILD,          // Building from a schematic
    FARM,           // Farming crops
    EXPLORE,        // Exploring the area
    RETREAT,        // Running away (low health)
}
