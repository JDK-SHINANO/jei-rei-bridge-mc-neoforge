package me.shinano.jeireibridge.client;

import me.shedaniel.math.Point;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.config.ConfigObject;
import me.shedaniel.rei.api.client.gui.widgets.Tooltip;
import me.shedaniel.rei.api.client.gui.widgets.WidgetWithBounds;
import me.shedaniel.rei.api.client.view.ViewSearchBuilder;
import me.shedaniel.rei.api.common.entry.EntryStack;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.inputs.RecipeSlotUnderMouse;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

import com.mojang.datafixers.util.Either;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Draws the original JEI recipe layout inside a REI display and forwards tooltips, clicks and
 * key bindings to REI.
 */
public final class JeiLayoutWidget extends WidgetWithBounds {
    private static final Logger LOGGER = LogManager.getLogger("JEI-REI-Bridge");

    private final BridgedDisplay display;
    private final Rectangle bounds;
    private long lastTickMs;
    private boolean renderErrorLogged;
    private boolean tooltipErrorLogged;

    public JeiLayoutWidget(BridgedDisplay display, Rectangle bounds) {
        this.display = display;
        this.bounds = new Rectangle(bounds);
    }

    @Override
    public Rectangle getBounds() {
        return bounds;
    }

    @Override
    public List<? extends GuiEventListener> children() {
        return List.of();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        IRecipeLayoutDrawable<Object> layout = display.getOrCreateLayout();
        if (layout == null) {
            return;
        }
        try {
            layout.setPosition(bounds.x + display.category.padding, bounds.y + display.category.padding);
            long now = System.currentTimeMillis();
            if (now - lastTickMs >= 50L) {
                lastTickMs = now;
                layout.tick();
            }
            graphics.pose().pushPose();
            try {
                layout.drawRecipe(graphics, mouseX, mouseY);
            } finally {
                graphics.pose().popPose();
            }
        } catch (Throwable t) {
            if (!renderErrorLogged) {
                renderErrorLogged = true;
                LOGGER.error("Failed to render JEI layout for recipe in category {}",
                        display.getCategoryIdentifier(), t);
            }
            return;
        }
        queueTooltip(layout, mouseX, mouseY);
    }

    private void queueTooltip(IRecipeLayoutDrawable<Object> layout, int mouseX, int mouseY) {
        if (!bounds.contains(mouseX, mouseY)) {
            return;
        }
        IJeiRuntime runtime = BridgeScheduler.getRuntime();
        if (runtime == null) {
            return;
        }
        try {
            ITooltipBuilder builder = new SimpleTooltipBuilder();
            Optional<RecipeSlotUnderMouse> slotUnderMouse = layout.getSlotUnderMouse(mouseX, mouseY);
            if (slotUnderMouse.isPresent()) {
                IRecipeSlotDrawable slot = slotUnderMouse.get().slot();
                slot.getTooltip(builder);
            } else if (layout.isMouseOver(mouseX, mouseY)) {
                Rect2i area = layout.getRect();
                double relativeX = mouseX - area.getX();
                double relativeY = mouseY - area.getY();
                IRecipeSlotsView slotsView = layout.getRecipeSlotsView();
                try {
                    display.category.jeiCategory.getTooltip(builder, display.recipe, slotsView, relativeX, relativeY);
                } catch (Throwable ignored) {
                }
            }
            List<Either<FormattedText, TooltipComponent>> lines = builder.getLines();
            if (lines == null || lines.isEmpty()) {
                return;
            }
            List<Tooltip.Entry> entries = new ArrayList<>(lines.size());
            for (Either<FormattedText, TooltipComponent> line : lines) {
                if (line == null) {
                    continue;
                }
                line.ifLeft(text -> {
                    Component component = text instanceof Component c ? c : Component.literal(text.getString());
                    entries.add(Tooltip.entry(component));
                });
                line.ifRight(tooltipComponent -> entries.add(Tooltip.entry(tooltipComponent)));
            }
            if (!entries.isEmpty()) {
                Tooltip.from(new Point(mouseX, mouseY), entries).queue();
            }
        } catch (Throwable t) {
            if (!tooltipErrorLogged) {
                tooltipErrorLogged = true;
                LOGGER.error("Failed to build tooltip for bridged recipe in category {}",
                        display.getCategoryIdentifier(), t);
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!bounds.contains(mouseX, mouseY)) {
            return false;
        }
        if (button != 0 && button != 1) {
            return false;
        }
        IRecipeLayoutDrawable<Object> layout = display.getOrCreateLayout();
        if (layout == null) {
            return false;
        }
        try {
            Optional<RecipeSlotUnderMouse> slotUnderMouse = layout.getSlotUnderMouse(mouseX, mouseY);
            if (slotUnderMouse.isEmpty()) {
                return false;
            }
            IRecipeSlotDrawable slot = slotUnderMouse.get().slot();
            EntryStack<?> stack = IngredientConverter.toEntryStack(slot.getDisplayedIngredient().orElse(null));
            if (stack == null || stack.isEmpty()) {
                return false;
            }
            boolean isOutput = slot.getRole() == RecipeIngredientRole.OUTPUT;
            boolean showRecipes = (button == 0) == isOutput;
            ViewSearchBuilder builder = ViewSearchBuilder.builder();
            if (showRecipes) {
                builder.addRecipesFor(stack);
            } else {
                builder.addUsagesFor(stack);
            }
            return builder.open();
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!bounds.contains(mouse())) {
            return false;
        }
        IRecipeLayoutDrawable<Object> layout = display.getOrCreateLayout();
        if (layout == null) {
            return false;
        }
        boolean recipeKey = ConfigObject.getInstance().getRecipeKeybind().matchesKey(keyCode, scanCode);
        boolean usageKey = ConfigObject.getInstance().getUsageKeybind().matchesKey(keyCode, scanCode);
        if (!recipeKey && !usageKey) {
            return false;
        }
        try {
            Optional<RecipeSlotUnderMouse> slotUnderMouse = layout.getSlotUnderMouse(mouse().x, mouse().y);
            if (slotUnderMouse.isEmpty()) {
                return false;
            }
            IRecipeSlotDrawable slot = slotUnderMouse.get().slot();
            EntryStack<?> stack = IngredientConverter.toEntryStack(slot.getDisplayedIngredient().orElse(null));
            if (stack == null || stack.isEmpty()) {
                return false;
            }
            ViewSearchBuilder builder = ViewSearchBuilder.builder();
            if (recipeKey) {
                builder.addRecipesFor(stack);
            } else {
                builder.addUsagesFor(stack);
            }
            return builder.open();
        } catch (Throwable t) {
            return false;
        }
    }
}
