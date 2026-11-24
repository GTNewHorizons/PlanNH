package com.sbancuz.plannh.gui.setting;

import java.util.List;
import java.util.OptionalInt;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.item.ItemStack;

import org.jetbrains.annotations.Nullable;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.GuiTextures;
import com.cleanroommc.modularui.integration.recipeviewer.RecipeViewerGhostIngredientSlot;
import com.cleanroommc.modularui.integration.recipeviewer.RecipeViewerIngredientProvider;
import com.sbancuz.plannh.data.MachineConfig;
import com.sbancuz.plannh.data.RecipeContext;
import com.sbancuz.plannh.data.setting.ChoiceSettingDef;
import com.sbancuz.plannh.gui.FlowchartScreen;
import com.sbancuz.plannh.gui.GuiLayout;
import com.sbancuz.plannh.gui.common.ItemSelectionGrid;
import com.sbancuz.plannh.gui.common.ItemWidget;
import com.sbancuz.plannh.gui.common.MiddleClickReset;
import com.sbancuz.plannh.gui.common.ScrollPreview;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;
import com.sbancuz.plannh.gui.tooltips.TooltipTheme;

/** Client-only item selection: NEI drops edit the plan, never an inventory or server-side slot. */
public final class ItemChoiceWidget extends ItemWidget<ItemChoiceWidget>
    implements RecipeViewerGhostIngredientSlot<ItemStack>, RecipeViewerIngredientProvider, MiddleClickReset {

    private final ChoiceSettingDef<?> anchor;
    private final Predicate<ItemStack> accepts;
    private final Consumer<ItemStack> select;
    private final Consumer<Runnable> edit;
    private Supplier<List<ItemStack>> choices;
    private BooleanSupplier explicit;
    private Runnable resetAction;
    private String hint = "plannh.settings.item_choice_hint";
    private BiConsumer<TooltipBuilder, ItemStack> pickerTooltip;
    private final IntUnaryOperator selectionCount;
    private @Nullable ScrollPreview countPreview;

    /**
     * A slot with the item of {@code selection}. A selected item gets a count in the range of {@code anchor}, or 1 when
     * {@code anchor} doesn't have a count. Each change of the selection runs inside {@code edit}.
     */
    public ItemChoiceWidget(final ChoiceSettingDef<?> anchor, final Supplier<ItemStack> selection,
        final Predicate<ItemStack> accepts, final Consumer<ItemStack> select, final Consumer<Runnable> edit) {
        super(selection);
        this.anchor = anchor;
        this.accepts = accepts;
        this.select = select;
        this.edit = edit;
        final int minCount = Math.max(1, anchor.getMinCount());
        final int maxCount = Math.max(minCount, anchor.getMaxCount());
        selectionCount = count -> anchor.isCounted() ? Math.clamp(count, minCount, maxCount) : 1;
        name("settings.itemChoice");
        size(GuiLayout.SLOT).padding(1)
            .background(GuiTextures.SLOT_ITEM)
            .tooltipBuilder(TooltipBuilder.build(out -> out.line(TooltipTheme.HINT, IKey.lang(hint))))
            .tooltipAutoUpdate(true);
    }

    public ItemChoiceWidget hint(final String hint) {
        this.hint = hint;
        markTooltipDirty();
        return this;
    }

    public ItemChoiceWidget picker(final Supplier<List<ItemStack>> choices, final BooleanSupplier explicit,
        final Runnable resetAction) {
        this.choices = choices;
        this.explicit = explicit;
        this.resetAction = resetAction;
        return this;
    }

    /**
     * Step the count of the selected item with the mouse wheel. Until the player stops scrolling, {@link #readItem}
     * returns the item with the count of the last step. Then {@link ScrollPreview} passes the count to one plan edit.
     */
    public ItemChoiceWidget countScroll(final MachineConfig cfg, final RecipeContext ctx) {
        final ScrollPreview preview = new ScrollPreview(count -> edit.accept(() -> anchor.setCount(cfg, ctx, count)));
        countPreview = preview;
        return onMouseScrolled((direction, _) -> {
            if (getShownItem() == null) return false;
            final int current = preview.getValue()
                .orElse(anchor.count(cfg, ctx));
            final int min = anchor.minimumCount(cfg, ctx);
            final int max = Math.max(min, anchor.maximumCount(cfg, ctx));
            final int next = Math.clamp(current + direction.modifier, min, max);
            if (next != current) preview.preview(next);
            return true;
        });
    }

    @Override
    public @Nullable ItemStack readItem() {
        final ItemStack item = super.readItem();
        if (countPreview == null || item == null) return item;
        final OptionalInt preview = countPreview.getValue();
        if (preview.isEmpty()) return item;

        final ItemStack previewed = item.copy();
        previewed.stackSize = preview.getAsInt();
        return previewed;
    }

    @Override
    public void onUpdate() {
        if (countPreview != null) countPreview.commitIfDue();
        super.onUpdate();
    }

    @Override
    public void dispose() {
        if (countPreview != null) countPreview.commitNow();
        super.dispose();
    }

    public ItemChoiceWidget pickerTooltip(final BiConsumer<TooltipBuilder, ItemStack> tooltip) {
        this.pickerTooltip = tooltip;
        return this;
    }

    public ItemSelectionGrid createPicker() {
        final List<ItemStack> offered = choices.get()
            .stream()
            .filter(stack -> stack != null && stack.getItem() != null)
            .toList();
        return new ItemSelectionGrid(offered, accepts, pickerTooltip, stack -> {
            if (stack == null) {
                reset();
            } else if (accepts.test(stack)) {
                closePicker();
                edit.accept(() -> select.accept(selectedStack(stack)));
            }
        });
    }

    @Override
    public Result onMousePressed(final int mouseButton) {
        if (choices == null) return super.onMousePressed(mouseButton);
        if (mouseButton == 2) return MiddleClickReset.super.onMousePressed(mouseButton);
        if (mouseButton != 0 && mouseButton != 1) return Result.IGNORE;
        if (!isValid()) return Result.IGNORE;
        final FlowchartScreen screen = (FlowchartScreen) getScreen();
        screen.togglePicker(this, this::createPicker);
        return Result.SUCCESS;
    }

    @Override
    public boolean isExplicit() {
        return explicit.getAsBoolean();
    }

    @Override
    public void reset() {
        closePicker();
        edit.accept(resetAction);
    }

    private void closePicker() {
        final FlowchartScreen screen = (FlowchartScreen) getScreen();
        screen.getPicker()
            .closePanel();
    }

    @Override
    public boolean handleDragAndDrop(final ItemStack draggedStack, final int button) {
        // ModularUI routes every mouse button here while an NEI ghost drag is active.
        if (button == 2) {
            final boolean reset = onMousePressed(button) == Result.SUCCESS;
            if (reset && draggedStack != null) draggedStack.stackSize = 0;
            return reset;
        }
        if (draggedStack == null || draggedStack.getItem() == null
            || draggedStack.stackSize <= 0
            || button != 0 && button != 1
            || !accepts.test(draggedStack)) return false;
        final ItemStack selected = selectedStack(draggedStack);
        closePicker();
        edit.accept(() -> select.accept(selected));
        // This is NEI's disposable ghost stack, not the source inventory/recipe stack.
        draggedStack.stackSize = 0;
        return true;
    }

    private ItemStack selectedStack(final ItemStack source) {
        final ItemStack selected = source.copy();
        selected.stackSize = selectionCount.applyAsInt(source.stackSize);
        return selected;
    }

    @Override
    public ItemStack getStackForRecipeViewer() {
        return getShownItem();
    }
}
