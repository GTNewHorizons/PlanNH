package com.sbancuz.plannh.data.flowchart;

import net.minecraft.item.ItemStack;

import com.sbancuz.plannh.data.flowchart.balancer.Numerics;

/** {@link CellForm} has a GT cell of one fluid and the litres in the cell. */
public record CellForm(ItemStack filled, ItemStack empty, int litresPerCell) {

    /** A GT tank fills or drains one cell per tick. */
    public static final int TANK_CELLS_PER_SECOND = Numerics.TICKS_PER_SECOND;
}
