package me.shinano.jeireibridge.client;

import me.shedaniel.rei.RoughlyEnoughItemsCoreClient;
import me.shedaniel.rei.api.common.plugins.PluginManager;
import me.shedaniel.rei.api.common.registry.ReloadStage;
import me.shedaniel.rei.impl.common.plugins.ReloadManagerImpl;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import org.apache.commons.lang3.mutable.MutableLong;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Holds the JEI runtime handed to us by JEI and decides when REI should re-read the bridged
 * categories/displays.
 *
 * <p>Timing: REI reloads its plugins on its own thread as soon as the client receives the recipe
 * packet, while JEI starts (and calls our {@code onRuntimeAvailable}) later in the same event
 * dispatch (JEI listens at LOWEST priority on {@code RecipesUpdatedEvent}). The first REI reload
 * therefore usually runs before JEI is ready. Once JEI is ready, the client tick handler drives a
 * small state machine: wait for REI's current reload to finish, then trigger one more REI END
 * reload (unless the automatic reload already registered the current epoch).</p>
 */
public final class BridgeScheduler {
    private static final Logger LOGGER = LogManager.getLogger("JEI-REI-Bridge");
    private static final Object LOCK = new Object();

    private static volatile IJeiRuntime runtime;
    private static final AtomicLong EPOCH = new AtomicLong();
    private static volatile BridgeSnapshot snapshot;
    private static volatile long registeredEpoch = -1L;
    private static volatile long triggeredEpoch = -1L;

    private static volatile boolean checkPending = false;
    private static int checkAttempt = 0;
    private static int checkDelayTicks = 0;

    private BridgeScheduler() {
    }

    public static IJeiRuntime getRuntime() {
        return runtime;
    }

    public static long getEpoch() {
        return EPOCH.get();
    }

    public static void onJeiRuntimeAvailable(IJeiRuntime jeiRuntime) {
        synchronized (LOCK) {
            runtime = jeiRuntime;
            long epoch = EPOCH.incrementAndGet();
            snapshot = null;
            registeredEpoch = -1L;
            triggeredEpoch = -1L;
            checkPending = true;
            checkAttempt = 0;
            checkDelayTicks = 1;
            LOGGER.info("JEI runtime available (epoch {}), waiting for REI reload window", epoch);
        }
    }

    public static void onJeiRuntimeUnavailable() {
        synchronized (LOCK) {
            runtime = null;
            EPOCH.incrementAndGet();
            snapshot = null;
            registeredEpoch = -1L;
            triggeredEpoch = -1L;
            checkPending = false;
            LOGGER.info("JEI runtime unavailable, bridge state cleared");
        }
    }

    /**
     * Called on the client main thread every tick (ClientTickEvent.Post).
     */
    public static void tick() {
        if (!checkPending) {
            return;
        }
        IJeiRuntime rt = runtime;
        long epoch = EPOCH.get();
        if (rt == null) {
            checkPending = false;
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return;
        }
        if (registeredEpoch == epoch) {
            checkPending = false;
            return;
        }
        if (checkDelayTicks > 0) {
            checkDelayTicks--;
            return;
        }
        if (PluginManager.areAnyReloading() || ReloadManagerImpl.countRunningReloadTasks() > 0) {
            checkAttempt++;
            if (checkAttempt > 600) {
                LOGGER.warn("REI is still reloading after {} ticks; stop waiting for bridge sync", checkAttempt);
                checkPending = false;
            }
            return;
        }
        checkPending = false;
        if (triggeredEpoch == epoch) {
            return;
        }
        triggeredEpoch = epoch;
        LOGGER.info("Triggering REI END-stage reload for JEI bridge (epoch {})", epoch);
        try {
            RoughlyEnoughItemsCoreClient.reloadPlugins(new MutableLong(-1L), ReloadStage.END);
        } catch (Throwable t) {
            LOGGER.error("Failed to trigger REI reload", t);
        }
    }

    public static BridgeSnapshot getOrBuildSnapshot() {
        synchronized (LOCK) {
            IJeiRuntime rt = runtime;
            if (rt == null) {
                return null;
            }
            long epoch = EPOCH.get();
            BridgeSnapshot current = snapshot;
            if (current != null && current.epoch == epoch && current.runtime == rt) {
                return current;
            }
            long start = System.currentTimeMillis();
            try {
                BridgeSnapshot built = BridgeSnapshot.build(rt, epoch);
                snapshot = built;
                LOGGER.info("Built JEI bridge snapshot in {} ms: {} categories, {} displays",
                        System.currentTimeMillis() - start, built.categories.size(), built.displayCount);
                return built;
            } catch (Throwable t) {
                LOGGER.error("Failed to build JEI bridge snapshot", t);
                return null;
            }
        }
    }

    public static void markRegistered(long epoch) {
        registeredEpoch = epoch;
    }
}
