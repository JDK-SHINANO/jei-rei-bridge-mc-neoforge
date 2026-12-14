package me.shinano.jeireibridge.client;

import com.mojang.datafixers.util.Either;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IJeiKeyMapping;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Minimal ITooltipBuilder implementation. JEI 19.43 does not expose a public tooltip-builder
 * factory on IGuiHelper (it was added later), so the bridge builds tooltips itself using the
 * same interface JEI uses internally.
 */
final class SimpleTooltipBuilder implements ITooltipBuilder {
    private final List<Either<FormattedText, TooltipComponent>> lines = new ArrayList<>();
    private ITypedIngredient<?> ingredient;

    @Override
    public void add(FormattedText component) {
        if (component != null) {
            lines.add(Either.left(component));
        }
    }

    @Override
    public void addAll(Collection<? extends FormattedText> components) {
        if (components != null) {
            for (FormattedText component : components) {
                add(component);
            }
        }
    }

    @Override
    public void add(TooltipComponent component) {
        if (component != null) {
            lines.add(Either.right(component));
        }
    }

    @Override
    public void addKeyUsageComponent(String translationKey, IJeiKeyMapping keyMapping) {
        // Key-usage tooltips are optional; skipping them avoids depending on newer key mapping APIs.
    }

    @Override
    public void setIngredient(ITypedIngredient<?> typedIngredient) {
        this.ingredient = typedIngredient;
    }

    @Override
    public void clear() {
        lines.clear();
        ingredient = null;
    }

    @Override
    public void clearIngredient() {
        ingredient = null;
    }

    @Override
    public List<Either<FormattedText, TooltipComponent>> getLines() {
        return lines;
    }

    @Override
    public List<Component> toLegacyToComponents() {
        List<Component> result = new ArrayList<>(lines.size());
        for (Either<FormattedText, TooltipComponent> line : lines) {
            line.ifLeft(text -> result.add(text instanceof Component c ? c : Component.literal(text.getString())));
        }
        return result;
    }

    @Override
    public void removeAll(List<Component> components) {
        if (components == null || components.isEmpty()) {
            return;
        }
        lines.removeIf(line -> line.left().map(text -> {
            Component component = text instanceof Component c ? c : Component.literal(text.getString());
            return components.contains(component);
        }).orElse(false));
    }
}
