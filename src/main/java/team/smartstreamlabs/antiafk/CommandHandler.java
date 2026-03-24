package team.smartstreamlabs.antiafk;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.PlayerConfigEntry;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.List;

public final class CommandHandler {
    private CommandHandler() {
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher, AFKManager afkManager) {
        dispatcher.register(CommandManager.literal("afk")
                .requires(source -> source.getEntity() instanceof ServerPlayerEntity)
                .executes(context -> toggle(context.getSource(), afkManager))
                .then(CommandManager.literal("list")
                        .executes(context -> list(context.getSource(), afkManager))));

        dispatcher.register(CommandManager.literal("afkzone")
                .requires(source -> source.getEntity() instanceof ServerPlayerEntity player && source.getServer().getPlayerManager().isOperator(new PlayerConfigEntry(player.getGameProfile())))
                .then(CommandManager.literal("set")
                        .executes(context -> setZone(context.getSource(), afkManager)))
                .then(CommandManager.literal("clear")
                        .executes(context -> clearZone(context.getSource(), afkManager)))
                .then(CommandManager.literal("info")
                        .executes(context -> info(context.getSource(), afkManager))));
    }

    private static int toggle(ServerCommandSource source, AFKManager afkManager) {
        ServerPlayerEntity player = source.getPlayer();
        boolean nowAfk = afkManager.toggleManualAfk(player);
        source.sendFeedback(() -> Text.literal(nowAfk ? "You are now AFK." : "You are no longer AFK."), false);
        return 1;
    }

    private static int list(ServerCommandSource source, AFKManager afkManager) {
        List<AFKManager.AfkEntry> afkPlayers = afkManager.getAfkPlayers(source.getServer());
        if (afkPlayers.isEmpty()) {
            source.sendFeedback(() -> Text.literal("There are no AFK players right now."), false);
            return 0;
        }

        source.sendFeedback(() -> Text.literal("AFK players (" + afkPlayers.size() + "):"), false);
        for (AFKManager.AfkEntry afkEntry : afkPlayers) {
            source.sendFeedback(() -> Text.literal(
                    "- " + afkEntry.playerName()
                            + " (" + afkManager.formatDuration(afkEntry.afkTicks()) + ")"
                            + " | AFK count: " + afkEntry.afkCount()
                            + " | Longest: " + afkManager.formatDuration(afkEntry.longestAfkTicks())
            ), false);
        }
        return afkPlayers.size();
    }

    private static int setZone(ServerCommandSource source, AFKManager afkManager) {
        ServerPlayerEntity player = source.getPlayer();
        afkManager.setSafeZone(player);
        source.sendFeedback(() -> Text.literal("AFK safe zone set. " + afkManager.describeSafeZone()), true);
        return 1;
    }

    private static int clearZone(ServerCommandSource source, AFKManager afkManager) {
        boolean removed = afkManager.clearSafeZone();
        source.sendFeedback(() -> Text.literal(removed ? "AFK safe zone cleared." : "No AFK safe zone was set."), true);
        return removed ? 1 : 0;
    }

    private static int info(ServerCommandSource source, AFKManager afkManager) {
        source.sendFeedback(() -> Text.literal(afkManager.describeSafeZone()), false);
        return 1;
    }
}
