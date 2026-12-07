package com.sbancuz.plannh.gui.node;

import static org.lwjgl.opengl.GL11.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL11.glDisable;
import static org.lwjgl.opengl.GL11.glEnable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import net.minecraft.client.Minecraft;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.gtnewhorizons.modularui.api.math.Size;
import com.sbancuz.plannh.Compat;
import com.sbancuz.plannh.data.MachineProfile;
import com.sbancuz.plannh.data.RecipeRoom;
import com.sbancuz.plannh.data.flowchart.Node;
import com.sbancuz.plannh.data.flowchart.Port;
import com.sbancuz.plannh.gui.common.FlowchartWidget;
import com.sbancuz.plannh.gui.common.IFlowchartDraggable;
import com.sbancuz.plannh.mixins.GTNEIDefaultHandlerAccessor;

import codechicken.lib.vec.Rectangle4i;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.RecipeHandlerRef;
import codechicken.nei.recipe.widget.RecipeWidget;
import it.unimi.dsi.fastutil.ints.IntIntPair;
import lombok.Getter;

public class RecipeAreaWidget extends ParentWidget<RecipeAreaWidget> implements IFlowchartDraggable {

    // needed for proper positioning of the recipe
    private static final int WIDGET_OFFSET_X = 2;
    private static final Map<RecipeHandlerRef, Integer> handlers = new HashMap<>();
    private static final Set<RecipeWidget> widgets = new HashSet<>();

    private final NodeWidget parent;
    private final RecipeWidget neiWidget;
    private final RecipeHandlerRef handlerRef;
    // second index is used to differentiate duplicate item ports
    private final Map<IntIntPair, PortWidget> inputPortWidgets = new HashMap<>();
    private final Map<IntIntPair, PortWidget> outputPortWidgets = new HashMap<>();

    private static long lastHandlerUpdate = 0;
    private boolean success = true;
    @Getter
    private int recipeWidth = 0;

    /** The NEI recipe of {@code parent}. A {@link PortWidget} covers each stack. */
    public RecipeAreaWidget(NodeWidget parent) {
        name("node.recipe");
        this.parent = parent;
        Node data = parent.getData();

        handlerRef = data.getHandlerRef();
        if (!data.isAvailable() || handlerRef == null) {
            neiWidget = null;
            success = false;
            child(
                IKey.lang("plannh.gui.node.unavailable")
                    .asWidget());
            recipeWidth = 166;
            size(recipeWidth, 20);
            return;
        }
        neiWidget = new RecipeWidget(handlerRef);
        neiWidget.showAsWidget(true);
        neiWidget.x = WIDGET_OFFSET_X;

        final int recipeHeight;
        final GTNEIDefaultHandlerAccessor gtHandler = Compat.GREGTECH.isLoaded
            && handlerRef.handler instanceof GTNEIDefaultHandlerAccessor handler ? handler : null;
        if (gtHandler != null) {
            Size size = gtHandler.getNeiProperties().recipeBackgroundSize;
            recipeHeight = size.height;
            recipeWidth = size.width;
        } else {
            recipeHeight = neiWidget.h;
            recipeWidth = neiWidget.w;
        }

        RecipeWidgetAccessor accessor = (RecipeWidgetAccessor) neiWidget;
        int yShift = accessor.plannh$getHandlerInfo()
            .getYShift();

        // a port widget is in the recipe area when the slot of the port's stack is in `slotArea`
        final int slotLeft = -1 - PortWidget.PORT_OFFSET_X;
        final int slotTop = -1 - PortWidget.PORT_OFFSET_Y - yShift;
        final Rectangle4i slotArea = new Rectangle4i(slotLeft, slotTop, recipeWidth, recipeHeight);
        final MachineProfile profile = data.getSelectedProfile();
        final RecipeRoom room = profile.getProvider()
            .findRecipeRoom(handlerRef.handler, slotArea);
        data.recipeContext()
            .placeAddedPorts(room);

        List<Port<?>> inputs = data.getInputs();
        List<Port<?>> outputs = data.getOutputs();
        accessor.plannh$setInputs(
            inputs.stream()
                .map(Port::getAllStacks)
                .flatMap(List::stream)
                .toList());
        accessor.plannh$setOutputs(
            outputs.stream()
                .map(Port::getAllStacks)
                .flatMap(List::stream)
                .toList());
        final Stream<PositionedStack> portStacks = Stream.concat(inputs.stream(), outputs.stream())
            .flatMap(
                port -> port.getAllStacks()
                    .stream());
        final int portsWidth = portStacks.mapToInt(stack -> PortWidget.portRight(stack))
            .max()
            .orElse(0);
        final int portsHeight = Stream.concat(inputs.stream(), outputs.stream())
            .flatMap(
                port -> port.getAllStacks()
                    .stream())
            .mapToInt(stack -> PortWidget.portBottom(stack, yShift))
            .max()
            .orElse(0);
        recipeWidth = Math.max(recipeWidth, portsWidth);
        size(recipeWidth, Math.max(recipeHeight, portsHeight));

        // `RecipeWidget.drawItem()` passes each stack to the `PortSlot` of the stack's port
        final Map<PositionedStack, PortSlot> slots = new IdentityHashMap<>();
        accessor.plannh$setStackDrawer(stack -> {
            final PortSlot slot = slots.get(stack);
            return slot != null && slot.draw();
        });

        // inputs
        for (int i = 0; i < inputs.size(); i++) {
            Port<?> port = inputs.get(i);
            List<PositionedStack> stacks = port.getAllStacks();
            for (int j = 0; j < stacks.size(); j++) {
                IntIntPair index = IntIntPair.of(i, j);

                PortWidget portWidget = new PortWidget(
                    parent,
                    index,
                    true,
                    port.getAmount() > 0 ? PortWidget.PortType.INPUT : PortWidget.PortType.CATALYST,
                    yShift,
                    getPortWidgets(true));
                inputPortWidgets.put(index, portWidget);
                slots.put(stacks.get(j), portWidget.getSlot());
                child(portWidget);
            }
        }

        // outputs
        for (int i = 0; i < outputs.size(); i++) {
            Port<?> port = outputs.get(i);
            List<PositionedStack> stacks = port.getAllStacks();
            for (int j = 0; j < stacks.size(); j++) {
                IntIntPair index = IntIntPair.of(i, j);

                PortWidget portWidget = new PortWidget(
                    parent,
                    index,
                    false,
                    port.getAmount() > 0 ? PortWidget.PortType.OUTPUT : PortWidget.PortType.CATALYST,
                    yShift,
                    getPortWidgets(false));
                outputPortWidgets.put(index, portWidget);
                slots.put(stacks.get(j), portWidget.getSlot());
                child(portWidget);
            }
        }
    }

    @Override
    public FlowchartWidget<?, ?> getFlowchartParent() {
        return parent;
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        if (!success) return;

        final long now = Minecraft.getSystemTime();
        if (now - lastHandlerUpdate > 50) {
            lastHandlerUpdate = now;

            handlers.keySet()
                .forEach(handlerRef -> handlerRef.handler.onUpdate());
            widgets.forEach(neiWidget -> ((RecipeWidgetAccessor) neiWidget).plannh$setUpdate(true));
        }

        glEnable(GL_TEXTURE_2D);
        neiWidget.draw(0, 0);
        glDisable(GL_TEXTURE_2D);
    }

    @Override
    public void onInit() {
        if (success) {
            handlers.computeIfPresent(handlerRef, (_, i) -> i + 1);
            handlers.putIfAbsent(handlerRef, 1);
            widgets.add(neiWidget);
        }
    }

    @Override
    public void dispose() {
        if (success) {
            handlers.computeIfPresent(handlerRef, (_, i) -> i - 1);
            if (handlers.get(handlerRef) == 0) handlers.remove(handlerRef);
            widgets.remove(neiWidget);
        }
        super.dispose();
    }

    public Map<IntIntPair, PortWidget> getPortWidgets(boolean isInput) {
        return isInput ? inputPortWidgets : outputPortWidgets;
    }
}
