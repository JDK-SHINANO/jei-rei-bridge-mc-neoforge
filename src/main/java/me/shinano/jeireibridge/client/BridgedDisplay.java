package me.shinano.jeireibridge.client;

import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.display.Display;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * One bridged recipe. Ingredient lists are cached for REI's search/indexing; the JEI layout is
 * created lazily the first time the display is rendered.
 */
public final class BridgedDisplay implements Display {
    private static final Logger LOGGER = LogManager.getLogger("JEI-REI-Bridge");

    public final BridgedCategory category;
    public final Object recipe;
    private final List<EntryIngredient> inputs;
    private final List<EntryIngredient> outputs;
    private final List<EntryIngredient> requiredInputs;
    @Nullable
    private final ResourceLocation location;

    private volatile IRecipeLayoutDrawable<Object> layout;
    private volatile boolean layoutFailed;

    public BridgedDisplay(BridgedCategory category,
                          Object recipe,
                          List<EntryIngredient> inputs,
                          List<EntryIngredient> outputs,
                          List<EntryIngredient> requiredInputs,
                          @Nullable ResourceLocation location) {
        this.category = category;
        this.recipe = recipe;
        this.inputs = inputs;
        this.outputs = outputs;
        this.requiredInputs = requiredInputs;
        this.location = location;
    }

    @Override
    public List<EntryIngredient> getInputEntries() {
        return inputs;
    }

    @Override
    public List<EntryIngredient> getOutputEntries() {
        return outputs;
    }

    @Override
    public List<EntryIngredient> getRequiredEntries() {
        return requiredInputs;
    }

    @Override
    public CategoryIdentifier<?> getCategoryIdentifier() {
        return category.getCategoryIdentifier();
    }

    @Override
    public Optional<ResourceLocation> getDisplayLocation() {
        return Optional.ofNullable(location);
    }

    @Nullable
    public IRecipeLayoutDrawable<Object> getOrCreateLayout() {
        IRecipeLayoutDrawable<Object> current = layout;
        if (current != null) {
            return current;
        }
        if (layoutFailed) {
            return null;
        }
        IJeiRuntime runtime = BridgeScheduler.getRuntime();
        if (runtime == null) {
            return null;
        }
        synchronized (this) {
            current = layout;
            if (current != null) {
                return current;
            }
            if (layoutFailed) {
                return null;
            }
            try {
                IRecipeManager recipeManager = runtime.getRecipeManager();
                IFocusGroup focuses = runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
                IRecipeLayoutDrawable<Object> created = recipeManager.createRecipeLayoutDrawableOrShowError(
                        category.jeiCategory, recipe, focuses);
                if (created == null) {
                    layoutFailed = true;
                    return null;
                }
                layout = created;
                return created;
            } catch (Throwable t) {
                layoutFailed = true;
                LOGGER.error("Failed to create JEI layout for bridged recipe in category {}",
                        category.getCategoryIdentifier(), t);
                return null;
            }
        }
    }
}
