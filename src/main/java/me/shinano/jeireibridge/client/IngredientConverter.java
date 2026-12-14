package me.shinano.jeireibridge.client;

import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.util.EntryStacks;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.neoforge.NeoForgeTypes;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Converts JEI ingredients into REI entry stacks. Items and fluids are supported; other
 * ingredient types are rendered by JEI's layout but cannot be indexed by REI.
 */
public final class IngredientConverter {
    private IngredientConverter() {
    }

    @Nullable
    public static EntryStack<?> toEntryStack(@Nullable ITypedIngredient<?> typedIngredient) {
        if (typedIngredient == null) {
            return null;
        }
        IIngredientType<?> type = typedIngredient.getType();
        if (type == VanillaTypes.ITEM_STACK) {
            Object value = typedIngredient.getIngredient();
            if (value instanceof ItemStack stack && !stack.isEmpty()) {
                return EntryStacks.of(stack.copy());
            }
            return null;
        }
        if (type == NeoForgeTypes.FLUID_STACK) {
            Object value = typedIngredient.getIngredient();
            if (value instanceof net.neoforged.neoforge.fluids.FluidStack fluidStack && !fluidStack.isEmpty()) {
                dev.architectury.fluid.FluidStack reiFluid = dev.architectury.fluid.FluidStack.create(
                        fluidStack.getFluid(), fluidStack.getAmount());
                return EntryStacks.of(reiFluid);
            }
            return null;
        }
        return null;
    }

    public static String typeName(@Nullable ITypedIngredient<?> typedIngredient) {
        if (typedIngredient == null) {
            return "null";
        }
        try {
            return typedIngredient.getType().getIngredientClass().getName();
        } catch (Throwable t) {
            return typedIngredient.getType().toString();
        }
    }
}
