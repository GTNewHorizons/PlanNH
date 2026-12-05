package com.sbancuz.plannh.gui.node;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.GuiTextures;
import com.cleanroommc.modularui.drawable.ItemDrawable;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.sbancuz.plannh.api.PlanAPI;
import com.sbancuz.plannh.data.MachineProfile;
import com.sbancuz.plannh.data.flowchart.Graph;
import com.sbancuz.plannh.data.flowchart.Node;
import com.sbancuz.plannh.data.flowchart.balancer.Balancer;
import com.sbancuz.plannh.data.setting.CopyCountTarget;
import com.sbancuz.plannh.gui.FlowchartScreen;
import com.sbancuz.plannh.gui.GuiHelper;
import com.sbancuz.plannh.gui.GuiIcon;
import com.sbancuz.plannh.gui.GuiLayout;
import com.sbancuz.plannh.gui.PlannhColors;
import com.sbancuz.plannh.gui.common.ItemWidget;
import com.sbancuz.plannh.gui.common.ScrollPreview;
import com.sbancuz.plannh.gui.common.SelectionGrid;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;
import com.sbancuz.plannh.gui.tooltips.TooltipTheme;

/** The selected extractor is an icon; its alternatives share the item picker's panel and layout. */
public final class ExtractorWidget extends ItemWidget<ExtractorWidget> {

    private final NodeWidget node;
    private final Node data;
    private final ScrollPreview copiesPreview;
    private IDrawable count = IDrawable.EMPTY;
    private double shownCount = Double.NaN;
    private @Nullable TargetMark shownMark;

    /**
     * A left or right click on the icon of the selected profile opens a {@link CopiesPanel} with the node's profiles.
     * In the panel, a click on another profile changes the node's profile in one plan edit.
     */
    public ExtractorWidget(final NodeWidget node) {
        super(
            readItem(
                readIcon(
                    node.getData(),
                    node.getData()
                        .getSelectedProfile())));
        this.node = node;
        data = node.getData();
        copiesPreview = new ScrollPreview(node::editCopies);
        final Supplier<SelectionGrid> choices = () -> {
            final List<ButtonWidget<?>> buttons = new ArrayList<>();
            for (final MachineProfile profile : data.getAvailableProfiles()) {
                final IDrawable icon = readIcon(data, profile);
                buttons.add(
                    iconSlot(new ItemWidget<>(readItem(icon)), icon, profile).name("node.extractor.choice")
                        .onMousePressed(mouse -> {
                            if (mouse != 0 && mouse != 1) return false;
                            if (profile.equals(data.getSelectedProfile())) return true;
                            node.commitEdit(() -> {
                                // TODO
                                if (data.selectProfile(
                                    data.getAvailableProfiles()
                                        .indexOf(profile)))
                                    node.getCanvas()
                                        .setGraph(
                                            node.getCanvas()
                                                .getGraph());
                                else PlanAPI.showMessage("plannh.error.recipe_edit", data.getMachineName());
                            });
                            return true;
                        }));
            }
            return new SelectionGrid().choices(buttons);
        };
        final MachineProfile selected = data.getSelectedProfile();
        iconSlot(this, readIcon(data, selected), selected);
        name("node.options.extractor");
        onMousePressed(mouse -> {
            if (mouse != 0 && mouse != 1 || data.getAvailableProfiles()
                .isEmpty()) return false;
            final FlowchartScreen screen = (FlowchartScreen) getScreen();
            screen.togglePicker(this, () -> new CopiesPanel(node, choices.get()));
            return true;
        });
        onMouseScrolled((direction, _) -> scrollCopies(direction.modifier));
        tooltipBuilder(this::writeTooltip);
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        copiesPreview.commitIfDue();
        final double solved = readMachines();
        final OptionalInt preview = copiesPreview.getValue();
        final TargetMark mark = readCountMark(solved, preview);

        final boolean showsSolved = mark == null || mark == TargetMark.MISSED;
        final double machines = showsSolved ? solved : preview.orElse(data.configuredCopies());
        if (machines == shownCount && mark == shownMark) return;
        shownCount = machines;
        shownMark = mark;

        final String text = GuiHelper.formatSlotRate(machines);
        final IKey plain = IKey.str(text);
        final TooltipTheme.Role role = mark == null ? null : mark.getRole();
        final IKey styled = role == null ? plain : plain.style(role.code());
        count = styled.alignment(Alignment.BottomRight)
            .scale(PortSlot.countScale(text))
            .color(PlannhColors.TEXT::getColor)
            .shadow(true);
    }

    @Override
    public void dispose() {
        copiesPreview.commitNow();
        super.dispose();
    }

    private @Nullable TargetMark readCountMark(final double solved, final OptionalInt preview) {
        final double TOLERANCE = 1e-6;
        if (preview.isPresent()) return TargetMark.PENDING;
        if (!node.isCopiesTargeted()) return null;

        // `isBalancing()` is false for a new edit until `readMachines()` starts the solve
        final Graph graph = node.getCanvas()
            .getGraph();
        if (graph.isBalancing()) return TargetMark.PENDING;
        return Math.abs(solved - data.configuredCopies()) < TOLERANCE ? TargetMark.MET : TargetMark.MISSED;
    }

    private void writeTooltip(final RichTooltip tooltip) {
        final TooltipBuilder out = TooltipBuilder.create(tooltip);
        if (shownMark != null) {
            final OptionalInt preview = copiesPreview.getValue();
            final String copies = Integer.toString(preview.orElse(data.configuredCopies()));
            out.entry(IKey.lang("plannh.gui.node.port.target"), TooltipTheme.Role.TUNABLE, copies);
            final String markText = StatCollector.translateToLocal(shownMark.getLangKey());
            out.row(TooltipTheme.key(shownMark.getRole(), markText));
        }
        if (node.isCopiesTargeted()) out.langRow("plannh.settings.item_count_scroll");
        out.flush();
    }

    // `super.drawOverlay()` draws the GUI icon of a profile without an item. A count in `draw()` would be under the
    // icon
    @Override
    public void drawOverlay(final ModularGuiContext context, final WidgetThemeEntry<?> widgetTheme) {
        super.drawOverlay(context, widgetTheme);
        count.drawAtZeroPadded(context, getArea(), widgetTheme.getTheme());
    }

    /**
     * Step the machine count on the icon by {@code direction}, and edit the count after the player stops scrolling. The
     * count 2.4 steps up to 3, and down to 2. Return {@code false} when {@link NodeWidget#isCopiesTargeted} is false.
     */
    private boolean scrollCopies(final int direction) {
        if (!node.isCopiesTargeted()) return false;

        final OptionalInt preview = copiesPreview.getValue();
        final double machines = preview.isPresent() ? preview.getAsInt() : shownCount;
        final int current = (int) (direction > 0 ? Math.floor(machines) : Math.ceil(machines));
        final int next = Math.clamp(current + direction, CopyCountTarget.MIN, CopyCountTarget.MAX);
        if (next != current) copiesPreview.preview(next);
        return true;
    }

    private double readMachines() {
        final Balancer.NodeBalance balance = node.balance();
        return balance == null ? data.configuredCopies() : balance.operations();
    }

    private static IDrawable readIcon(final Node data, @Nullable final MachineProfile profile) {
        return profile == null ? GuiIcon.MACHINE : profile.getIcon(data.getHandlerRef());
    }

    private static @Nullable ItemStack readItem(final IDrawable icon) {
        return icon instanceof ItemDrawable item ? item.getItem() : null;
    }

    /**
     * A slot with the icon of {@code profile}. An item gets the item's tooltip from {@link ItemWidget}, and a GUI icon
     * gets the tooltip of {@link MachineProfile#addIconTooltip}.
     */
    private static ItemWidget<?> iconSlot(final ItemWidget<?> slot, final IDrawable icon,
        @Nullable final MachineProfile profile) {
        slot.size(GuiLayout.SLOT)
            .padding(1)
            .background(GuiTextures.SLOT_ITEM)
            .tooltipAutoUpdate(true);
        if (slot.getShownItem() != null) return slot;

        final IDrawable guiIcon = icon instanceof GuiIcon ? icon.asIcon()
            : icon.asIcon()
                .size(16);
        if (profile == null) return slot.overlay(guiIcon);
        return slot.overlay(guiIcon)
            .tooltipBuilder(profile::addIconTooltip);
    }
}
