package com.sbancuz.plannh.gui.tooltips;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.MCHelper;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.sbancuz.plannh.Compat;
import com.sbancuz.plannh.gui.GuiHelper;
import com.sbancuz.plannh.gui.GuiHelper.RateUnit;
import com.sbancuz.plannh.gui.LangScope;
import com.slprime.chromatictooltips.api.TooltipLines;
import com.slprime.chromatictooltipscompat.CompatConfig;

import cpw.mods.fml.common.Loader;

/**
 * Writes the lines of a tooltip. {@link #build} returns the tooltip of a widget:
 *
 * <pre>
 * .tooltipBuilder(TooltipBuilder.build(PORT, out -> out.title("title").hint("configure_hint")))
 * </pre>
 *
 * A {@code String} argument for a line, a label, or a group header is the last part of a lang key. The
 * {@link LangScope} of the builder has the prefix of the key. An {@link IKey} argument is text that is ready to show,
 * and a value is display text. {@link TooltipTheme} has the colour of each kind of text.
 */
public final class TooltipBuilder {

    private static final String INDENT = "   ";

    // each level of indent narrows the text of a row
    private static final int MAX_INDENT = 4;

    private static final String COLON = ": ";
    private static final String LIST_SEPARATOR = ", ";
    private static final String MARK = "> ";
    private static final String NO_MARK = "  ";

    private static final LangScope TOOLTIP = LangScope.ROOT.child("gui.tooltip");
    private static final LangScope SETTINGS = LangScope.ROOT.child("settings");

    // When the MUI2 compat of ChromaticTooltipsCompat is on, `RichTooltipMixin` passes each line of a `RichTooltip` to
    // `TooltipHandler` of ChromaticTooltips, and `DividerConverter` turns a divider line into a divider component
    private static final boolean CHROMATIC = Loader.isModLoaded(Compat.IDs.CHROMATICTOOLTIPSCOMPAT)
        && CompatConfig.modularUI2Enabled;

    // `DividerConverter` matches a colour code, then three dashes or more
    private static final String CHROMATIC_DIVIDER = TooltipTheme.DIVIDER.prefix() + "---";
    // `ModifierConverter` matches a modifier marker such as `§!shift` only as the whole line
    private static final String MODIFIER_PREFIX = "§!";
    // the colour code before the rarity colour keeps the rarity colour of the name
    private static final String TITLE_PREFIX = EnumChatFormatting.WHITE.toString();
    // matches:
    // `§r§r§7Rate`, the §r codes before the first colour code of a line
    private static final Pattern LEADING_RESET = Pattern.compile("^(?:§r)+");

    private LangScope scope;
    private final List<Consumer<RichTooltip>> rows = new ArrayList<>();
    private final Set<Modifier> markedKeys = EnumSet.noneOf(Modifier.class);
    private int indent;

    private TooltipBuilder(final LangScope scope) {
        this.scope = scope;
    }

    public static Consumer<RichTooltip> build(final Consumer<TooltipBuilder> body) {
        return build(LangScope.ROOT, body);
    }

    public static Consumer<RichTooltip> build(final LangScope scope, final Consumer<TooltipBuilder> body) {
        return tooltip -> {
            final TooltipBuilder out = new TooltipBuilder(scope);
            body.accept(out);
            for (final Consumer<RichTooltip> row : out.rows) row.accept(tooltip);
        };
    }

    /** Write the rows of {@code body}. The names that {@code body} passes are under {@code scope}. */
    public TooltipBuilder scoped(final LangScope scope, final Consumer<TooltipBuilder> body) {
        final LangScope outer = this.scope;
        this.scope = scope;
        body.accept(this);
        this.scope = outer;
        return this;
    }

    /**
     * Write the lines of the tooltip of {@code stack}. The first line is the name of the stack. When CHROMATIC is true,
     * the name is the title of the header, and the badge of a modifier marker goes on the line under the title, as in
     * the tooltip of an item in NEI.
     */
    public TooltipBuilder item(final ItemStack stack) {
        if (!CHROMATIC) {
            rows.add(tooltip -> tooltip.addFromItem(stack));
            return this;
        }

        rows.add(tooltip -> {
            final List<String> lines = MCHelper.getItemToolTip(stack);

            // `RichTooltipMixin` takes the first line as the title only when the line starts with §f and the second
            // line is text. Else it adds an empty title, and the modifier badge goes above the name. The header
            // already has a gap under it, so the name doesn't need a spacer
            final String name = lines.get(0);
            tooltip.addLine(name.startsWith(TITLE_PREFIX) ? name : TITLE_PREFIX + name);

            // `MCHelper.getItemToolTip()` wraps each line after the name in §7 and, in a GUI of NEI, §r. The marker of
            // an item such as a Forestry frame matches only without them
            for (final String line : lines.subList(1, lines.size())) {
                final String bare = EnumChatFormatting.getTextWithoutFormattingCodes(line);
                tooltip.addLine(bare.startsWith(MODIFIER_PREFIX) ? bare : line);
            }
        });
        return this;
    }

    public TooltipBuilder title(final String name, final Object... args) {
        return title(scope.lang(name, args));
    }

    public TooltipBuilder title(final IKey text) {
        return add(TooltipTheme.NAME.style(text));
    }

    /** One line of text for each name. */
    public TooltipBuilder texts(final String... names) {
        for (final String name : names) text(name);
        return this;
    }

    public TooltipBuilder text(final String name, final Object... args) {
        return line(TooltipTheme.BODY, scope.lang(name, args));
    }

    public TooltipBuilder hint(final String name, final Object... args) {
        return line(TooltipTheme.HINT, scope.lang(name, args));
    }

    /** Write {@code text} at the current indent. */
    public TooltipBuilder line(final IKey text) {
        if (indent == 0) return add(text);
        return add(IKey.comp(IKey.str(INDENT.repeat(indent)), text));
    }

    // matches:
    // `\n`, the two characters of a lang entry
    // a line break
    private static final Pattern LINE_BREAK = Pattern.compile("\\\\n|\\R");

    /** Write each line of {@code text} at the current indent. Each {@code \n} of a lang entry starts a line. */
    public TooltipBuilder line(final TooltipTheme role, final IKey text) {
        // In one `IKey`, the text after a line break doesn't have the colour of `role` or the indent.
        // `LangKey.getFormatted()` doesn't break a line at the `\n` of an entry with arguments.
        for (final String part : LINE_BREAK.split(text.get())) line(role.style(part));
        return this;
    }

    /** Write an {@link #entry} one level further in than the current indent. */
    public TooltipBuilder detail(final IKey label, final TooltipTheme role, final String value) {
        indent();
        entry(label, role, value);
        return outdent();
    }

    public TooltipBuilder indent() {
        indent = Math.min(MAX_INDENT, indent + 1);
        return this;
    }

    public TooltipBuilder outdent() {
        indent = Math.max(0, indent - 1);
        return this;
    }

    public TooltipBuilder entry(final String name, final TooltipTheme role, final String value) {
        return entry(scope.lang(name), role, IKey.str(value));
    }

    public TooltipBuilder entry(final String name, final TooltipTheme role, final IKey value) {
        return entry(scope.lang(name), role, value);
    }

    public TooltipBuilder entry(final IKey label, final TooltipTheme role, final String value) {
        return entry(label, role, IKey.str(value));
    }

    public TooltipBuilder entry(final IKey label, final TooltipTheme role, final IKey value) {
        return line(IKey.comp(TooltipTheme.BODY.style(label), TooltipTheme.BODY.style(COLON), role.style(value)));
    }

    /** Write a label without a value, for a setting that is on. {@code flag()} skips a blank label. */
    public TooltipBuilder flag(final IKey label) {
        if (label.get()
            .isBlank()) return this;
        return line(TooltipTheme.BODY.style(label));
    }

    /** A row of a list of choices. The mark and the colour tell the choice in use from the others. */
    public TooltipBuilder marker(final IKey label, final boolean selected) {
        final TooltipTheme role = selected ? TooltipTheme.SELECTED : TooltipTheme.MUTED;
        return line(role.style(IKey.comp(IKey.str(selected ? MARK : NO_MARK), label)));
    }

    /**
     * Write a duration in {@code unit} and in ticks. When {@code allUnits} is true, write the duration in each unit of
     * {@link RateUnit#VALUES} that is a duration, then in ticks.
     */
    public TooltipBuilder duration(final IKey label, final int ticks, final RateUnit unit, final boolean allUnits) {
        final String inTicks = GuiHelper.formatDuration(ticks, RateUnit.TICKS);
        if (!allUnits) {
            final String inUnit = GuiHelper.formatDuration(ticks, unit);
            if (!unit.isDurationUnit) return entry(label, TooltipTheme.TIME, inUnit);
            return entry(label, TooltipTheme.TIME, TOOLTIP.lang("duration", inUnit, inTicks));
        }

        final List<String> each = new ArrayList<>();
        for (final RateUnit duration : RateUnit.VALUES) {
            if (duration.isDurationUnit) each.add(GuiHelper.formatDuration(ticks, duration));
        }
        each.add(inTicks);
        return entry(label, TooltipTheme.TIME, String.join(LIST_SEPARATOR, each));
    }

    /** Write a group with the rate in each unit of {@link RateUnit#VALUES} while shift is down. */
    public TooltipBuilder ratesInEveryUnit(final Function<RateUnit, String> rateIn) {
        return detailWhileDown(
            Modifier.SHIFT,
            detail -> detail.group(
                TOOLTIP.lang("per_unit"),
                rows -> {
                    for (final RateUnit unit : RateUnit.VALUES) rows.value(TooltipTheme.RATE, rateIn.apply(unit));
                }));
    }

    /**
     * Write the rows of {@code detail} while {@code key} is down. When CHROMATIC is true, write the marker of
     * {@code key}, and ChromaticTooltips puts the badge of the key in the header. Else write the hint of the key while
     * the key is up. The marker and the hint of a key are in the tooltip once.
     */
    public TooltipBuilder detailWhileDown(final Modifier key, final Consumer<TooltipBuilder> detail) {
        final boolean isDown = switch (key) {
            case SHIFT -> Interactable.hasShiftDown();
            case CTRL -> Interactable.hasControlDown();
            case ALT -> Interactable.hasAltDown();
        };
        final boolean isFirst = markedKeys.add(key);
        if (CHROMATIC && isFirst) rows.add(tooltip -> tooltip.addLine(key.marker));
        if (isDown) detail.accept(this);
        else if (!CHROMATIC && isFirst) line(TooltipTheme.HINT, TOOLTIP.lang(key.hintKey));
        return this;
    }

    public TooltipBuilder value(final TooltipTheme role, final String value) {
        return line(role.style(value));
    }

    public TooltipBuilder group(final String name, final Consumer<TooltipBuilder> body) {
        return group(scope.lang(name), body);
    }

    /**
     * Write a divider, the header, and the rows of {@code body}. The rows are one level in. When {@code body} doesn't
     * write a row, don't write the divider or the header. ChromaticTooltips centres the text of a divider with text, so
     * the header is a separate line at the left edge.
     */
    public TooltipBuilder group(final IKey header, final Consumer<TooltipBuilder> body) {
        final TooltipBuilder nested = new TooltipBuilder(scope);
        nested.indent = Math.min(MAX_INDENT, indent + 1);
        body.accept(nested);
        if (nested.rows.isEmpty()) return this;

        separator().line(TooltipTheme.NAME.style(header));
        rows.addAll(nested.rows);
        return this;
    }

    /** The divider between two groups, as wide as the tooltip. */
    public TooltipBuilder separator() {
        if (CHROMATIC) return add(IKey.str(CHROMATIC_DIVIDER));
        rows.add(tooltip -> tooltip.addLine(TooltipRule.INSTANCE));
        return this;
    }

    /** Write whether the user set the value. When the user set the value, write the hint for the middle-click reset. */
    public TooltipBuilder resetHint(final boolean explicit) {
        line(TooltipTheme.BODY.style(SETTINGS.lang(explicit ? "choice_manual" : "choice_auto")));
        if (explicit) line(TooltipTheme.HINT, SETTINGS.lang("middle_reset_hint"));
        return this;
    }

    public boolean isEmpty() {
        return rows.isEmpty();
    }

    private TooltipBuilder add(final IKey text) {
        if (!CHROMATIC) {
            rows.add(tooltip -> tooltip.addLine(text));
            return this;
        }

        // MUI2 starts the text of a styled key with §r. `applyBaseColorIfAbsent()` of ChromaticTooltips then puts §f
        // before the line, and `RichTooltipMixin` takes the first line as the title only when the second line
        // doesn't start with §f
        rows.add(tooltip -> {
            final Matcher reset = LEADING_RESET.matcher(text.getFormatted());
            tooltip.addLine(reset.replaceFirst(""));
        });
        return this;
    }

    public enum Modifier {

        SHIFT(TooltipLines.SHIFT_MODIFIER, "shift_hint"),
        CTRL(TooltipLines.CTRL_MODIFIER, "ctrl_hint"),
        ALT(TooltipLines.ALT_MODIFIER, "alt_hint");

        private final String marker;
        private final String hintKey;

        Modifier(final String marker, final String hintKey) {
            this.marker = marker;
            this.hintKey = hintKey;
        }
    }
}
