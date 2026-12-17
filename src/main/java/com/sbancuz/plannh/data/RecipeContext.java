package com.sbancuz.plannh.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;

import org.jetbrains.annotations.Contract;

import com.google.common.collect.Iterables;
import com.sbancuz.plannh.data.flowchart.Port;
import com.sbancuz.plannh.data.properties.RecipeProperty;

import codechicken.lib.vec.Rectangle4i;
import codechicken.nei.PositionedStack;

/** Finalized recipe facts and port ordering. Individual ports remain configurable by their owning node. */
public final class RecipeContext {

    private static final int NEI_SLOT_SIZE = 18;
    private static final int NEI_SLOT_GAP = 2;

    private final Map<RecipeProperty<?>, Object> properties;
    private final List<Port<?>> inputs;
    private final List<Port<?>> outputs;
    private final int recipeInputCount;
    private final int recipeOutputCount;

    private RecipeContext(final Map<RecipeProperty<?>, Object> properties, final List<Port<?>> inputs,
        final List<Port<?>> outputs) {
        this(properties, inputs, outputs, inputs.size(), outputs.size());
    }

    private RecipeContext(final Map<RecipeProperty<?>, Object> properties, final List<Port<?>> inputs,
        final List<Port<?>> outputs, final int recipeInputCount, final int recipeOutputCount) {
        this.properties = Map.copyOf(properties);
        this.inputs = List.copyOf(inputs);
        this.outputs = List.copyOf(outputs);
        this.recipeInputCount = recipeInputCount;
        this.recipeOutputCount = recipeOutputCount;
    }

    public static Builder builder() {
        return new Builder();
    }

    public Map<RecipeProperty<?>, Object> properties() {
        return properties;
    }

    public List<Port<?>> inputs() {
        return inputs;
    }

    public List<Port<?>> outputs() {
        return outputs;
    }

    /**
     * Return a context of the ports of a node after the picks. {@code inputPicks} and {@code outputPicks} map the index
     * of a port to the choice of {@link Port#pick}. Replace each port with the {@code shown} port of
     * {@link Port#expand}, and put the ports that the expansions add to a side after the ports of the recipe. Merge the
     * added ports that can connect. Put the added ports in a row below the recipe. The port widgets of the row don't
     * cover each other or a port widget of the recipe. {@link #placeAddedPorts} moves the added ports into the recipe.
     */
    public RecipeContext withPicks(final Map<Integer, ItemStack> inputPicks,
        final Map<Integer, ItemStack> outputPicks) {
        inputPicks.forEach(
            (index, choice) -> inputs.get(index)
                .pick(choice));
        outputPicks.forEach(
            (index, choice) -> outputs.get(index)
                .pick(choice));

        final List<Port<?>> shownInputs = new ArrayList<>();
        final List<Port<?>> shownOutputs = new ArrayList<>();
        final List<Port<?>> addedInputs = new ArrayList<>();
        final List<Port<?>> addedOutputs = new ArrayList<>();
        for (final Port<?> port : inputs) {
            final Port.Expansion expansion = port.expand();
            shownInputs.add(expansion.shown());
            addedOutputs.addAll(expansion.otherSide());
        }
        for (final Port<?> port : outputs) {
            final Port.Expansion expansion = port.expand();
            shownOutputs.add(expansion.shown());
            addedInputs.addAll(expansion.otherSide());
        }
        deduplicate(addedInputs);
        deduplicate(addedOutputs);

        int rowY = 0;
        for (final Port<?> port : Iterables.concat(shownInputs, shownOutputs)) {
            for (final PositionedStack stack : port.getAllStacks()) {
                rowY = Math.max(rowY, stack.rely + stack.height + NEI_SLOT_GAP);
            }
        }
        final int inputsLeft = findLeftEdge(shownInputs.isEmpty() ? shownOutputs : shownInputs);
        final int outputsLeft = findLeftEdge(shownOutputs.isEmpty() ? shownInputs : shownOutputs);
        final int inputsRight = inputsLeft + addedInputs.size() * NEI_SLOT_SIZE;
        final int outputsRight = outputsLeft + addedOutputs.size() * NEI_SLOT_SIZE;
        final boolean coversAddedInputs = !addedInputs.isEmpty() && outputsLeft < inputsRight
            && inputsLeft < outputsRight;
        placeInRow(addedInputs, inputsLeft, rowY);
        placeInRow(addedOutputs, coversAddedInputs ? inputsRight : outputsLeft, rowY);

        final int recipeInputs = shownInputs.size();
        final int recipeOutputs = shownOutputs.size();
        shownInputs.addAll(addedInputs);
        shownOutputs.addAll(addedOutputs);
        return new RecipeContext(properties, shownInputs, shownOutputs, recipeInputs, recipeOutputs);
    }

    private int findLeftEdge(final List<Port<?>> ports) {
        int left = Integer.MAX_VALUE;
        for (final Port<?> port : ports) {
            for (final PositionedStack stack : port.getAllStacks()) left = Math.min(left, stack.relx);
        }
        return left == Integer.MAX_VALUE ? 0 : left;
    }

    private void placeInRow(final List<Port<?>> ports, final int left, final int y) {
        for (int i = 0; i < ports.size(); i++) {
            final PositionedStack stack = ports.get(i)
                .getAllStacks()
                .getFirst();
            stack.relx = left + i * NEI_SLOT_SIZE;
            stack.rely = y;
        }
    }

    /**
     * Move each port that {@link #withPicks} added to the free slot of {@code room} nearest to the recipe's ports of
     * the side. A free slot is inside {@link RecipeRoom#area}, covers neither another port nor a box of
     * {@link RecipeRoom#blocked}, and is on the half of the recipe of the side. Prefer a free slot of
     * {@link RecipeRoom#slots}, then a free slot in the rows and columns of the side's ports. The distance counts a row
     * up or down as more than a column to the side. Leave an added port below the recipe when {@code room} doesn't have
     * a free slot.
     */
    public void placeAddedPorts(final RecipeRoom room) {
        final List<Rectangle4i> inputSlots = findSlots(inputs.subList(0, recipeInputCount));
        final List<Rectangle4i> outputSlots = findSlots(outputs.subList(0, recipeOutputCount));
        final List<Rectangle4i> taken = new ArrayList<>(room.blocked());
        taken.addAll(inputSlots);
        taken.addAll(outputSlots);

        for (final boolean input : new boolean[] { true, false }) {
            final List<Port<?>> side = input ? inputs : outputs;
            final List<Rectangle4i> ownSlots = input ? inputSlots : outputSlots;
            final List<Rectangle4i> otherSlots = input ? outputSlots : inputSlots;
            final List<Rectangle4i> anchors = ownSlots.isEmpty() ? otherSlots : ownSlots;
            final Predicate<Rectangle4i> isOnSide = findSideTest(input, ownSlots, otherSlots);
            final Predicate<Rectangle4i> isUsable = slot -> isOnSide.test(slot) && isFree(slot, room.area(), taken);

            final int recipeCount = input ? recipeInputCount : recipeOutputCount;
            for (final Port<?> added : side.subList(recipeCount, side.size())) {
                Rectangle4i slot = findNearestSlot(room.slots(), anchors, isUsable);
                if (slot == null) slot = findNearestSlot(listGridSlots(anchors, room.area()), anchors, isUsable);

                final PositionedStack stack = added.getAllStacks()
                    .getFirst();
                if (slot != null) {
                    stack.relx = slot.x + 1;
                    stack.rely = slot.y + 1;
                }
                taken.add(findSlot(stack));
            }
        }
    }

    public boolean isAdded(final boolean input, final int index) {
        return index >= (input ? recipeInputCount : recipeOutputCount);
    }

    private List<Rectangle4i> findSlots(final List<Port<?>> ports) {
        final List<Rectangle4i> slots = new ArrayList<>();
        for (final Port<?> port : ports) {
            for (final PositionedStack stack : port.getAllStacks()) slots.add(findSlot(stack));
        }
        return slots;
    }

    private Rectangle4i findSlot(final PositionedStack stack) {
        return new Rectangle4i(stack.relx - 1, stack.rely - 1, NEI_SLOT_SIZE, NEI_SLOT_SIZE);
    }

    /**
     * Return the test of a slot on the half of the recipe of {@code own}. The halves split the recipe along the axis
     * with the wider gap between the bounds of {@code own} and of {@code other}. When {@code own} is empty, the inputs'
     * half is left of {@code other}, and the outputs' half is right of {@code other}.
     */
    private Predicate<Rectangle4i> findSideTest(final boolean input, final List<Rectangle4i> own,
        final List<Rectangle4i> other) {
        if (other.isEmpty()) return slot -> true;
        final Rectangle4i otherBounds = findBounds(other);
        final int edgeX = input ? otherBounds.x : otherBounds.x + otherBounds.w;
        final Rectangle4i ownBounds = own.isEmpty() ? new Rectangle4i(edgeX, otherBounds.y, 0, otherBounds.h)
            : findBounds(own);

        final Span ownX = new Span(ownBounds.x, ownBounds.w);
        final Span otherX = new Span(otherBounds.x, otherBounds.w);
        final Span ownY = new Span(ownBounds.y, ownBounds.h);
        final Span otherY = new Span(otherBounds.y, otherBounds.h);
        // a negative gap is an overlap
        final int gapX = Math.max(ownX.start, otherX.start)
            - Math.min(ownX.start + ownX.length, otherX.start + otherX.length);
        final int gapY = Math.max(ownY.start, otherY.start)
            - Math.min(ownY.start + ownY.length, otherY.start + otherY.length);
        if (gapX >= gapY) {
            return slot -> ownX.isNearer(new Span(slot.x, slot.w), otherX);
        }
        return slot -> ownY.isNearer(new Span(slot.y, slot.h), otherY);
    }

    private Rectangle4i findBounds(final List<Rectangle4i> slots) {
        int left = Integer.MAX_VALUE;
        int top = Integer.MAX_VALUE;
        int right = Integer.MIN_VALUE;
        int bottom = Integer.MIN_VALUE;
        for (final Rectangle4i slot : slots) {
            left = Math.min(left, slot.x);
            top = Math.min(top, slot.y);
            right = Math.max(right, slot.x + slot.w);
            bottom = Math.max(bottom, slot.y + slot.h);
        }
        return new Rectangle4i(left, top, right - left, bottom - top);
    }

    private boolean isFree(final Rectangle4i slot, final Rectangle4i area, final List<Rectangle4i> taken) {
        final boolean isInside = slot.x >= area.x && slot.y >= area.y
            && slot.x + slot.w <= area.x + area.w
            && slot.y + slot.h <= area.y + area.h;
        if (!isInside) return false;
        for (final Rectangle4i other : taken) {
            if (other.intersects(slot)) return false;
        }
        return true;
    }

    /**
     * Return the slot of {@code candidates} that passes {@code isUsable} and is nearest to a slot of {@code anchors},
     * or {@code null} when each candidate fails. The first of two candidates at one distance wins.
     */
    private @Nullable Rectangle4i findNearestSlot(final List<Rectangle4i> candidates, final List<Rectangle4i> anchors,
        final Predicate<Rectangle4i> isUsable) {
        final int VERTICAL_COST = 2;
        Rectangle4i nearest = null;
        int nearestDistance = Integer.MAX_VALUE;
        for (final Rectangle4i candidate : candidates) {
            int distance = anchors.isEmpty() ? 0 : Integer.MAX_VALUE;
            for (final Rectangle4i anchor : anchors) {
                final int steps = Math.abs(candidate.x - anchor.x) + VERTICAL_COST * Math.abs(candidate.y - anchor.y);
                distance = Math.min(distance, steps);
            }
            if (distance >= nearestDistance || !isUsable.test(candidate)) continue;
            nearest = candidate;
            nearestDistance = distance;
        }
        return nearest;
    }

    /** Return each slot inside {@code area} in a row and a column of a slot of {@code anchors}. */
    private List<Rectangle4i> listGridSlots(final List<Rectangle4i> anchors, final Rectangle4i area) {
        final List<Rectangle4i> slots = new ArrayList<>();
        for (final Rectangle4i anchor : anchors) {
            final int left = anchor.x - Math.floorDiv(anchor.x - area.x, NEI_SLOT_SIZE) * NEI_SLOT_SIZE;
            final int top = anchor.y - Math.floorDiv(anchor.y - area.y, NEI_SLOT_SIZE) * NEI_SLOT_SIZE;
            for (int y = top; y + NEI_SLOT_SIZE <= area.y + area.h; y += NEI_SLOT_SIZE) {
                for (int x = left; x + NEI_SLOT_SIZE <= area.x + area.w; x += NEI_SLOT_SIZE) {
                    slots.add(new Rectangle4i(x, y, NEI_SLOT_SIZE, NEI_SLOT_SIZE));
                }
            }
        }
        return slots;
    }

    private static void deduplicate(final List<Port<?>> ports) {
        for (int i = 0; i < ports.size(); i++) {
            final Port<?> port = ports.get(i);
            for (int j = i + 1; j < ports.size();) {
                if (!port.canConnect(ports.get(j))) {
                    j++;
                    continue;
                }
                port.merge(ports.remove(j));
            }
        }
    }

    public <T> T get(final RecipeProperty<T> property) {
        return getOrDefault(property, property.getDefaultValue());
    }

    public boolean contains(final RecipeProperty<?> property) {
        return properties.containsKey(property);
    }

    @SuppressWarnings("unchecked")
    @Contract("_, !null -> !null")
    @Nullable
    public <T> T getOrDefault(final RecipeProperty<T> property, @Nullable final T fallback) {
        final T value = (T) properties.get(property);
        return value != null ? value : fallback;
    }

    /** Mutable extraction state. Building transfers ownership of its ports to a single context. */
    public static final class Builder {

        private final Map<RecipeProperty<?>, Object> properties = new HashMap<>();
        private final List<Port<?>> inputs = new ArrayList<>();
        private final List<Port<?>> outputs = new ArrayList<>();
        private boolean built;

        private Builder() {}

        public <T> Builder property(final RecipeProperty<T> property, @Nullable final T value) {
            properties.put(property, value);
            return this;
        }

        public <T> T get(final RecipeProperty<T> property) {
            return getOrDefault(property, property.getDefaultValue());
        }

        @SuppressWarnings("unchecked")
        public <T> T getOrDefault(final RecipeProperty<T> property, final T fallback) {
            final T value = (T) properties.get(property);
            return value != null ? value : fallback;
        }

        public boolean contains(final RecipeProperty<?> property) {
            return properties.containsKey(property);
        }

        public Builder input(final Port<?> port) {
            inputs.add(port);
            return this;
        }

        public Builder output(final Port<?> port) {
            outputs.add(port);
            return this;
        }

        public List<Port<?>> inputs() {
            return inputs;
        }

        public List<Port<?>> outputs() {
            return outputs;
        }

        public RecipeContext build() {
            if (built) throw new IllegalStateException("Recipe context has already been built");
            built = true;
            deduplicate(inputs);
            deduplicate(outputs);
            return new RecipeContext(properties, inputs, outputs);
        }
    }

    /**
     * {@link Span} is the extent of a box along one axis. The coordinates are the coordinates of
     * {@code PositionedStack}.
     */
    private record Span(int start, int length) {

        /** Return true when the middle of {@code slot} is nearer to this span than to {@code other}. */
        private boolean isNearer(final Span slot, final Span other) {
            final boolean isFirst = 2 * start + length < 2 * other.start + other.length;
            final int doubleDivider = isFirst ? start + length + other.start : other.start + other.length + start;
            final int doubleMiddle = 2 * slot.start + slot.length;
            return isFirst ? doubleMiddle < doubleDivider : doubleMiddle > doubleDivider;
        }
    }
}
