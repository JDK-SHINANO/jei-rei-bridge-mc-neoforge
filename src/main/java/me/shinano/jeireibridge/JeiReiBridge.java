package me.shinano.jeireibridge;

import me.shinano.jeireibridge.client.ClientBootstrap;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(JeiReiBridge.MODID)
public final class JeiReiBridge {
    public static final String MODID = "jeireibridge";
    public static final Logger LOGGER = LogManager.getLogger("JEI-REI-Bridge");

    public JeiReiBridge() {
        BridgeConfig.load();
        LOGGER.info("JEI-REI Bridge initialized (dist={}, enabled={}, bridgeOnly={})",
                FMLEnvironment.dist, BridgeConfig.get().enabled, BridgeConfig.get().bridgeOnly);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientBootstrap.init();
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
