package com.sbancuz.plannh.data.provider.gregtech;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidContainerRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.utils.Color;
import com.gtnewhorizons.modularui.api.math.Pos2d;
import com.gtnewhorizons.modularui.api.math.Size;
import com.gtnewhorizons.modularui.api.widget.Widget;
import com.gtnewhorizons.modularui.common.widget.SlotWidget;
import com.sbancuz.plannh.data.RecipeRoom;
import com.sbancuz.plannh.data.flowchart.CellForm;
import com.sbancuz.plannh.mixins.GTNEIDefaultHandlerAccessor;

import codechicken.lib.vec.Rectangle4i;
import codechicken.nei.recipe.IRecipeHandler;
import gregtech.api.enums.ItemList;
import gregtech.api.items.MetaGeneratedItem;

/** GT class references, isolated. Only call behind {@code Compat.GREGTECH.isLoaded}. */
public final class GTHooks {

    private GTHooks() {}

    /**
     * GT MetaGeneratedItem (dusts, ingots, cells, circuits, etc.) colors are added at draw time (`MaterialsInit.java`).
     * Therefore, need to use `.getRGBA` and not Minecraft `.getColorFromItemStack`
     */
    public static int materialTint(final ItemStack stack) {
        if (stack.getItem() instanceof final MetaGeneratedItem gtItem) {
            final short[] rgba = gtItem.getRGBa(stack);
            if (rgba != null && rgba.length >= 3) {
                return Color.rgb(rgba[0], rgba[1], rgba[2]);
            }
        }
        return 0xFFFFFF;
    }

    /**
     * Return the cell of {@code fluid} that GT recipes take, or {@code null} when {@code fluid} doesn't have one. GT
     * registers each material cell as the filled form of {@link ItemList#Cell_Empty}.
     */
    public static @Nullable CellForm findCellForm(final FluidStack fluid) {
        final ItemStack empty = ItemList.Cell_Empty.get(1);
        final FluidStack unlimited = new FluidStack(fluid, Integer.MAX_VALUE);
        final ItemStack filled = FluidContainerRegistry.fillFluidContainer(unlimited, empty);
        if (filled == null) return null;

        final FluidStack content = FluidContainerRegistry.getFluidForFilledItem(filled);
        if (content == null || content.amount <= 0) return null;
        return new CellForm(filled, empty, content.amount);
    }

    /**
     * Return the room in {@code area} of the NEI template of {@code handler}. A slot widget of the template is the slot
     * of a stack, and each other widget is a blocked box, such as the progress bar or the GT logo. A handler without a
     * GT template gets a room without slots or blocked boxes.
     */
    public static RecipeRoom findRecipeRoom(final IRecipeHandler handler, final Rectangle4i area) {
        final List<Rectangle4i> slots = new ArrayList<>();
        final List<Rectangle4i> blocked = new ArrayList<>();
        if (!(handler instanceof GTNEIDefaultHandlerAccessor template)) return new RecipeRoom(area, slots, blocked);

        for (final Widget widget : template.getModularWindow()
            .getChildren()) {
            final Pos2d pos = widget.getPos();
            final Size size = widget.getSize();
            final Rectangle4i box = new Rectangle4i(pos.x, pos.y, size.width, size.height);
            (widget instanceof SlotWidget ? slots : blocked).add(box);
        }
        return new RecipeRoom(area, slots, blocked);
    }
}
