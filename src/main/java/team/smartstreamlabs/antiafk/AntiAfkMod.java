package team.smartstreamlabs.antiafk;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;

public final class AntiAfkMod implements ModInitializer {
    public static final String MOD_ID = "anti_afk";

    private static AFKManager afkManager;

    @Override
    public void onInitialize() {
        ConfigManager.load();
        afkManager = new AFKManager(ConfigManager.getConfig());

        ServerLifecycleEvents.SERVER_STARTED.register(this::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> afkManager.clear());
        ServerTickEvents.END_SERVER_TICK.register(server -> afkManager.tick(server));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> afkManager.track(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> afkManager.untrack(handler.player.getUuid()));
        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) -> {
            afkManager.recordChatActivity(sender);
            return true;
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                CommandHandler.register(dispatcher, afkManager)
        );
    }

    private void onServerStarted(MinecraftServer server) {
        server.getPlayerManager().getPlayerList().forEach(afkManager::track);
    }

    public static AFKManager getAfkManager() {
        return afkManager;
    }
}
