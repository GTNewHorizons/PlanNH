package com.sbancuz.plannh.data.flowchart;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;

import com.sbancuz.plannh.Compat;
import com.sbancuz.plannh.api.RecipePropertyAPI;
import com.sbancuz.plannh.data.flowchart.resource.LongFluidStack;
import com.sbancuz.plannh.data.provider.gregtech.GTHooks;

import codechicken.nei.PositionedStack;

/**
 * The fluid of a {@link FluidPort} can go in or out of the machine as GT cells. The port is in cell form after a
 * {@link #pick} of the filled cell. In cell form, the port expands to a {@link CellPort} of filled cells, and a
 * {@link CellPort} of empty cells on the other side.
 */
public final class FluidPort extends Port<LongFluidStack> {

    private @Nullable CellForm cellForm;

    public FluidPort(final LongFluidStack value, final float chance, final PositionedStack display) {
        super(RecipePropertyAPI.FLUID, value, chance, display);
    }

    @Override
    public List<ItemStack> listAlternatives(final int stackIndex) {
        final CellForm cell = findCellForm();
        final List<ItemStack> alternatives = new ArrayList<>(super.listAlternatives(stackIndex));
        if (cell != null) alternatives.add(cell.filled());
        return alternatives;
    }

    @Override
    public void pick(final ItemStack choice) {
        final CellForm cell = findCellForm();
        if (cell != null && choice.isItemEqual(cell.filled())) cellForm = cell;
        else super.pick(choice);
    }

    @Override
    public Expansion expand() {
        if (cellForm == null) return super.expand();
        return new Expansion(CellPort.fillCells(this), List.of(CellPort.emptyCells(this)));
    }

    /**
     * Return the cell form of this port.
     *
     * @throws IllegalStateException when this port isn't in cell form
     */
    public CellForm requireCellForm() {
        if (cellForm == null) throw new IllegalStateException("Fluid port isn't in cell form");
        return cellForm;
    }

    public @Nullable CellForm findCellForm() {
        final boolean hasCells = Compat.GREGTECH.isLoaded && getAmount() > 0;
        return hasCells ? GTHooks.findCellForm(getValue().stack) : null;
    }
}
