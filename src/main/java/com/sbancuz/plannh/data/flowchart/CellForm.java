package com.sbancuz.plannh.data.flowchart;

import net.minecraft.item.ItemStack;

/** {@link CellForm} has a GT cell of one fluid and the litres in the cell. */
public record CellForm(ItemStack filled, ItemStack empty, int litresPerCell) {}
