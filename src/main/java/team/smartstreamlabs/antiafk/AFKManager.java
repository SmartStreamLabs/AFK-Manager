package team.smartstreamlabs.antiafk;

import net.minecraft.particle.DustParticleEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.network.packet.s2c.play.PlayerListS2CPacket;
import net.minecraft.server.PlayerConfigEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.ColorHelper;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class AFKManager {
    private static final long TICKS_PER_SECOND = 20L;
    private static final long TICKS_PER_MINUTE = TICKS_PER_SECOND * 60L;
    private static final long AFK_ANNOUNCEMENT_TICKS = 5L * TICKS_PER_MINUTE;
    private static final int SAFE_ZONE_SEGMENTS = 48;
    private static final DustParticleEffect SAFE_ZONE_PARTICLE = new DustParticleEffect(ColorHelper.getArgb(255, 255, 0, 0), 1.25F);

    private final Map<UUID, PlayerState> playerStates = new HashMap<>();
    private final ConfigManager.ModConfig config;
    private final Set<String> kickBlacklist;
    private long currentTick;

    public AFKManager(ConfigManager.ModConfig config) {
        this.config = config;
        this.kickBlacklist = new HashSet<>();
        for (String entry : config.kickBlacklist) {
            if (entry != null && !entry.isBlank()) {
                this.kickBlacklist.add(entry.trim().toLowerCase(Locale.ROOT));
            }
        }
    }

    public void tick(MinecraftServer server) {
        this.currentTick++;

        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            PlayerState state = this.playerStates.computeIfAbsent(player.getUuid(), uuid -> PlayerState.fromPlayer(player, this.currentTick));
            this.updateActivity(player, state);

            if (!state.afk && !state.manualAfk && this.currentTick - state.lastActionTick >= this.getAfkTimeoutTicks()) {
                this.setAfk(player, state, true, false);
            }

            if (state.afk && !state.longAfkAnnounced && state.afkSinceTick >= 0L && this.currentTick - state.afkSinceTick >= AFK_ANNOUNCEMENT_TICKS) {
                this.broadcastLongAfk(server, player, state);
            }

            if (state.afk && this.shouldKick(player, state)) {
                player.networkHandler.disconnect(Text.literal("You were kicked for being AFK too long"));
            }
        }

        if (this.currentTick % TICKS_PER_SECOND == 0L) {
            this.renderSafeZone(server);
        }
    }

    public void track(ServerPlayerEntity player) {
        this.playerStates.put(player.getUuid(), PlayerState.fromPlayer(player, this.currentTick));
        this.clearAfk(player);
    }

    public void untrack(UUID playerUuid) {
        this.playerStates.remove(playerUuid);
    }

    public void clear() {
        this.playerStates.clear();
        this.currentTick = 0L;
    }

    public void recordChatActivity(ServerPlayerEntity player) {
        PlayerState state = this.playerStates.computeIfAbsent(player.getUuid(), uuid -> PlayerState.fromPlayer(player, this.currentTick));
        state.capture(player, this.currentTick);
        if (state.afk) {
            this.setAfk(player, state, false, false);
        }
    }

    public boolean toggleManualAfk(ServerPlayerEntity player) {
        PlayerState state = this.playerStates.computeIfAbsent(player.getUuid(), uuid -> PlayerState.fromPlayer(player, this.currentTick));
        if (state.afk && state.manualAfk) {
            this.setAfk(player, state, false, false);
            return false;
        }

        this.setAfk(player, state, true, true);
        return true;
    }

    public boolean isAfk(ServerPlayerEntity player) {
        return this.isAfk(player.getUuid());
    }

    public boolean isAfk(UUID playerUuid) {
        PlayerState state = this.playerStates.get(playerUuid);
        return state != null && state.afk;
    }

    public boolean shouldExcludeFromSleep(ServerPlayerEntity player) {
        return this.config.excludeAfkFromSleep && this.isAfk(player);
    }

    public List<AfkEntry> getAfkPlayers(MinecraftServer server) {
        List<AfkEntry> afkEntries = new ArrayList<>();
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            PlayerState state = this.playerStates.get(player.getUuid());
            if (state != null && state.afk) {
                long currentSessionTicks = this.currentTick - state.afkSinceTick;
                long longestSessionTicks = Math.max(state.longestAfkSessionTicks, currentSessionTicks);
                afkEntries.add(new AfkEntry(player.getName().getString(), currentSessionTicks, state.afkCount, longestSessionTicks));
            }
        }

        afkEntries.sort(Comparator.comparing(AfkEntry::playerName));
        return afkEntries;
    }

    public String formatDuration(long ticks) {
        long totalSeconds = Math.max(0L, ticks / TICKS_PER_SECOND);
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        return "%02d:%02d".formatted(minutes, seconds);
    }

    private void updateActivity(ServerPlayerEntity player, PlayerState state) {
        if (!state.hasMovedHorizontally(player)) {
            return;
        }

        state.capture(player, this.currentTick);
        if (state.afk) {
            this.setAfk(player, state, false, false);
        }
    }

    private void setAfk(ServerPlayerEntity player, PlayerState state, boolean afk, boolean manualAfk) {
        boolean wasAfk = state.afk;
        long previousAfkSinceTick = state.afkSinceTick;
        state.afk = afk;
        state.manualAfk = manualAfk;

        if (afk) {
            state.afkSinceTick = this.currentTick;
            state.longAfkAnnounced = false;
            if (!wasAfk) {
                state.afkCount++;
            }
        } else {
            state.lastActionTick = this.currentTick;
            state.afkSinceTick = -1L;
            state.longAfkAnnounced = false;
            if (wasAfk && previousAfkSinceTick >= 0L) {
                long afkDuration = this.currentTick - previousAfkSinceTick;
                state.longestAfkSessionTicks = Math.max(state.longestAfkSessionTicks, afkDuration);
                this.broadcastAfkReturn(player, afkDuration);
            }
        }

        this.refreshPlayerListName(player);
    }

    private void clearAfk(ServerPlayerEntity player) {
        PlayerState state = this.playerStates.get(player.getUuid());
        if (state != null) {
            state.afk = false;
            state.manualAfk = false;
            state.afkSinceTick = -1L;
            state.longAfkAnnounced = false;
        }
        this.refreshPlayerListName(player);
    }

    private long getAfkTimeoutTicks() {
        return this.config.afkTimeoutSeconds * TICKS_PER_SECOND;
    }

    private long getAfkKickTicks() {
        return this.config.afkKickMinutes * TICKS_PER_MINUTE;
    }

    private boolean shouldKick(ServerPlayerEntity player, PlayerState state) {
        return this.config.enableAfkKick
                && !player.getCommandSource().getServer().getPlayerManager().isOperator(new PlayerConfigEntry(player.getGameProfile()))
                && !this.kickBlacklist.contains(player.getGameProfile().name().toLowerCase(Locale.ROOT))
                && !this.isInsideSafeZone(player)
                && state.afkSinceTick >= 0L
                && this.currentTick - state.afkSinceTick >= this.getAfkKickTicks();
    }

    private void broadcastLongAfk(MinecraftServer server, ServerPlayerEntity player, PlayerState state) {
        state.longAfkAnnounced = true;
        String duration = this.formatDuration(this.currentTick - state.afkSinceTick);
        server.getPlayerManager().broadcast(
                Text.literal(player.getGameProfile().name() + " is now AFK (" + duration + ").").formatted(Formatting.YELLOW),
                false
        );
    }

    private void broadcastAfkReturn(ServerPlayerEntity player, long afkTicks) {
        MinecraftServer server = player.getCommandSource().getServer();
        if (server == null) {
            return;
        }

        String duration = this.formatDuration(afkTicks);
        server.getPlayerManager().broadcast(
                Text.literal(player.getGameProfile().name() + " is no longer AFK. He was AFK for " + duration + ".").formatted(Formatting.YELLOW),
                false
        );
    }

    public Text getAfkListName(ServerPlayerEntity player) {
        return Text.literal("[AFK] ").append(player.getName().copy());
    }

    private void refreshPlayerListName(ServerPlayerEntity player) {
        MinecraftServer server = player.getCommandSource().getServer();
        if (server == null) {
            return;
        }
        server.getPlayerManager().sendToAll(PlayerListS2CPacket.entryFromPlayer(List.of(player)));
    }

    public boolean setSafeZone(ServerPlayerEntity player) {
        this.config.safeZone.enabled = true;
        this.config.safeZone.dimension = player.getEntityWorld().getRegistryKey().getValue().toString();
        this.config.safeZone.x = player.getX();
        this.config.safeZone.y = player.getY();
        this.config.safeZone.z = player.getZ();
        ConfigManager.save();
        return true;
    }

    public boolean clearSafeZone() {
        boolean hadSafeZone = this.config.safeZone.enabled;
        this.config.safeZone = new ConfigManager.SafeZone();
        ConfigManager.save();
        return hadSafeZone;
    }

    public String describeSafeZone() {
        if (!this.config.safeZone.enabled) {
            return "No AFK safe zone is set.";
        }

        return "AFK safe zone: "
                + this.config.safeZone.dimension
                + " @ "
                + this.formatCoordinate(this.config.safeZone.x) + ", "
                + this.formatCoordinate(this.config.safeZone.y) + ", "
                + this.formatCoordinate(this.config.safeZone.z)
                + " | Radius: " + this.formatCoordinate(this.config.afkSafeZoneRadius);
    }

    private boolean isInsideSafeZone(ServerPlayerEntity player) {
        if (!this.config.safeZone.enabled || this.config.safeZone.dimension == null || this.config.safeZone.dimension.isBlank()) {
            return false;
        }

        if (!player.getEntityWorld().getRegistryKey().getValue().toString().equals(this.config.safeZone.dimension)) {
            return false;
        }

        double dx = player.getX() - this.config.safeZone.x;
        double dz = player.getZ() - this.config.safeZone.z;
        double radius = this.config.afkSafeZoneRadius;
        return dx * dx + dz * dz <= radius * radius;
    }

    private void renderSafeZone(MinecraftServer server) {
        if (!this.config.safeZone.enabled || this.config.safeZone.dimension == null || this.config.safeZone.dimension.isBlank()) {
            return;
        }

        Identifier dimensionId = Identifier.tryParse(this.config.safeZone.dimension);
        if (dimensionId == null) {
            return;
        }

        ServerWorld world = server.getWorld(RegistryKey.of(RegistryKeys.WORLD, dimensionId));
        if (world == null) {
            return;
        }

        double radius = this.config.afkSafeZoneRadius;
        double centerX = this.config.safeZone.x;
        double centerY = this.config.safeZone.y + 0.1D;
        double centerZ = this.config.safeZone.z;

        for (int index = 0; index < SAFE_ZONE_SEGMENTS; index++) {
            double angle = (Math.PI * 2.0D * index) / SAFE_ZONE_SEGMENTS;
            double x = centerX + Math.cos(angle) * radius;
            double z = centerZ + Math.sin(angle) * radius;
            world.spawnParticles(SAFE_ZONE_PARTICLE, x, centerY, z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }

    private String formatCoordinate(double value) {
        return "%.1f".formatted(value);
    }

    public record AfkEntry(String playerName, long afkTicks, int afkCount, long longestAfkTicks) {
    }

    private static final class PlayerState {
        private Vec3d position;
        private long lastActionTick;
        private long afkSinceTick;
        private long longestAfkSessionTicks;
        private boolean afk;
        private boolean manualAfk;
        private boolean longAfkAnnounced;
        private int afkCount;

        private PlayerState(Vec3d position, long currentTick) {
            this.position = position;
            this.lastActionTick = currentTick;
            this.afkSinceTick = -1L;
        }

        public static PlayerState fromPlayer(ServerPlayerEntity player, long currentTick) {
            return new PlayerState(new Vec3d(player.getX(), player.getY(), player.getZ()), currentTick);
        }

        public boolean hasMovedHorizontally(ServerPlayerEntity player) {
            Vec3d currentPosition = new Vec3d(player.getX(), player.getY(), player.getZ());
            return Double.compare(this.position.x, currentPosition.x) != 0
                    || Double.compare(this.position.z, currentPosition.z) != 0;
        }

        public void capture(ServerPlayerEntity player, long currentTick) {
            this.position = new Vec3d(player.getX(), player.getY(), player.getZ());
            this.lastActionTick = currentTick;
            this.manualAfk = false;
        }
    }
}
