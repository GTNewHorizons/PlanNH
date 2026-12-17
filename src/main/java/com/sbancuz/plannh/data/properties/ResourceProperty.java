package com.sbancuz.plannh.data.properties;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.ObjLongConsumer;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;

import net.minecraft.item.ItemStack;

import com.sbancuz.plannh.data.flowchart.Port;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;

import lombok.Builder;
import lombok.Getter;
import lombok.experimental.SuperBuilder;

@SuperBuilder(builderMethodName = "emptyBuilder")
public class ResourceProperty<T> extends SummaryProperty<T> {

    @Builder.Default
    private final ToLongFunction<T> amountExtractor = _ -> 1;
    @Builder.Default
    private final ObjLongConsumer<T> amountUpdater = (_, _) -> {};

    /**
     * Return the value of a port after a pick. The arguments are the value before the pick and the {@link ItemStack} of
     * the pick. Return {@code null} when the pick isn't a value of this type.
     */
    @Getter
    @Builder.Default
    private final BiFunction<T, ItemStack, T> choiceParser = (value, _) -> value;

    @Builder.Default
    private final BiPredicate<Port<T>, Port<T>> connectionChecker = (_, _) -> true;
    @Builder.Default
    private final ToIntFunction<T> hashCodeExtractor = Objects::hashCode;

    @Builder.Default
    private final ToIntFunction<T> colorProvider = _ -> -1;
    @Builder.Default
    private final BiConsumer<TooltipBuilder, T> tooltip = (_, _) -> {};

    /** A pin/arrow color the type leaves to the GUI palette's unknown-port color. */
    public static final int UNSET = 0;

    @Getter
    @Builder.Default
    private final int pinInputColor = UNSET;
    @Getter
    @Builder.Default
    private final int pinOutputColor = UNSET;
    @Getter
    @Builder.Default
    private final int arrowColor = UNSET;

    @Override
    public String displayName() {
        return getKey();
    }

    public long extractAmount(final T value) {
        return amountExtractor.applyAsLong(value);
    }

    public void setAmount(final T value, final long newAmount) {
        amountUpdater.accept(value, newAmount);
    }

    public boolean canConnect(final Port<T> a, final Port<T> b) {
        return connectionChecker.test(a, b);
    }

    public int hashValue(final T value) {
        return hashCodeExtractor.applyAsInt(value);
    }

    /** Representative bare-RGB color for this value, or -1 when none is derivable. */
    public int color(final T value) {
        return colorProvider.applyAsInt(value);
    }

    @SuppressWarnings("unchecked")
    public void addTooltip(final TooltipBuilder out, final Object value) {
        this.tooltip.accept(out, (T) value);
    }

    public static <T> ResourcePropertyBuilder<T, ?, ?> builder(final String key, final T defaultValue) {
        return ResourceProperty.<T>emptyBuilder()
            .key(key)
            .defaultValue(defaultValue);
    }
}
