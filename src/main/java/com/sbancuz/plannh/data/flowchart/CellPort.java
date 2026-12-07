package com.sbancuz.plannh.data.flowchart;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;

import com.sbancuz.plannh.api.RecipePropertyAPI;
import com.sbancuz.plannh.data.flowchart.resource.LongItemStack;

import codechicken.nei.PositionedStack;
import lombok.Getter;

/**
 * {@code CellPort} is a port of GT cells for a {@link FluidPort} in cell form. A port of filled cells replaces the
 * fluid port. A port of empty cells is on the other side of the recipe, and has the empty cells of each fluid port in
 * cell form on the side of the filled cells.
 *
 * The amount counts parts of a cell, and {@link #getAmountPerUnit} parts make one cell. A port of one fluid counts in
 * litres, so the parts per cell are the litres of the cell. When two ports of empty cells merge, the parts per cell
 * become the least common multiple of the two, so each amount stays a whole number:
 *
 * <pre>
 * 500 L of Hydrogen, 1000 L cells          amount   500, parts per cell  1000  ->  0.5 cells
 * merged with 144 L of Tin, 144 L cells    amount 27000, parts per cell 18000  ->  1.5 cells
 * </pre>
 */
public final class CellPort extends Port<LongItemStack> {

    @Getter
    private final List<FluidPort> sources = new ArrayList<>();
    @Getter
    private final boolean empty;
    private List<ItemStack> alternatives = List.of();

    private CellPort(final FluidPort source, final boolean empty, final PositionedStack display) {
        super(
            RecipePropertyAPI.ITEM,
            new LongItemStack(display.item.copy(), source.getAmount()),
            source.getChance(),
            display);
        sources.add(source);
        this.empty = empty;
        final CellForm cell = source.requireCellForm();
        setAmountPerUnit(cell.litresPerCell());
    }

    /** Return a port of filled cells at the places of the stacks of {@code source}. */
    public static CellPort fillCells(final FluidPort source) {
        final CellForm cell = source.requireCellForm();
        final List<PositionedStack> displays = source.getAllStacks();
        final ItemStack filled = cell.filled();
        final PositionedStack firstDisplay = placeCell(filled, displays.getFirst());
        final CellPort port = new CellPort(source, false, firstDisplay);
        // the picker of filled cells has the choices of the fluid, so the port can switch back to the fluid
        port.alternatives = source.listAlternatives(0);
        for (final PositionedStack display : displays.subList(1, displays.size())) {
            port.getAllStacks()
                .add(placeCell(filled, display));
        }
        return port;
    }

    public static CellPort emptyCells(final FluidPort source) {
        final ItemStack empty = source.requireCellForm()
            .empty();
        return new CellPort(source, true, new PositionedStack(empty.copy(), 0, 0, false));
    }

    private static PositionedStack placeCell(final ItemStack cell, final PositionedStack display) {
        return new PositionedStack(cell.copy(), display.relx, display.rely, false);
    }

    @Override
    public List<ItemStack> listAlternatives(final int stackIndex) {
        return alternatives;
    }

    /**
     * Add the cells of {@code other} to this port. Both ports first convert to the least common multiple of the two
     * parts per cell. The stack of {@code other} isn't added, so a side has one slot of empty cells.
     *
     * @throws IllegalArgumentException when {@code other} isn't a {@link CellPort}
     */
    @Override
    public void merge(final Port<?> other) {
        if (!(other instanceof CellPort cells)) throw new IllegalArgumentException("Cell port merges only cells");
        final long unitsPerCell = lcm(getAmountPerUnit(), cells.getAmountPerUnit());
        convertUnits(unitsPerCell);
        cells.convertUnits(unitsPerCell);
        addAmount(cells);
        sources.addAll(cells.sources);
    }

    private static long lcm(final long a, final long b) {
        long gcd = a;
        long rest = b;
        while (rest != 0) {
            final long next = gcd % rest;
            gcd = rest;
            rest = next;
        }
        return Math.multiplyExact(a / gcd, b);
    }

    private void convertUnits(final long unitsPerCell) {
        final long amount = Math.multiplyExact(getAmount(), unitsPerCell / getAmountPerUnit());
        getValue().amount = amount;
        setAmountPerUnit(unitsPerCell);
    }

    /**
     * Return {@code true} when {@code other} has cells of the item of this port. A {@link CellPort} has one item and
     * doesn't cycle through alternatives.
     */
    @Override
    public boolean canConnect(final Port<?> other) {
        if (!(other instanceof CellPort cells)) return super.canConnect(other);
        return getValue().stack.isItemEqual(cells.getValue().stack);
    }
}
