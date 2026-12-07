package com.sbancuz.plannh.gui.common;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.GuiTextures;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.sbancuz.plannh.gui.GuiLayout;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;
import com.sbancuz.plannh.gui.tooltips.TooltipTheme;

/** Item choices edit the plan, never the source inventory or NEI's stacks. */
public final class ItemSelectionGrid extends SelectionGrid {

    public ItemSelectionGrid(final List<ItemStack> choices, final Consumer<ItemStack> select) {
        this(choices, COLUMNS, 6, ignored -> true, select);
    }

    public ItemSelectionGrid(final List<ItemStack> choices, final int maxColumns, final int maxRows,
        final Consumer<ItemStack> select) {
        this(choices, maxColumns, maxRows, ignored -> true, select);
    }

    public ItemSelectionGrid(final List<ItemStack> choices, final Predicate<ItemStack> accepts,
        final Consumer<ItemStack> select) {
        this(choices, COLUMNS, 6, accepts, select);
    }

    public ItemSelectionGrid(final List<ItemStack> choices, final Predicate<ItemStack> accepts,
        final BiConsumer<TooltipBuilder, ItemStack> contextTooltip, final Consumer<ItemStack> select) {
        this(choices, COLUMNS, 6, accepts, contextTooltip, select);
    }

    public ItemSelectionGrid(final List<ItemStack> choices, final int maxColumns, final int maxRows,
        final Predicate<ItemStack> accepts, final Consumer<ItemStack> select) {
        this(choices, maxColumns, maxRows, accepts, null, select);
    }

    /**
     * A grid of {@code choices}. A choice's tooltip has the item's rows, then the rows of {@code contextTooltip}, then
     * a row when {@code accepts} rejects the item. {@code select} gets a copy with a stack size of 1 on a left or right
     * click, and {@code null} on a middle click.
     */
    public ItemSelectionGrid(final List<ItemStack> choices, final int maxColumns, final int maxRows,
        final Predicate<ItemStack> accepts, @Nullable final BiConsumer<TooltipBuilder, ItemStack> contextTooltip,
        final Consumer<ItemStack> select) {
        name("item.selection.grid");
        final List<ButtonWidget<?>> buttons = new ArrayList<>();
        for (final ItemStack stack : choices) {
            if (stack == null || stack.getItem() == null) continue;
            final ItemStack choice = stack.copy();
            choice.stackSize = 1;
            buttons.add(
                new ItemWidget<>(choice).name("item.selection.item")
                    .size(GuiLayout.SLOT)
                    .padding(1)
                    .background(GuiTextures.SLOT_ITEM)
                    .tooltipBuilder(TooltipBuilder.build(out -> {
                        if (contextTooltip != null) contextTooltip.accept(out, choice);
                        if (!accepts.test(choice))
                            out.line(TooltipTheme.CAUTION, IKey.lang("plannh.settings.item_choice_invalid"));
                    }))
                    .tooltipAutoUpdate(true)
                    .onMousePressed(mouse -> {
                        if (mouse != 0 && mouse != 1 && mouse != 2) return false;
                        select.accept(mouse == 2 ? null : choice.copy());
                        return true;
                    }));
        }
        choices(buttons, maxColumns, maxRows);
    }
}
