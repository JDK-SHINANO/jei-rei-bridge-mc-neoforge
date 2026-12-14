package me.shinano.jeireibridge.client;

import me.shinano.jeireibridge.BridgeConfig;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.registry.Reloadable;
import me.shedaniel.rei.forge.REIPluginClient;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * REI plugin exposing the JEI bridge. Registered via REI's {@code @REIPluginClient} annotation
 * scan. When bridgeOnly is enabled in the config, REI mixins suppress all other plugins'
 * category/display registration so this plugin is the only source of categories and displays.
 */
@REIPluginClient
public final class BridgeReiPlugin implements REIClientPlugin {
    private static final Logger LOGGER = LogManager.getLogger("JEI-REI-Bridge");

    @Override
    public double getPriority() {
        return -200.0;
    }

    @Override
    public boolean shouldBeForcefullyDoneOnMainThread(Reloadable<?> reloadable) {
        // Snapshot building and JEI layout creation touch client state and must run on the
        // render/main thread. Only the category/display registries are touched by this plugin;
        // other reloadables are no-ops and should not be forced onto the main thread.
        return reloadable instanceof CategoryRegistry || reloadable instanceof DisplayRegistry;
    }

    @Override
    public void registerCategories(CategoryRegistry registry) {
        if (!BridgeConfig.get().enabled) {
            return;
        }
        BridgeSnapshot snapshot = BridgeScheduler.getOrBuildSnapshot();
        if (snapshot == null) {
            LOGGER.debug("No JEI snapshot available while registering REI categories");
            return;
        }
        int added = 0;
        for (BridgeSnapshot.CategoryEntry entry : snapshot.categories) {
            me.shedaniel.rei.api.common.category.CategoryIdentifier<BridgedDisplay> id = entry.category.id;
            if (registry.tryGet(id).isPresent()) {
                // Only possible in merge mode: REI's own plugin already registered this category.
                LOGGER.debug("Skipping bridged category {}: already provided by REI", id);
                continue;
            }
            registry.add(entry.category, config -> {
                if (!entry.workstations.isEmpty()) {
                    config.addWorkstations(entry.workstations.toArray(new EntryIngredient[0]));
                }
            });
            added++;
        }
        LOGGER.info("Registered {} bridged REI categories", added);
    }

    @Override
    public void registerDisplays(DisplayRegistry registry) {
        if (!BridgeConfig.get().enabled) {
            return;
        }
        BridgeSnapshot snapshot = BridgeScheduler.getOrBuildSnapshot();
        if (snapshot == null) {
            LOGGER.debug("No JEI snapshot available while registering REI displays");
            return;
        }
        int added = 0;
        for (BridgeSnapshot.CategoryEntry entry : snapshot.categories) {
            // In merge mode a category may have been skipped above; only register displays
            // for categories that exist in REI.
            if (CategoryRegistry.getInstance().tryGet(entry.category.id).isEmpty()) {
                continue;
            }
            for (BridgedDisplay display : entry.displays) {
                registry.add(display);
                added++;
            }
        }
        BridgeScheduler.markRegistered(snapshot.epoch);
        LOGGER.info("Registered {} bridged REI displays (epoch {})", added, snapshot.epoch);
    }
}
