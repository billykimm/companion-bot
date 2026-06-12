package net.companionbot.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.companionbot.ai.BotManager;
import net.companionbot.ai.TaskType;
import net.companionbot.entity.BotEntity;
import net.minecraft.command.CommandRegistryAccess;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

import java.util.Optional;

/**
 * All bot commands:
 *   /bot spawn            — Spawn a companion bot
 *   /bot mine <ore> [n]   — Mine n of a specific ore (e.g., /bot mine diamond 100)
 *   /bot pvp [target]     — Enter PvP mode, attack nearby player/mob
 *   /bot parkour          — Toggle parkour mode (enhanced movement)
 *   /bot follow           — Follow the owner
 *   /bot stop             — Stop all tasks
 *   /bot come             — Pathfind to owner's position
 *   /bot goto <x> <y> <z>— Pathfind to coordinates
 *   /bot inv              — Show bot inventory
 *   /bot give <item> [n]  — Give items to bot from your inventory
 *   /bot status           — Show what the bot is doing
 *   /bot despawn          — Remove the bot
 */
public class BotCommandManager {

    public static void registerAll(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("bot")
            .requires(source -> source.hasPermissionLevel(0)) // Anyone can use

            // ===== SPAWN =====
            .then(CommandManager.literal("spawn")
                .executes(BotCommandManager::spawnBot))

            // ===== MINE =====
            .then(CommandManager.literal("mine")
                .then(CommandManager.argument("ore", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        for (String ore : ORES) builder.suggest(ore);
                        return builder.buildFuture();
                    })
                    .executes(ctx -> mineOre(ctx, StringArgumentType.getString(ctx, "ore"), 1))
                    .then(CommandManager.argument("count", IntegerArgumentType.integer(1, 2304))
                        .executes(ctx -> mineOre(ctx, StringArgumentType.getString(ctx, "ore"),
                            IntegerArgumentType.getInteger(ctx, "count"))))))

            // ===== PVP =====
            .then(CommandManager.literal("pvp")
                .executes(BotCommandManager::pvpNearby)
                .then(CommandManager.argument("target", StringArgumentType.word())
                    .executes(ctx -> pvpTarget(ctx, StringArgumentType.getString(ctx, "target")))))

            // ===== PARKOUR =====
            .then(CommandManager.literal("parkour")
                .executes(BotCommandManager::toggleParkour))

            // ===== FOLLOW =====
            .then(CommandManager.literal("follow")
                .executes(BotCommandManager::followOwner))

            // ===== STOP =====
            .then(CommandManager.literal("stop")
                .executes(BotCommandManager::stopBot))

            // ===== COME =====
            .then(CommandManager.literal("come")
                .executes(BotCommandManager::comeToOwner))

            // ===== GOTO =====
            .then(CommandManager.literal("goto")
                .then(CommandManager.argument("x", IntegerArgumentType.integer())
                    .then(CommandManager.argument("y", IntegerArgumentType.integer())
                        .then(CommandManager.argument("z", IntegerArgumentType.integer())
                            .executes(ctx -> gotoCoords(ctx,
                                IntegerArgumentType.getInteger(ctx, "x"),
                                IntegerArgumentType.getInteger(ctx, "y"),
                                IntegerArgumentType.getInteger(ctx, "z")))))))

            // ===== INVENTORY =====
            .then(CommandManager.literal("inv")
                .executes(BotCommandManager::showInventory))

            // ===== GIVE =====
            .then(CommandManager.literal("give")
                .then(CommandManager.argument("item", StringArgumentType.word())
                    .executes(ctx -> giveItem(ctx, StringArgumentType.getString(ctx, "item"), 1))
                    .then(CommandManager.argument("count", IntegerArgumentType.integer(1))
                        .executes(ctx -> giveItem(ctx,
                            StringArgumentType.getString(ctx, "item"),
                            IntegerArgumentType.getInteger(ctx, "count"))))))

            // ===== STATUS =====
            .then(CommandManager.literal("status")
                .executes(BotCommandManager::showStatus))

            // ===== DESPAWN =====
            .then(CommandManager.literal("despawn")
                .executes(BotCommandManager::despawnBot))
        );
    }

    // ==================== COMMAND IMPLEMENTATIONS ====================

    private static int spawnBot(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        ServerCommandSource source = ctx.getSource();
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ServerWorld world = player.getServerWorld();

        // Check if player already has a bot
        Optional<BotEntity> existing = BotManager.getInstance().getBotForPlayer(player.getUuid());
        if (existing.isPresent()) {
            source.sendError(Text.literal("§cYou already have a companion! Use /bot despawn first."));
            return 0;
        }

        // Spawn the bot near the player
        BotEntity bot = BotEntity.BOT_ENTITY_TYPE.create(world);
        if (bot == null) {
            source.sendError(Text.literal("§cFailed to create bot entity!"));
            return 0;
        }

        BlockPos spawnPos = player.getBlockPos().add(
            world.random.nextInt(3) - 1, 0, world.random.nextInt(3) - 1
        );
        bot.refreshPositionAndAngles(spawnPos, player.getYaw(), 0);
        bot.setOwner(player.getUuid());
        bot.setCustomName(Text.literal("§a" + player.getName().getString() + "'s Bot"));
        world.spawnEntity(bot);

        BotManager.getInstance().registerBot(player.getUuid(), bot);

        source.sendFeedback(() -> Text.literal("§7[Bot] §aCompanion spawned! Use /bot mine, /bot pvp, or /bot follow"),
            false);
        return 1;
    }

    private static int mineOre(CommandContext<ServerCommandSource> ctx, String ore, int count) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        Optional<BotEntity> botOpt = BotManager.getInstance().getBotForPlayer(player.getUuid());

        if (botOpt.isEmpty()) {
            ctx.getSource().sendError(Text.literal("§cNo bot! Use /bot spawn first."));
            return 0;
        }

        BotEntity bot = botOpt.get();
        bot.getBotBrain().setTask(TaskType.MINE, ore + ":" + count);

        ctx.getSource().sendFeedback(() ->
            Text.literal("§7[Bot] §eMining " + count + "x " + ore + "..."), false);
        return 1;
    }

    private static int pvpNearby(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        Optional<BotEntity> botOpt = BotManager.getInstance().getBotForPlayer(player.getUuid());

        if (botOpt.isEmpty()) {
            ctx.getSource().sendError(Text.literal("§cNo bot! Use /bot spawn first."));
            return 0;
        }

        BotEntity bot = botOpt.get();
        bot.getBotBrain().setTask(TaskType.PVP, "nearest");

        ctx.getSource().sendFeedback(() -> Text.literal("§7[Bot] §cPvP mode engaged! Attacking nearest hostile."), false);
        return 1;
    }

    private static int pvpTarget(CommandContext<ServerCommandSource> ctx, String targetName) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        Optional<BotEntity> botOpt = BotManager.getInstance().getBotForPlayer(player.getUuid());

        if (botOpt.isEmpty()) {
            ctx.getSource().sendError(Text.literal("§cNo bot! Use /bot spawn first."));
            return 0;
        }

        BotEntity bot = botOpt.get();
        bot.getBotBrain().setTask(TaskType.PVP, targetName);

        ctx.getSource().sendFeedback(() ->
            Text.literal("§7[Bot] §cPvP mode: targeting " + targetName), false);
        return 1;
    }

    private static int toggleParkour(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        Optional<BotEntity> botOpt = BotManager.getInstance().getBotForPlayer(player.getUuid());

        if (botOpt.isEmpty()) {
            ctx.getSource().sendError(Text.literal("§cNo bot! Use /bot spawn first."));
            return 0;
        }

        BotEntity bot = botOpt.get();
        boolean parkour = bot.getBotBrain().toggleParkour();

        ctx.getSource().sendFeedback(() ->
            Text.literal("§7[Bot] §bParkour mode: " + (parkour ? "§aON" : "§cOFF")), false);
        return 1;
    }

    private static int followOwner(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        Optional<BotEntity> botOpt = BotManager.getInstance().getBotForPlayer(player.getUuid());

        if (botOpt.isEmpty()) {
            ctx.getSource().sendError(Text.literal("§cNo bot! Use /bot spawn first."));
            return 0;
        }

        botOpt.get().getBotBrain().setTask(TaskType.FOLLOW, player.getName().getString());

        ctx.getSource().sendFeedback(() -> Text.literal("§7[Bot] §aFollowing you!"), false);
        return 1;
    }

    private static int stopBot(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        Optional<BotEntity> botOpt = BotManager.getInstance().getBotForPlayer(player.getUuid());

        if (botOpt.isEmpty()) {
            ctx.getSource().sendError(Text.literal("§cNo bot! Use /bot spawn first."));
            return 0;
        }

        botOpt.get().getBotBrain().setIdle();
        ctx.getSource().sendFeedback(() -> Text.literal("§7[Bot] §7Stopped all tasks."), false);
        return 1;
    }

    private static int comeToOwner(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        Optional<BotEntity> botOpt = BotManager.getInstance().getBotForPlayer(player.getUuid());

        if (botOpt.isEmpty()) {
            ctx.getSource().sendError(Text.literal("§cNo bot! Use /bot spawn first."));
            return 0;
        }

        BotEntity bot = botOpt.get();
        BlockPos target = player.getBlockPos();
        bot.getBotBrain().setTask(TaskType.GOTO, target.getX() + ":" + target.getY() + ":" + target.getZ());

        ctx.getSource().sendFeedback(() -> Text.literal("§7[Bot] §aComing to you!"), false);
        return 1;
    }

    private static int gotoCoords(CommandContext<ServerCommandSource> ctx, int x, int y, int z) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        Optional<BotEntity> botOpt = BotManager.getInstance().getBotForPlayer(player.getUuid());

        if (botOpt.isEmpty()) {
            ctx.getSource().sendError(Text.literal("§cNo bot! Use /bot spawn first."));
            return 0;
        }

        botOpt.get().getBotBrain().setTask(TaskType.GOTO, x + ":" + y + ":" + z);

        ctx.getSource().sendFeedback(() ->
            Text.literal("§7[Bot] §aGoing to " + x + ", " + y + ", " + z), false);
        return 1;
    }

    private static int showInventory(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        Optional<BotEntity> botOpt = BotManager.getInstance().getBotForPlayer(player.getUuid());

        if (botOpt.isEmpty()) {
            ctx.getSource().sendError(Text.literal("§cNo bot! Use /bot spawn first."));
            return 0;
        }

        player.sendMessage(Text.literal("§7[Bot] §fInventory:"), false);
        // Simplified — you'd iterate and list items
        player.sendMessage(Text.literal("§7  (Inventory display — implement detailed listing)"), false);
        return 1;
    }

    private static int giveItem(CommandContext<ServerCommandSource> ctx, String item, int count) throws CommandSyntaxException {
        // Simplified — transfer items from player to bot
        ctx.getSource().sendFeedback(() ->
            Text.literal("§7[Bot] §fGive command received (implement item transfer)"), false);
        return 1;
    }

    private static int showStatus(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        Optional<BotEntity> botOpt = BotManager.getInstance().getBotForPlayer(player.getUuid());

        if (botOpt.isEmpty()) {
            ctx.getSource().sendError(Text.literal("§cNo bot! Use /bot spawn first."));
            return 0;
        }

        BotEntity bot = botOpt.get();
        TaskType task = bot.getBotBrain().getCurrentTask();
        String taskStr = task != null ? task.name() : "IDLE";
        boolean parkour = bot.getBotBrain().isParkourEnabled();

        player.sendMessage(Text.literal("§7[Bot] §fStatus:"), false);
        player.sendMessage(Text.literal("§7  Task: §e" + taskStr), false);
        player.sendMessage(Text.literal("§7  Parkour: " + (parkour ? "§aON" : "§cOFF")), false);
        player.sendMessage(Text.literal("§7  Health: §c" + bot.getHealth() + "/" + bot.getMaxHealth()), false);
        player.sendMessage(Text.literal("§7  Position: §f" +
            bot.getBlockPos().toShortString()), false);
        return 1;
    }

    private static int despawnBot(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
        Optional<BotEntity> botOpt = BotManager.getInstance().getBotForPlayer(player.getUuid());

        if (botOpt.isEmpty()) {
            ctx.getSource().sendError(Text.literal("§cNo bot to despawn!"));
            return 0;
        }

        BotEntity bot = botOpt.get();
        bot.discard();
        BotManager.getInstance().unregisterBot(player.getUuid());

        ctx.getSource().sendFeedback(() -> Text.literal("§7[Bot] §cCompanion despawned."), false);
        return 1;
    }

    // Ore suggestions
    private static final String[] ORES = {
        "diamond", "iron", "gold", "emerald", "lapis", "redstone",
        "coal", "copper", "netherite", "ancient_debris", "quartz",
        "nether_gold", "deepslate_diamond", "deepslate_iron", "deepslate_gold",
        "deepslate_emerald", "deepslate_lapis", "deepslate_redstone", "deepslate_copper"
    };
}
