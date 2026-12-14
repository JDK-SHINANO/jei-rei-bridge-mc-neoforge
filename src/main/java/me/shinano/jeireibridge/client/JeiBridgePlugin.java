package me.shinano.jeireibridge.client;

import me.shinano.jeireibridge.BridgeConfig;
import me.shinano.jeireibridge.JeiReiBridge;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.runtime.IJeiFeatures;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * JEI plugin: disables JEI's own GUI (JEI keeps its recipe/ingredient/runtime APIs) and forwards
 * the JEI runtime to the bridge so it can be translated into REI displays.
 */
@JeiPlugin
public final class JeiBridgePlugin implements IModPlugin {
    private static final Logger LOGGER = LogManager.getLogger("JEI-REI-Bridge");
    private static final ResourceLocation UID = JeiReiBridge.id("bridge");

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void configureJei(IJeiFeatures jeiFeatures) {
        if (BridgeConfig.get().enabled) {
            jeiFeatures.disableJeiGui();
            LOGGER.info("JEI GUI disabled by JEI-REI Bridge");
        }
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        if (BridgeConfig.get().enabled) {
            BridgeScheduler.onJeiRuntimeAvailable(jeiRuntime);
        }
    }

    @Override
    public void onRuntimeUnavailable() {
        BridgeScheduler.onJeiRuntimeUnavailable();
    }
}
