package team.smartstreamlabs.antiafk;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class ConfigManager {
    private static final Logger LOGGER = LoggerFactory.getLogger(AntiAfkMod.MOD_ID);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("anti_afk.json");

    private static ModConfig config = ModConfig.defaults();

    private ConfigManager() {
    }

    public static void load() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            if (Files.notExists(CONFIG_PATH)) {
                config = ModConfig.defaults();
                save();
                return;
            }

            try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
                ModConfig loadedConfig = GSON.fromJson(reader, ModConfig.class);
                config = loadedConfig == null ? ModConfig.defaults() : loadedConfig.sanitized();
            }

            save();
        } catch (IOException exception) {
            LOGGER.error("Failed to load Anti AFK config, using defaults", exception);
            config = ModConfig.defaults();
        }
    }

    public static void save() {
        try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
            GSON.toJson(config, writer);
        } catch (IOException exception) {
            LOGGER.error("Failed to save Anti AFK config", exception);
        }
    }

    public static ModConfig getConfig() {
        return config;
    }

    public static final class ModConfig {
        public int afkTimeoutSeconds = 60;
        public int afkKickMinutes = 15;
        public boolean enableAfkKick = true;
        public boolean excludeAfkFromSleep = true;
        public double afkSafeZoneRadius = 30.0D;
        public List<String> kickBlacklist = new ArrayList<>();
        public SafeZone safeZone = new SafeZone();

        public static ModConfig defaults() {
            return new ModConfig();
        }

        public ModConfig sanitized() {
            this.afkTimeoutSeconds = Math.max(1, this.afkTimeoutSeconds);
            this.afkKickMinutes = Math.max(1, this.afkKickMinutes);
            this.afkSafeZoneRadius = Math.max(1.0D, this.afkSafeZoneRadius);
            if (this.kickBlacklist == null) {
                this.kickBlacklist = new ArrayList<>();
            }
            if (this.safeZone == null) {
                this.safeZone = new SafeZone();
            }
            return this;
        }
    }

    public static final class SafeZone {
        public boolean enabled = false;
        public String dimension = "";
        public double x = 0.0D;
        public double y = 0.0D;
        public double z = 0.0D;
    }
}
