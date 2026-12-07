package com.sbancuz.plannh.gui;

import java.util.Locale;

import net.minecraft.util.StatCollector;

import org.apache.commons.lang3.StringUtils;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.sbancuz.plannh.data.flowchart.balancer.Numerics;

/** {@code GuiHelper} formats machine counts, rates, and durations. */
public final class GuiHelper {

    // NEI's and AE2's ReadableNumberConverter use these suffixes over 1000. Fluid amounts in buckets end in B, so a
    // billion is G
    private static final String SI_SUFFIXES = "kMGTPE";
    private static final double[] THOUSANDS = { 1, 1e3, 1e6, 1e9, 1e12, 1e15, 1e18 };

    private static final LangScope NUMBER = LangScope.ROOT.child("gui.number");

    private GuiHelper() {}

    /**
     * Format a machine count. A nonzero count doesn't round to 0, because a machine in the chart isn't idle.
     *
     * <pre>
     *     4        ->  4
     *     2.5      ->  2.50
     *     0.004    ->  0.004
     * </pre>
     */
    public static String formatCount(final double count) {
        final double WHOLE_TOLERANCE = 5e-3;
        final long rounded = Math.round(count);
        final boolean isWhole = Math.abs(count - rounded) < WHOLE_TOLERANCE && (rounded != 0 || count == 0);
        if (isWhole) return String.valueOf(rounded);
        if (count > 0 && count < 0.01) return trimTrailingZeros(String.format(Locale.ROOT, "%.5f", count));
        return String.format(Locale.ROOT, "%.2f", count);
    }

    public static String trimTrailingZeros(final String number) {
        if (number.indexOf('.') < 0) return number;
        return StringUtils.stripEnd(StringUtils.stripEnd(number, "0"), ".");
    }

    /**
     * Format a per-second amount. MUI2's {@code NumberFormat.findBestPrefix()} returns an SI prefix only from 10k, and
     * returns a milli prefix for a rate below 1.
     *
     * <pre>
     *     0.004    ->  0.004
     *     12.5     ->  12.50
     *     1200     ->  1.2k
     *     1.5e9    ->  1.5G
     * </pre>
     */
    public static String formatRate(final double rate) {
        final int thousands = countThousands(rate, 1000);
        if (thousands > 0) {
            final double scaled = rate / THOUSANDS[thousands];
            return String.format(Locale.ROOT, "%.1f%c", scaled, SI_SUFFIXES.charAt(thousands - 1));
        }
        if (rate >= 1) return String.format(Locale.ROOT, "%.2f", rate);
        return trimTrailingZeros(String.format(Locale.ROOT, "%.5f", rate));
    }

    /** Count the thousands to divide {@code rate} by, until the quotient is below {@code limit} or the suffixes end. */
    private static int countThousands(final double rate, final double limit) {
        int thousands = 0;
        while (thousands < SI_SUFFIXES.length() && rate >= limit * THOUSANDS[thousands]) thousands++;
        return thousands;
    }

    /**
     * Format a rate for the count of an 18 pixel slot. The text of a rate below 999.5E has four characters or fewer,
     * and doesn't have a unit.
     *
     * <pre>
     *     0.004  ->  <.01
     *     0.125  ->  .13
     *     12.5   ->  12.5
     *     125    ->  125
     *     1250   ->  1.3k
     *     12500  ->  13k
     * </pre>
     */
    public static String formatSlotRate(final double rate) {
        final double SMALLEST = 0.005;
        final double THREE_DIGITS = 999.5;
        if (rate <= 0) return "0";
        if (rate < SMALLEST) return "<.01";

        // `PortSlot.countScale()` returns a larger scale for three characters than for four
        if (rate < 1) return StringUtils.removeStart(trimTrailingZeros(String.format(Locale.ROOT, "%.2f", rate)), "0");
        if (rate < 100) return trimTrailingZeros(String.format(Locale.ROOT, "%.1f", rate));
        if (rate < THREE_DIGITS) return String.format(Locale.ROOT, "%.0f", rate);

        final int thousands = countThousands(rate, THREE_DIGITS);
        final double scaled = rate / THOUSANDS[thousands];
        final String digits = scaled < 9.95 ? trimTrailingZeros(String.format(Locale.ROOT, "%.1f", scaled))
            : String.format(Locale.ROOT, "%.0f", scaled);
        return digits + SI_SUFFIXES.charAt(thousands - 1);
    }

    /**
     * Format ticks as one duration. A duration under one second is in ticks.
     *
     * <pre>
     *     10        ->    10t
     *     40        ->     2s
     *     24000     ->    20m
     *     252000    ->   3.5h
     * </pre>
     */
    public static String formatDuration(final long ticks) {
        if (ticks <= 0) return formatDuration(ticks, RateUnit.SECONDS);
        if (ticks < Numerics.TICKS_PER_SECOND) return formatDuration(ticks, RateUnit.TICKS);

        final double seconds = ticks / (double) Numerics.TICKS_PER_SECOND;
        RateUnit chosen = RateUnit.SECONDS;
        for (final RateUnit unit : RateUnit.VALUES) {
            if (unit.isDurationUnit && seconds >= unit.secondsPerUnit) chosen = unit;
        }
        return formatDuration(ticks, chosen);
    }

    /**
     * Format ticks as a duration in {@code unit} with up to two decimals.
     *
     * <pre>
     *     40, SECONDS  ->  2s
     *     40, TICKS    ->  40t
     *     30, MINUTES  ->  0.03m
     * </pre>
     */
    public static String formatDuration(final long ticks, final RateUnit unit) {
        final double seconds = Math.max(0, ticks) / (double) Numerics.TICKS_PER_SECOND;
        final String amount = trimTrailingZeros(String.format(Locale.ROOT, "%.2f", seconds / unit.secondsPerUnit));
        return StatCollector.translateToLocalFormatted(unit.durationKey, amount);
    }

    public static String formatRate(final String amount, final RateUnit unit) {
        return StatCollector.translateToLocalFormatted(unit.amountKey, amount);
    }

    public static IKey multiple(final double count) {
        return NUMBER.lang("multiple", formatCount(count));
    }

    public static IKey ratio(final Object count, final Object maximum) {
        return NUMBER.lang("ratio", count, maximum);
    }

    public enum RateUnit {

        TICKS("tick", 1.0 / Numerics.TICKS_PER_SECOND, false),
        SECONDS("second", 1, true),
        MINUTES("minute", 60, true),
        HOURS("hour", 60 * 60, true),
        DAYS("day", 60 * 60 * 24, true);

        public static final RateUnit[] VALUES = values();

        public final String noun;
        public final String langKey;
        public final String suffixKey;
        public final String durationKey;
        public final String amountKey;
        public final double secondsPerUnit;
        public final boolean isDurationUnit;

        RateUnit(final String noun, final double secondsPerUnit, final boolean isDurationUnit) {
            this.noun = noun;
            this.langKey = "plannh.gui.rate." + noun;
            this.suffixKey = langKey + ".suffix";
            this.durationKey = langKey + ".duration";
            this.amountKey = langKey + ".amount";
            this.secondsPerUnit = secondsPerUnit;
            this.isDurationUnit = isDurationUnit;
        }

        /** Convert an amount per recipe cycle of {@code durationTicks} to an amount per this unit. */
        public double convertCycleAmount(final double perCycle, final int durationTicks) {
            final double cycleSeconds = durationTicks / (double) Numerics.TICKS_PER_SECOND;
            return perCycle / cycleSeconds * secondsPerUnit;
        }
    }
}
