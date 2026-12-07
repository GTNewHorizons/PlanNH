package com.sbancuz.plannh.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;

import org.jetbrains.annotations.Contract;

import com.sbancuz.plannh.data.flowchart.Port;
import com.sbancuz.plannh.data.properties.RecipeProperty;

/** Finalized recipe facts and port ordering. Individual ports remain configurable by their owning node. */
public final class RecipeContext {

    private final Map<RecipeProperty<?>, Object> properties;
    private final List<Port<?>> inputs;
    private final List<Port<?>> outputs;

    private RecipeContext(final Builder builder) {
        properties = Map.copyOf(builder.properties);
        inputs = List.copyOf(builder.inputs);
        outputs = List.copyOf(builder.outputs);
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
     * of a port to the choice of {@link Port#pick}.
     */
    public RecipeContext withPicks(final Map<Integer, ItemStack> inputPicks,
        final Map<Integer, ItemStack> outputPicks) {
        inputPicks.forEach(
            (index, choice) -> inputs.get(index)
                .pick(choice));
        outputPicks.forEach(
            (index, choice) -> outputs.get(index)
                .pick(choice));
        return this;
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
            return new RecipeContext(this);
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
    }
}
