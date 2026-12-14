package me.shinano.jeireibridge.client;

import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Client-only bootstrap: registers the tick hook that drives the bridge once JEI is ready.
 * Only loaded when the mod is running on the physical client.
 */
public final class ClientBootstrap {
    private ClientBootstrap() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> BridgeScheduler.tick());
    }
}
