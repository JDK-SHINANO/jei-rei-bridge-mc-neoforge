package me.shinano.jeireibridge;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Simple JSON configuration, loaded early from the mod constructor.
 */
public final class BridgeConfig {
    private static final Logger LOGGER = LogManager.getLogger("JEI-REI-Bridge");
    public static final String BRIDGE_REI_PLUGIN_CLASS = "me.shinano.jeireibridge.client.BridgeReiPlugin";

    public boolean enabled = true;
    /**
     * When true, REI's own plugin categories and displays are suppressed so REI shows only
     * the recipes bridged from JEI. When false, REI keeps its native plugins and the bridge
     * only adds categories that REI does not already provide.
     */
    public boolean bridgeOnly = true;

    private static volatile BridgeConfig INSTANCE = new BridgeConfig();

    public static BridgeConfig get() {
        return INSTANCE;
    }

    public static void load() {
        Path path = FMLPaths.CONFIGDIR.get().resolve("jei-rei-bridge.json");
        try {
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            if (Files.exists(path)) {
                try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                    BridgeConfig loaded = gson.fromJson(reader, BridgeConfig.class);
                    if (loaded != null) {
                        INSTANCE = loaded;
                    }
                }
            } else {
                if (path.getParent() != null) {
                    Files.createDirectories(path.getParent());
                }
                Files.writeString(path, gson.toJson(INSTANCE), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            LOGGER.warn("Failed to load config {}, using defaults", path, e);
        }
    }

    /**
     * Called from REI mixins before REI registers a plugin's categories/displays.
     */
    public static boolean shouldSuppressReiPlugin(String pluginClassName) {
        BridgeConfig config = INSTANCE;
        if (!config.enabled || !config.bridgeOnly) {
            return false;
        }
        if (BRIDGE_REI_PLUGIN_CLASS.equals(pluginClassName)) {
            return false;
        }
        if (!ModList.get().isLoaded("jei") || !ModList.get().isLoaded("roughlyenoughitems")) {
            return false;
        }
        return true;
    }
}
