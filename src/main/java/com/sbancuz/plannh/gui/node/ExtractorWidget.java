package com.sbancuz.plannh.gui.node;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.drawable.GuiTextures;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.sbancuz.plannh.api.PlanAPI;
import com.sbancuz.plannh.data.MachineProfile;
import com.sbancuz.plannh.data.flowchart.Node;
import com.sbancuz.plannh.gui.FlowchartScreen;
import com.sbancuz.plannh.gui.GuiIcon;
import com.sbancuz.plannh.gui.common.SelectionGrid;

/** The selected extractor is an icon; its alternatives share the item picker's panel and layout. */
final class ExtractorWidget extends ButtonWidget<ExtractorWidget> {

    private final Node data;

    ExtractorWidget(final NodeWidget node) {
        data = node.getData();
        final Supplier<SelectionGrid> choices = () -> {
            final List<ButtonWidget<?>> buttons = new ArrayList<>();
            for (final MachineProfile profile : data.getAvailableProfiles()) {
                final IDrawable icon = profile.getIcon(data.getHandlerRef());
                buttons.add(
                    new ButtonWidget<>().name("extractor.choice")
                        .size(SelectionGrid.SLOT)
                        .background(GuiTextures.SLOT_ITEM)
                        .overlay(
                            icon.asIcon()
                                .size(icon instanceof GuiIcon ? 12 : 16))
                        .tooltipBuilder(tooltip -> profile.addIconTooltip(icon, tooltip))
                        .tooltipAutoUpdate(true)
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
        name("node.options.extractor");
        size(SelectionGrid.SLOT);
        background(GuiTextures.SLOT_ITEM);
        final MachineProfile selected = data.getSelectedProfile();
        final IDrawable icon = selected == null ? GuiIcon.MACHINE : selected.getIcon(data.getHandlerRef());
        overlay(
            icon.asIcon()
                .size(icon instanceof GuiIcon ? 12 : 16));
        if (selected != null) tooltipBuilder(tooltip -> selected.addIconTooltip(icon, tooltip));
        tooltipAutoUpdate(true);
        onMousePressed(mouse -> {
            if (mouse != 0 && mouse != 1 || data.getAvailableProfiles()
                .isEmpty()) return false;
            final FlowchartScreen screen = (FlowchartScreen) getScreen();
            screen.togglePicker(this, choices);
            return true;
        });
    }
}
