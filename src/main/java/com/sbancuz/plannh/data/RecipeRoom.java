package com.sbancuz.plannh.data;

import java.util.List;

import codechicken.lib.vec.Rectangle4i;

/**
 * {@link RecipeRoom} has the room of an NEI recipe for the slot of a port. The boxes of {@link RecipeRoom} are in the
 * coordinates of {@code PositionedStack}. A slot is 18 pixels, and the stack of the slot is 1 pixel inside the slot.
 *
 * @param area    the room of each slot
 * @param slots   the slots of the recipe's background. A slot can have a stack
 * @param blocked the boxes of drawings that a slot doesn't cover, such as a progress bar
 */
public record RecipeRoom(Rectangle4i area, List<Rectangle4i> slots, List<Rectangle4i> blocked) {

    public RecipeRoom {
        slots = List.copyOf(slots);
        blocked = List.copyOf(blocked);
    }
}
