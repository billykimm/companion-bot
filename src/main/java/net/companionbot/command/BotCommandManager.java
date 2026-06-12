package net.companionbot.command;

import net.companionbot.ai.BotBrain;
import net.companionbot.ai.TaskType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Client-side command manager for /bot commands.
 * Uses Fabric's ClientCommand API so commands work in both
 * singleplayer AND multiplayer without server-side installation.
 *
 * Commands:
 *   /bot mine <ore> [count]    - Mine a specific ore
 *   /bot pvp                   - Enter PvP mode
 *   /bot parkour               - Enter parkour mode
 *   /bot follow                - Follow nearest player
 *   /bot goto <x> <y> <z>     - Go to coordinates
 *   /bot come                  - Come to your position
 *   /bot stop                  - Stop all tasks
 *   /bot status                - Show current status
 *   /bot help                  - Show help
 */
public class BotCommandManager {

    private static final List<String> ORE_NAMES = List.of(
        "diamond", "iron", "gold", "coal", "copper",
        "lapis", "redstone", "emerald", "netherite",
        "quartz", "nether_gold"
    );

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("bot")

                // /bot mine <ore> [count]
                .then(ClientCommandManager.literal("mine")
                    .then(ClientCommandManager.argument("ore", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            String input = builder.getRemaining().toLowerCase();
                            for (String ore : ORE_NAMES) {
                                if (ore.startsWith(input)) {
                                    builder.suggest(ore);
                                }
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> {
                            String ore = StringArgumentType.getString(ctx, "ore");
                            BotBrain.getInstance().setMiningTarget(ore);
                            BotBrain.getInstance().startTask(TaskType.MINE, ore);
                            return 1;
                        })
                        .then(ClientCommandManager.argument("count", IntegerArgumentType.integer(1))
                            .executes(ctx -> {
                                String ore = StringArgumentType.getString(ctx, "ore");
                                int count = IntegerArgumentType.getInteger(ctx, "count");
                                String args = ore + " " + count;
                                BotBrain.getInstance().setMiningTarget(ore);
                                BotBrain.getInstance().startTask(TaskType.MINE, args);
                                return 1;
                            })
                        )
                    )
                )

                // /bot pvp
                .then(ClientCommandManager.literal("pvp")
                    .executes(ctx -> {
                        BotBrain.getInstance().startTask(TaskType.PVP, "");
                        return 1;
                    })
                )

                // /bot parkour
                .then(ClientCommandManager.literal("parkour")
                    .executes(ctx -> {
                        BotBrain.getInstance().startTask(TaskType.PARKOUR, "");
                        return 1;
                    })
                )

                // /bot follow
                .then(ClientCommandManager.literal("follow")
                    .executes(ctx -> {
                        BotBrain.getInstance().startTask(TaskType.FOLLOW, "");
                        return 1;
                    })
                )

                // /bot goto <x> <y> <z>
                .then(ClientCommandManager.literal("goto")
                    .then(ClientCommandManager.argument("x", IntegerArgumentType.integer())
                        .then(ClientCommandManager.argument("y", IntegerArgumentType.integer())
                            .then(ClientCommandManager.argument("z", IntegerArgumentType.integer())
                                .executes(ctx -> {
                                    int x = IntegerArgumentType.getInteger(ctx, "x");
                                    int y = IntegerArgumentType.getInteger(ctx, "y");
                                    int z = IntegerArgumentType.getInteger(ctx, "z");
                                    BotBrain.getInstance().setTargetPos(new BlockPos(x, y, z));
                                    BotBrain.getInstance().startTask(TaskType.GOTO, x + " " + y + " " + z);
                                    return 1;
                                })
                            )
                        )
                    )
                )

                // /bot come — come to your current position
                .then(ClientCommandManager.literal("come")
                    .executes(ctx -> {
                        FabricClientCommandSource source = ctx.getSource();
                        var player = source.getPlayer();
                        if (player != null) {
                            BlockPos pos = player.getBlockPos();
                            BotBrain.getInstance().setTargetPos(pos);
                            BotBrain.getInstance().startTask(TaskType.GOTO, "come " + pos.toShortString());
                        } else {
                            source.sendFeedback(Text.literal("§c[CompanionBot] §rNo player found"));
                        }
                        return 1;
                    })
                )

                // /bot stop
                .then(ClientCommandManager.literal("stop")
                    .executes(ctx -> {
                        BotBrain.getInstance().cancelCurrentTask();
                        ctx.getSource().sendFeedback(Text.literal("§b[CompanionBot] §rAll tasks stopped"));
                        return 1;
                    })
                )

                // /bot emergency
                .then(ClientCommandManager.literal("emergency")
                    .executes(ctx -> {
                        BotBrain.getInstance().emergencyStop();
                        ctx.getSource().sendFeedback(Text.literal("§c[CompanionBot] §rEMERGENCY STOP"));
                        return 1;
                    })
                )

                // /bot status
                .then(ClientCommandManager.literal("status")
                    .executes(ctx -> {
                        String status = BotBrain.getInstance().getStatus();
                        ctx.getSource().sendFeedback(Text.literal("§b[CompanionBot] §r" + status));
                        return 1;
                    })
                )

                // /bot help
                .then(ClientCommandManager.literal("help")
                    .executes(ctx -> {
                        FabricClientCommandSource source = ctx.getSource();
                        source.sendFeedback(Text.literal("§b§l[CompanionBot] §r§7Commands:"));
                        source.sendFeedback(Text.literal("§7  /bot mine <ore> [count] §f- Mine an ore"));
                        source.sendFeedback(Text.literal("§7  /bot pvp §f- Enter PvP mode"));
                        source.sendFeedback(Text.literal("§7  /bot parkour §f- Enter parkour mode"));
                        source.sendFeedback(Text.literal("§7  /bot follow §f- Follow nearest player"));
                        source.sendFeedback(Text.literal("§7  /bot goto <x> <y> <z> §f- Go to coords"));
                        source.sendFeedback(Text.literal("§7  /bot come §f- Come to your position"));
                        source.sendFeedback(Text.literal("§7  /bot stop §f- Stop all tasks"));
                        source.sendFeedback(Text.literal("§7  /bot emergency §f- Emergency stop"));
                        source.sendFeedback(Text.literal("§7  /bot status §f- Show current status"));
                        source.sendFeedback(Text.literal("§7  Ores: diamond, iron, gold, coal, copper, lapis, redstone, emerald, netherite, quartz"));
                        return 1;
                    })
                )
            );
        });
    }
}
