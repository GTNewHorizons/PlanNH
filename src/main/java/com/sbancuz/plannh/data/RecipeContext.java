package com.sbancuz.plannh.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;

import org.jetbrains.annotations.Contract;

import com.google.common.collect.Iterables;
import com.sbancuz.plannh.data.flowchart.Port;
import com.sbancuz.plannh.data.properties.RecipeProperty;

import codechicken.nei.PositionedStack;

/** Finalized recipe facts and port ordering. Individual ports remain configurable by their owning node. */
public final class RecipeContext {

    private static final int NEI_SLOT_SIZE = 18;
    private static final int NEI_SLOT_GAP = 2;

    private final Map<RecipeProperty<?>, Object> properties;
    private final List<Port<?>> inputs;
    private final List<Port<?>> outputs;

    private RecipeContext(final Map<RecipeProperty<?>, Object> properties, final List<Port<?>> inputs,
        final List<Port<?>> outputs) {
        this.properties = Map.copyOf(properties);
        this.inputs = List.copyOf(inputs);
        this.outputs = List.copyOf(outputs);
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
     * cover each other or a port widget of the recipe.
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

        shownInputs.addAll(addedInputs);
        shownOutputs.addAll(addedOutputs);
        return new RecipeContext(properties, shownInputs, shownOutputs);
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
}
