package com.sbancuz.plannh.gui.node;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.drawable.GuiTextures;
import com.sbancuz.plannh.data.RecipeContext;
import com.sbancuz.plannh.data.effect.EffectResult;
import com.sbancuz.plannh.data.flowchart.CellPort;
import com.sbancuz.plannh.data.flowchart.Node;
import com.sbancuz.plannh.data.flowchart.Plan;
import com.sbancuz.plannh.data.flowchart.Port;
import com.sbancuz.plannh.data.flowchart.Summary;
import com.sbancuz.plannh.data.flowchart.Summary.PortDisplay;
import com.sbancuz.plannh.data.flowchart.balancer.Balancer;
import com.sbancuz.plannh.data.flowchart.balancer.PortRef;
import com.sbancuz.plannh.data.setting.RateTarget;
import com.sbancuz.plannh.gui.GuiHelper;
import com.sbancuz.plannh.gui.GuiHelper.RateUnit;
import com.sbancuz.plannh.gui.PlannhColors;
import com.sbancuz.plannh.gui.tooltips.TooltipTheme;
import com.sbancuz.plannh.mixins.GuiContainerManagerAccessor;

import codechicken.lib.vec.Rectangle4i;
import codechicken.nei.PositionedStack;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.item.ItemFluidDisplay;
import codechicken.nei.recipe.Badge;
import codechicken.nei.recipe.StackInfo;
import lombok.Getter;

/**
 * {@link PortSlot} draws the count and the chance badge of one port stack in the stack's NEI slot. When the port
 * display is {@link PortDisplay#RATE}, the count is the solved rate in the plan's unit. The rate of an output with a
 * rate target is coloured. When the port display is {@link PortDisplay#RECIPE}, or the port doesn't have a solved rate,
 * the count of a {@link CellPort} is the cells in one craft. For any other port, and for a stack that is a {@code Tank}
 * or smaller than an item, {@code PositionedStack.draw()} draws the recipe's count.
 */
public final class PortSlot {

    private static final int ITEM_SIZE = 16;
    private static final int NEI_SLOT_SIZE = 18;

    private final NodeWidget parent;
    private final PortWidget owner;
    private final PositionedStack stack;
    private final Rectangle4i badgeArea;
    private final int itemX;
    private final int itemY;
    private final boolean fitsRate;
    private final boolean isAdded;

    // what the slot was last built from, compared by identity
    private @Nullable Balancer.NodeBalance builtBalance;
    private @Nullable EffectResult builtEffect;
    private @Nullable PortDisplay builtDisplay;
    private @Nullable RateUnit builtUnit;
    private @Nullable ItemStack builtItem;

    private List<Badge> badges = List.of();
    private @Nullable String rateText;
    /** The mark of {@link #rateText}. {@code null} when {@link #rateText} doesn't have a colour. */
    @Getter
    private @Nullable TargetMark rateTarget;
    private float rateScale;
    private @Nullable ItemStack rateItem;

    public PortSlot(final NodeWidget parent, final PortWidget owner, final PositionedStack stack) {
        this.parent = parent;
        this.owner = owner;
        this.stack = stack;
        badgeArea = new Rectangle4i(stack.relx, stack.rely, stack.width, stack.height);
        final PortRef ref = owner.getRef();
        final RecipeContext context = parent.getData()
            .recipeContext();
        isAdded = context.isAdded(ref.input(), ref.portIndex());

        // `PositionedStack.draw()` centres the 16 pixel item in the stack's area
        itemX = stack.relx + (stack.width - ITEM_SIZE) / 2;
        itemY = stack.rely + (stack.height - ITEM_SIZE) / 2;

        // `PositionedStack.Tank.draw()` draws a fluid gauge in place of an item. The count doesn't fit on a smaller
        // stack
        fitsRate = !(stack instanceof PositionedStack.Tank) && stack.width >= ITEM_SIZE && stack.height >= ITEM_SIZE;
    }

    /** Rebuild the count and the badges when the solve, the effect, the display, the unit or the item changed. */
    public void refresh() {
        final Balancer.NodeBalance balance = parent.balance();
        final EffectResult effect = parent.effectSnapshot();
        final Summary summary = Plan.getInstance()
            .getSummary();
        final PortDisplay display = summary.getPortDisplay();
        final RateUnit unit = summary.getRateUnit();
        final boolean unchanged = balance == builtBalance && effect == builtEffect
            && display == builtDisplay
            && unit == builtUnit
            && stack.item == builtItem;
        if (unchanged) return;

        builtBalance = balance;
        builtEffect = effect;
        builtDisplay = display;
        builtUnit = unit;
        builtItem = stack.item;

        final String solvedRate = display == PortDisplay.RATE ? formatRate(balance, unit) : null;
        final String rate = solvedRate != null ? solvedRate : formatCellCount();
        rateScale = rate == null ? 1 : countScale(rate);
        rateTarget = rate == null ? null : markTarget(effect);
        final TooltipTheme theme = rateTarget == null ? null : rateTarget.getRole();
        rateText = theme == null ? rate : theme.prefix() + rate;
        rateItem = rate == null ? null : itemWithoutAmount(stack.item);
        badges = chanceBadges(effect);
    }

    public boolean draw() {
        // NEI's background doesn't have a slot under a port that `RecipeContext.withPicks()` added
        if (isAdded) GuiTextures.SLOT_ITEM.draw(stack.relx - 1, stack.rely - 1, NEI_SLOT_SIZE, NEI_SLOT_SIZE);
        if (rateText == null) stack.draw(0, 0);
        else {
            GuiContainerManager.drawItem(itemX, itemY, rateItem, false, "");
            GuiContainerManagerAccessor.plannh$drawBigStackSize(itemX, itemY, rateText, rateScale);
        }
        for (Badge badge : badges) {
            badge.draw(badgeArea);
        }
        return true;
    }

    private @Nullable String formatRate(@Nullable final Balancer.NodeBalance balance, final RateUnit unit) {
        if (!fitsRate || owner.getPortType() == PortWidget.PortType.CATALYST) return null;
        final double perCycle = owner.perCycle(balance);
        if (perCycle <= 0) return null;

        final String rate = GuiHelper.formatSlotRate(unit.convertCycleAmount(perCycle, balance.durationPerOp()));
        // NEI writes the amount of a fluid in liters: "144L"
        return StackInfo.isFluidDisplayItem(stack.item) ? rate + "L" : rate;
    }

    /**
     * Return the cells in one craft of a cell port, such as {@code "0.5"}. An item's stack size can't be a fraction.
     */
    private @Nullable String formatCellCount() {
        final Port<?> port = owner.getPort();
        if (!(fitsRate && port instanceof CellPort)) return null;
        return GuiHelper.formatSlotRate(port.getAmount() / (double) port.getAmountPerUnit());
    }

    /** NEI's dynamic font size for a count of this many characters. */
    public static float countScale(final String count) {
        final int length = count.length();
        if (length <= 2) return 1f;
        if (length == 3) return 0.8f;
        if (length == 4) return 0.6f;
        return 0.5f;
    }

    /**
     * {@code FluidDisplayRenderer} writes the recipe amount of a fluid on the bottom edge beside the rate. For a fluid,
     * return a copy with an amount of 0. The renderer skips an amount of 0.
     */
    private static ItemStack itemWithoutAmount(final ItemStack item) {
        if (!StackInfo.isFluidDisplayItem(item)) return item;
        final FluidStack fluid = StackInfo.getFluid(item);
        final ItemStack empty = fluid == null ? null : ItemFluidDisplay.createStack(fluid.getFluid(), 0);
        return empty == null ? item : empty;
    }

    /**
     * The mark of an output with a rate target, when {@link NodeWidget#isRateTargeted} is true. {@code null} on any
     * other port, or when {@link RateTarget#binding} returns {@code null}.
     */
    private @Nullable TargetMark markTarget(@Nullable final EffectResult effect) {
        final Node node = owner.getNode();
        final RateTarget rates = node.getMachineConfig()
            .getRates();
        final int index = owner.getIndex()
            .leftInt();
        if (!(parent.isRateTargeted() && !owner.isInput() && rates.rate(index) > 0 && effect != null)) return null;

        final RateTarget.Live binding = rates.binding(effect.quantities(false, node.getOutputs()));
        if (binding == null) return null;
        return binding.output() == index ? TargetMark.MET : TargetMark.OVERSHOT;
    }

    /**
     * Return the badges of {@code RecipeWidget.getBadges()} with the effective chance in place of the recipe's chance.
     * A chance the user set gets {@link PlannhColors#WARNING}.
     */
    private List<Badge> chanceBadges(@Nullable final EffectResult effect) {
        final Port<?> port = owner.getPort();
        final boolean input = owner.isInput();
        final int index = owner.getIndex()
            .leftInt();
        final Double override = owner.getNode()
            .getMachineConfig()
            .chanceOverride(input, index);
        final List<Badge> handlerBadges = stack.getBadges();

        // a handler's badges, such as GT's NC*, are about the recipe chance. Show them only while the user hasn't set a
        // chance
        if (override == null && handlerBadges != null) return handlerBadges;
        if (input && port.getAmount() <= 0) return List.of(Badge.notConsumed());
        if (override == null && input && port.getChance() == 0) return List.of(Badge.notConsumedParallel());

        final double chance = effect == null ? port.getChance() : effect.multiplier(input, index);
        if (override == null && chance == 1) return List.of();
        final Badge badge = input ? Badge.consumeChance((float) chance) : Badge.outputChance((float) chance);
        if (override != null) badge.setColor(PlannhColors.WARNING.getColor())
            .setShadow(true);
        return List.of(badge);
    }
}
