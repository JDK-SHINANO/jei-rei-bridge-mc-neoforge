package me.shinano.jeireibridge.client;

import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.Renderer;
import me.shedaniel.rei.api.client.gui.widgets.Widget;
import me.shedaniel.rei.api.client.registry.display.DisplayCategory;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.entry.EntryStack;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * REI display category that mirrors one JEI recipe category. Rendering is delegated to the
 * original JEI category layout so that mod-specific backgrounds, widgets and slots stay intact.
 */
public final class BridgedCategory implements DisplayCategory<BridgedDisplay> {
    public final CategoryIdentifier<BridgedDisplay> id;
    public final IRecipeCategory<Object> jeiCategory;
    private final Component title;
    @Nullable
    private final IDrawable jeiIcon;
    @Nullable
    private final EntryStack<?> fallbackIcon;
    /** Width/height of the REI display, already including the JEI recipe border padding. */
    public final int width;
    public final int height;
    /** JEI recipe border padding on each side (4 if the category needs a recipe border, else 0). */
    public final int padding;

    @SuppressWarnings("unchecked")
    public BridgedCategory(CategoryIdentifier<BridgedDisplay> id,
                           IRecipeCategory<?> jeiCategory,
                           Component title,
                           @Nullable IDrawable jeiIcon,
                           @Nullable EntryStack<?> fallbackIcon,
                           int width,
                           int height,
                           int padding) {
        this.id = id;
        this.jeiCategory = (IRecipeCategory<Object>) (IRecipeCategory<?>) jeiCategory;
        this.title = title;
        this.jeiIcon = jeiIcon;
        this.fallbackIcon = fallbackIcon;
        this.width = width;
        this.height = height;
        this.padding = padding;
    }

    @Override
    public CategoryIdentifier<? extends BridgedDisplay> getCategoryIdentifier() {
        return id;
    }

    @Override
    public Component getTitle() {
        return title;
    }

    @Override
    public Renderer getIcon() {
        if (jeiIcon != null) {
            return new JeiIconRenderer(jeiIcon);
        }
        if (fallbackIcon != null) {
            return fallbackIcon;
        }
        return EntryStack.empty();
    }

    @Override
    public int getDisplayHeight() {
        return height;
    }

    @Override
    public int getDisplayWidth(BridgedDisplay display) {
        return width;
    }

    @Override
    public List<Widget> setupDisplay(BridgedDisplay display, Rectangle bounds) {
        return Collections.singletonList(new JeiLayoutWidget(display, bounds));
    }

    private static final class JeiIconRenderer implements Renderer {
        private final IDrawable icon;

        private JeiIconRenderer(IDrawable icon) {
            this.icon = icon;
        }

        @Override
        public void render(GuiGraphics graphics, Rectangle bounds, int mouseX, int mouseY, float delta) {
            graphics.pose().pushPose();
            try {
                icon.draw(graphics, bounds.x, bounds.y);
            } catch (Throwable ignored) {
                // A broken category icon should never crash REI.
            } finally {
                graphics.pose().popPose();
            }
        }
    }
}
