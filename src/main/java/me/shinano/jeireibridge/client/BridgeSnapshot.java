package me.shinano.jeireibridge.client;

import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.entry.EntryStack;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.ingredients.IIngredientSupplier;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Immutable snapshot of JEI's visible categories, catalysts and recipes, converted to REI
 * categories and displays. Built lazily on the main thread when REI reloads its plugins.
 */
public final class BridgeSnapshot {
    private static final Logger LOGGER = LogManager.getLogger("JEI-REI-Bridge");

    public final long epoch;
    public final IJeiRuntime runtime;
    public final List<CategoryEntry> categories;
    public final int displayCount;

    private BridgeSnapshot(long epoch, IJeiRuntime runtime, List<CategoryEntry> categories) {
        this.epoch = epoch;
        this.runtime = runtime;
        this.categories = categories;
        int count = 0;
        for (CategoryEntry entry : categories) {
            count += entry.displays.size();
        }
        this.displayCount = count;
    }

    public static final class CategoryEntry {
        public final BridgedCategory category;
        public final List<BridgedDisplay> displays;
        public final List<EntryIngredient> workstations;

        CategoryEntry(BridgedCategory category, List<BridgedDisplay> displays, List<EntryIngredient> workstations) {
            this.category = category;
            this.displays = displays;
            this.workstations = workstations;
        }
    }

    private static final class Stats {
        int failedCategories;
        int lookupErrors;
        int catalystErrors;
        int layoutErrors;
        int slotErrors;
        int fallbackErrors;
        int badRecipes;
        int notHandled;
        int skippedRecipes;
        final Map<String, Integer> unconvertedTypes = new HashMap<>();

        void noteUnconverted(ITypedIngredient<?> ingredient) {
            String name = IngredientConverter.typeName(ingredient);
            unconvertedTypes.merge(name, 1, Integer::sum);
        }
    }

    public static BridgeSnapshot build(IJeiRuntime runtime, long epoch) {
        IRecipeManager recipeManager = runtime.getRecipeManager();
        IFocusGroup emptyFocus = runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
        List<IRecipeCategory<?>> jeiCategories = recipeManager.createRecipeCategoryLookup().get().toList();
        Stats stats = new Stats();
        List<CategoryEntry> entries = new ArrayList<>();

        for (IRecipeCategory<?> rawCategory : jeiCategories) {
            try {
                CategoryEntry entry = buildCategory(rawCategory, recipeManager, emptyFocus, stats);
                if (entry != null) {
                    entries.add(entry);
                }
            } catch (Throwable t) {
                stats.failedCategories++;
                if (stats.failedCategories <= 20) {
                    LOGGER.warn("Failed to bridge JEI category {}", rawCategory, t);
                }
            }
        }

        LOGGER.info("JEI bridge snapshot stats: categories={}, displays={}, failedCategories={}, lookupErrors={}, "
                        + "catalystErrors={}, layoutErrors={}, slotErrors={}, fallbackErrors={}, badRecipes={}, "
                        + "notHandled={}, skippedRecipes={}, unconvertedTypes={}",
                entries.size(), entries.stream().mapToInt(e -> e.displays.size()).sum(), stats.failedCategories,
                stats.lookupErrors, stats.catalystErrors, stats.layoutErrors, stats.slotErrors,
                stats.fallbackErrors, stats.badRecipes, stats.notHandled, stats.skippedRecipes,
                stats.unconvertedTypes);
        return new BridgeSnapshot(epoch, runtime, entries);
    }

    @SuppressWarnings("unchecked")
    private static @Nullable CategoryEntry buildCategory(IRecipeCategory<?> rawCategory,
                                                         IRecipeManager recipeManager,
                                                         IFocusGroup emptyFocus,
                                                         Stats stats) {
        IRecipeCategory<Object> category = (IRecipeCategory<Object>) (IRecipeCategory<?>) rawCategory;
        RecipeType<Object> recipeType = category.getRecipeType();
        ResourceLocation uid = recipeType.getUid();
        CategoryIdentifier<BridgedDisplay> categoryId = CategoryIdentifier.of(uid);

        int width = 150;
        int height = 66;
        boolean needsBorder = true;
        try {
            width = category.getWidth();
            height = category.getHeight();
            needsBorder = category.needsRecipeBorder();
        } catch (Throwable ignored) {
            // fall back to defaults
        }
        if (width <= 0 || width > 1024) {
            width = 150;
        }
        if (height <= 0 || height > 1024) {
            height = 66;
        }
        int padding = needsBorder ? 4 : 0;

        Component title;
        try {
            title = category.getTitle();
        } catch (Throwable t) {
            title = null;
        }
        if (title == null) {
            title = Component.literal(uid.toString());
        }

        IDrawable icon = null;
        try {
            icon = category.getIcon();
        } catch (Throwable ignored) {
        }

        List<EntryIngredient> workstations = new ArrayList<>();
        try {
            recipeManager.createRecipeCatalystLookup(recipeType).get().forEach(typed -> {
                EntryStack<?> stack = IngredientConverter.toEntryStack(typed);
                if (stack != null && !stack.isEmpty()) {
                    workstations.add(entryIngredientOf(List.of(stack)));
                } else if (typed != null) {
                    stats.noteUnconverted(typed);
                }
            });
        } catch (Throwable t) {
            stats.catalystErrors++;
        }

        EntryStack<?> fallbackIcon = null;
        if (!workstations.isEmpty() && !workstations.get(0).isEmpty()) {
            fallbackIcon = workstations.get(0).get(0);
        }

        BridgedCategory bridgedCategory = new BridgedCategory(categoryId, category, title, icon, fallbackIcon,
                width + padding * 2, height + padding * 2, padding);

        List<Object> recipes;
        try {
            recipes = recipeManager.createRecipeLookup(recipeType).get().toList();
        } catch (Throwable t) {
            stats.lookupErrors++;
            LOGGER.warn("Failed to look up JEI recipes for category {}", uid, t);
            return null;
        }

        List<BridgedDisplay> displays = new ArrayList<>(recipes.size());
        for (Object recipe : recipes) {
            if (recipe == null) {
                continue;
            }
            try {
                if (!category.isHandled(recipe)) {
                    stats.notHandled++;
                    continue;
                }
            } catch (Throwable t) {
                stats.notHandled++;
                continue;
            }
            try {
                BridgedDisplay display = buildDisplay(bridgedCategory, category, recipe, recipeManager, emptyFocus,
                        stats);
                if (display != null) {
                    displays.add(display);
                } else {
                    stats.skippedRecipes++;
                }
            } catch (Throwable t) {
                stats.badRecipes++;
                if (stats.badRecipes <= 20) {
                    LOGGER.warn("Failed to bridge JEI recipe in category {}", uid, t);
                }
            }
        }

        if (displays.isEmpty()) {
            return null;
        }
        return new CategoryEntry(bridgedCategory, displays, workstations);
    }

    private static @Nullable BridgedDisplay buildDisplay(BridgedCategory bridgedCategory,
                                                         IRecipeCategory<Object> category,
                                                         Object recipe,
                                                         IRecipeManager recipeManager,
                                                         IFocusGroup emptyFocus,
                                                         Stats stats) {
        List<EntryIngredient> inputs = new ArrayList<>();
        List<EntryIngredient> outputs = new ArrayList<>();
        List<EntryIngredient> required = new ArrayList<>();

        Optional<IRecipeLayoutDrawable<Object>> layoutOptional = Optional.empty();
        try {
            layoutOptional = recipeManager.createRecipeLayoutDrawable(category, recipe, emptyFocus);
        } catch (Throwable t) {
            stats.layoutErrors++;
        }

        if (layoutOptional.isPresent()) {
            List<IRecipeSlotView> slotViews;
            try {
                slotViews = layoutOptional.get().getRecipeSlotsView().getSlotViews();
            } catch (Throwable t) {
                stats.layoutErrors++;
                slotViews = List.of();
            }
            for (IRecipeSlotView slotView : slotViews) {
                List<EntryStack<?>> stacks = new ArrayList<>();
                try {
                    List<ITypedIngredient<?>> ingredients = slotView.getAllIngredientsList();
                    if (ingredients != null) {
                        for (ITypedIngredient<?> typed : ingredients) {
                            if (typed == null) {
                                continue;
                            }
                            EntryStack<?> stack = IngredientConverter.toEntryStack(typed);
                            if (stack != null && !stack.isEmpty()) {
                                stacks.add(stack);
                            } else {
                                stats.noteUnconverted(typed);
                            }
                        }
                    }
                } catch (Throwable t) {
                    stats.slotErrors++;
                }
                if (stacks.isEmpty()) {
                    continue;
                }
                EntryIngredient ingredient = entryIngredientOf(stacks);
                RecipeIngredientRole role = slotView.getRole();
                if (role == RecipeIngredientRole.OUTPUT) {
                    outputs.add(ingredient);
                } else if (role == RecipeIngredientRole.INPUT) {
                    inputs.add(ingredient);
                    required.add(ingredient);
                } else {
                    // CATALYST role slots are rendered by JEI; keep them searchable as inputs
                    // but do not require them for REI's craftable filter.
                    inputs.add(ingredient);
                }
            }
        } else {
            try {
                IIngredientSupplier supplier = recipeManager.getRecipeIngredients(category, recipe);
                appendFallbackIngredients(supplier.getIngredients(RecipeIngredientRole.INPUT), inputs, required, stats);
                appendFallbackIngredients(supplier.getIngredients(RecipeIngredientRole.OUTPUT), outputs, null, stats);
            } catch (Throwable t) {
                stats.fallbackErrors++;
            }
        }

        ResourceLocation location = null;
        try {
            location = category.getRegistryName(recipe);
        } catch (Throwable ignored) {
        }

        return new BridgedDisplay(bridgedCategory, recipe, inputs, outputs, required, location);
    }

    private static void appendFallbackIngredients(List<ITypedIngredient<?>> source,
                                                  List<EntryIngredient> target,
                                                  @Nullable List<EntryIngredient> required,
                                                  Stats stats) {
        if (source == null) {
            return;
        }
        for (ITypedIngredient<?> typed : source) {
            if (typed == null) {
                continue;
            }
            EntryStack<?> stack = IngredientConverter.toEntryStack(typed);
            if (stack == null || stack.isEmpty()) {
                stats.noteUnconverted(typed);
                continue;
            }
            EntryIngredient ingredient = entryIngredientOf(List.of(stack));
            target.add(ingredient);
            if (required != null) {
                required.add(ingredient);
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static EntryIngredient entryIngredientOf(List<EntryStack<?>> stacks) {
        return EntryIngredient.of((Iterable) stacks);
    }
}
