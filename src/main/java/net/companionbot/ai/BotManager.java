package net.companionbot.ai;

import net.companionbot.entity.BotEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages all active bots — one per player.
 * Provides lookup by player UUID and lifecycle management.
 */
public class BotManager {

    private static BotManager instance;
    private final Map<UUID, BotEntity> activeBots = new HashMap<>();
    private final Map<BotEntity, BotBrain> botBrains = new HashMap<>();

    private BotManager() {}

    public static synchronized BotManager getInstance() {
        if (instance == null) {
            instance = new BotManager();
        }
        return instance;
    }

    public void initialize() {
        // Any global initialization
    }

    /**
     * Register a new bot for a player.
     */
    public void registerBot(UUID playerUuid, BotEntity bot) {
        activeBots.put(playerUuid, bot);
        BotBrain brain = new BotBrain(bot);
        botBrains.put(bot, brain);
    }

    /**
     * Unregister a bot (when despawned).
     */
    public void unregisterBot(UUID playerUuid) {
        BotEntity bot = activeBots.remove(playerUuid);
        if (bot != null) {
            botBrains.remove(bot);
        }
    }

    /**
     * Get the bot for a specific player.
     */
    public Optional<BotEntity> getBotForPlayer(UUID playerUuid) {
        return Optional.ofNullable(activeBots.get(playerUuid));
    }

    /**
     * Get the brain for a specific bot entity.
     */
    public BotBrain getBrain(BotEntity bot) {
        return botBrains.get(bot);
    }

    /**
     * Get all active bots.
     */
    public Map<UUID, BotEntity> getActiveBots() {
        return activeBots;
    }
}
