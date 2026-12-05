package com.sbancuz.plannh.gui.node;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.GuiTextures;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.BoolValue;
import com.cleanroommc.modularui.value.EnumValue;
import com.cleanroommc.modularui.widgets.CycleButtonWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.sbancuz.plannh.PlanNH;
import com.sbancuz.plannh.api.PlanAPI;
import com.sbancuz.plannh.data.MachineConfig;
import com.sbancuz.plannh.data.effect.EffectResult;
import com.sbancuz.plannh.data.flowchart.Node;
import com.sbancuz.plannh.data.flowchart.balancer.BalanceMode;
import com.sbancuz.plannh.data.flowchart.balancer.Balancer;
import com.sbancuz.plannh.data.flowchart.balancer.Pin;
import com.sbancuz.plannh.data.setting.CopyCountTarget;
import com.sbancuz.plannh.gui.CanvasWidget;
import com.sbancuz.plannh.gui.GuiLayout;
import com.sbancuz.plannh.gui.PlannhColors;
import com.sbancuz.plannh.gui.common.CloseButtonWidget;
import com.sbancuz.plannh.gui.common.FlowchartFlow;
import com.sbancuz.plannh.gui.common.FlowchartWidget;
import com.sbancuz.plannh.gui.common.HeaderTextWidget;
import com.sbancuz.plannh.gui.common.SummaryFilterButton;
import com.sbancuz.plannh.gui.drawable.Brackets;
import com.sbancuz.plannh.gui.group.GroupAreaWidget;
import com.sbancuz.plannh.gui.theme.PlannhThemes;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;
import com.sbancuz.plannh.gui.tooltips.TooltipTheme;

import it.unimi.dsi.fastutil.ints.IntIntPair;

public class NodeWidget extends FlowchartWidget<NodeWidget, Node> {

    private static final String SETTINGS_LANG = "plannh.gui.node.settings";
    public static final String TARGET_LANG = "plannh.gui.node.target.button";
    private static final String TARGET_HINT_LANG = "plannh.gui.node.target.";
    private static final String PROPERTIES_LANG = "plannh.gui.node.properties";

    private final RecipeAreaWidget recipeAreaWidget;
    private final CycleButtonWidget settingsFold;
    private final CycleButtonWidget propertiesFold;
    private boolean lastSettingsOpen;
    private boolean lastPropertiesOpen;
    private long effectVersion = Long.MIN_VALUE;
    private EffectResult effect;

    private static final UITexture bg = UITexture.builder()
        .location("nei:textures/gui/recipebg.png")
        .imageSize(256, 256)
        .subAreaXYWH(4, 4, 176, 166)
        .adaptable(3)
        .build();

    /** The card of {@code data}: the header, the recipe area, the fold toggles and the folds. */
    public NodeWidget(CanvasWidget canvas, Node data) {
        super(canvas, data);
        canvas.getNodeWidgets()
            .put(data.getId(), this);

        coverChildren();
        background(bg);
        padding(5);
        name("node");

        recipeAreaWidget = new RecipeAreaWidget(this);
        Flow mainColumn = FlowchartFlow.col(this)
            .name("node.column")
            .coverChildrenHeight()
            .width(recipeAreaWidget.getRecipeWidth())
            .collapseDisabledChild()
            .childPadding(GuiLayout.GAP);

        Flow topRow = FlowchartFlow.row(this)
            .name("node.header")
            .coverChildrenHeight()
            .childPadding(GuiLayout.TIGHT_GAP)
            .padding(2, 1)
            .fullWidth()
            .background(
                new Rectangle().color(PlannhColors.titleColor(data.getMachineName())),
                new DynamicDrawable(
                    () -> getParent() instanceof GroupAreaWidget group ? new Brackets(
                        group.getFlowchartParent()
                            .getData()
                            .getColor())
                        : IDrawable.EMPTY))
            .mainAxisAlignment(Alignment.MainAxis.SPACE_BETWEEN);

        topRow.child(new HeaderTextWidget(this).widgetTheme(PlannhThemes.CARD_FIELD));

        topRow.child(
            FlowchartFlow.row(this)
                .name("node.header.buttons")
                .coverChildren()
                .childPadding(GuiLayout.TIGHT_GAP)
                .child(new CloseButtonWidget(this)));
        mainColumn.child(topRow);
        mainColumn.child(recipeAreaWidget);

        if (data.isAvailable()) {
            propertiesFold = fold(GuiTextures.FILE, PROPERTIES_LANG, data::isPropertiesOpen, data::setPropertiesOpen);
            settingsFold = fold(GuiTextures.GEAR, SETTINGS_LANG, data::isSettingsOpen, data::setSettingsOpen);

            // What this machine is, on the left as the folds that decide what else it says, and on the
            // right the profile it is being read as - which is what the settings fold below is a list of.
            Flow optionRow = FlowchartFlow.row(this)
                .name("node.options")
                .fullWidth()
                .coverChildrenHeight()
                .childPadding(GuiLayout.ICON_GAP);

            optionRow.child(
                FlowchartFlow.row(this)
                    .name("node.options.folds")
                    .coverChildren()
                    .childPadding(GuiLayout.ICON_GAP)
                    .crossAxisAlignment(Alignment.CrossAxis.CENTER)
                    .collapseDisabledChild()
                    .child(propertiesFold)
                    .child(targetSelector())
                    .child(settingsFold)
                    .child(new SummaryFilterButton(this).size(GuiLayout.SMALL_BUTTON)))
                .child(new ThroughputInfoWidget(this))
                .child(new ExtractorWidget(this));
            mainColumn.child(optionRow);
            mainColumn.child(
                new ConfigurationAreaWidget().child(new PropertiesFold(this))
                    .child(new SettingsFold(this)));
        } else {
            propertiesFold = null;
            settingsFold = null;
            if (!data.getAvailableProfiles()
                .isEmpty())
                mainColumn.child(
                    FlowchartFlow.row(this)
                        .fullWidth()
                        .coverChildrenHeight()
                        .mainAxisAlignment(Alignment.MainAxis.END)
                        .child(new ExtractorWidget(this)));
        }
        child(mainColumn);
    }

    private CycleButtonWidget fold(final UITexture icon, final String langKey, final BooleanSupplier open,
        final Consumer<Boolean> set) {
        return new CycleButtonWidget().size(GuiLayout.SMALL_BUTTON)
            .name("fold.toggle")
            .stateCount(2)
            .stateOverlay(true, icon.asIcon())
            .stateOverlay(
                false,
                new DynamicDrawable(
                    () -> icon.withColorOverride(PlannhColors.CARD_TEXT.getColor())
                        .asIcon()))
            .value(new BoolValue.Dynamic(open, set::accept))
            .tooltipBuilder(
                tooltip -> TooltipBuilder.create(tooltip)
                    .langRows(langKey, langKey + (open.getAsBoolean() ? ".hide_hint" : ".show_hint"))
                    .flush());
    }

    /**
     * Return the cycle button for the target of the machine. The player types a {@link Pin#FIXED_COPIES} count in the
     * {@link CopiesPanel} of the {@link ExtractorWidget}, and a {@link Pin#TARGET_RATE} rate in the port popup of an
     * output.
     */
    private CycleButtonWidget targetSelector() {
        final IDrawable none = new DynamicDrawable(
            () -> GuiTextures.GRAPH.withColorOverride(PlannhColors.CARD_TEXT.getColor())
                .asIcon());
        final EnumValue.Dynamic<Pin> held = new EnumValue.Dynamic<>(
            Pin.class,
            () -> data.getMachineConfig()
                .getTargetKind(),
            this::selectTarget);

        return new CycleButtonWidget().size(GuiLayout.SMALL_BUTTON)
            .name("target.selector")
            .value(held)
            .stateOverlay(Pin.NONE, none)
            .stateOverlay(Pin.FIXED_COPIES, GuiTextures.LOCKED.asIcon())
            .stateOverlay(Pin.TARGET_RATE, GuiTextures.GRAPH.asIcon())
            .tooltipBuilder(this::writeTargetTooltip)
            .tooltipAutoUpdate(true);
    }

    /**
     * Step the target of the machine one pin toward {@code clicked}, past the pins that the player can't pick in
     * {@link #balanceMode}.
     */
    private void selectTarget(final Pin clicked) {
        final MachineConfig config = data.getMachineConfig();
        final Pin held = config.getTargetKind();
        final List<Pin> pickable = pickablePins();

        // `CycleButtonWidget` moves one constant forward on a left click and one constant back on a right click
        final boolean forward = Math.floorMod(clicked.ordinal() - held.ordinal(), Pin.VALUES.length) == 1;
        final int from = pickable.indexOf(held);
        final Pin next = pickable.get(Math.floorMod(from + (forward ? 1 : -1), pickable.size()));
        if (next != held) commitEdit(() -> config.setTargetKind(next));
    }

    /** Return the pins of {@link #balanceMode} that have a widget. The list follows the order of {@link Pin}. */
    private List<Pin> pickablePins() {
        final Set<Pin> honoured = balanceMode().pins();
        final List<Pin> pickable = new ArrayList<>();
        for (final Pin pin : Pin.VALUES) {
            if (pin.hasWidget && honoured.contains(pin)) pickable.add(pin);
        }
        return pickable;
    }

    private void writeTargetTooltip(final RichTooltip tooltip) {
        final TooltipBuilder out = TooltipBuilder.create(tooltip)
            .row(
                IKey.lang(TARGET_LANG)
                    .style(TooltipTheme.Role.LABEL.code()));
        final List<Pin> pickable = pickablePins();
        if (pickable.size() <= 1) {
            out.langRow(TARGET_HINT_LANG + "unsupported", balanceMode().displayName())
                .flush();
            return;
        }

        final Pin held = data.getMachineConfig()
            .getTargetKind();
        for (final Pin pin : pickable) {
            out.marker(held == pin ? ">" : " ", StatCollector.translateToLocal(pin.key()), held == pin);
        }

        final String hint = switch (held) {
            case NONE -> "none_hint";
            case FIXED_COPIES -> "copies_hint";
            case TARGET_RATE -> "rates.hint";
            case EXTENT -> "extent";
        };
        out.separator()
            .langRow(TARGET_HINT_LANG + hint)
            .separator()
            .row(
                IKey.lang("plannh.gui.toolbar.balance.cycle")
                    .style(TooltipTheme.Role.TUNABLE.code()))
            .flush();
    }

    /** Records an edit to this node's machine, so undo can take it back and the chart is re-solved. */
    public void commitEdit(final Runnable change) {
        try {
            PlanAPI.recordEdit(canvas.getGraph(), change);
            canvas.getGraph()
                .bumpVersion();
            PlanAPI.save();
        } catch (final Exception | LinkageError failure) {
            PlanNH.LOG.error("Failed to edit recipe for " + data.getMachineName(), failure);
            PlanAPI.showMessage("plannh.error.recipe_edit", data.getMachineName());
        }
    }

    @Override
    public void onUpdate() {
        super.onUpdate();

        final boolean settings = data.isSettingsOpen();
        if (settings != lastSettingsOpen) {
            lastSettingsOpen = settings;
            if (settingsFold != null) settingsFold.markTooltipDirty();
        }

        final boolean properties = data.isPropertiesOpen();
        if (properties != lastPropertiesOpen) {
            lastPropertiesOpen = properties;
            if (propertiesFold != null) propertiesFold.markTooltipDirty();
        }
    }

    @Override
    public boolean isObstacle() {
        return true;
    }

    @Override
    protected SortedMap<UUID, Node> getDefaultContainer() {
        return canvas.getGraph()
            .getNodes();
    }

    @Override
    public void removeFromGraph() {
        super.removeFromGraph();
        // The graph's own removal, not just the widget's: it also takes this node's edges with it.
        canvas.getGraph()
            .removeNode(data.getId());
        canvas.getNodeWidgets()
            .remove(data.getId());
    }

    public Map<IntIntPair, PortWidget> getPortWidgets(boolean isInput) {
        return recipeAreaWidget.getPortWidgets(isInput);
    }

    public PortWidget getPortWidget(IntIntPair index, boolean isInput) {
        return getPortWidgets(isInput).get(index);
    }

    /** How the chart's last solve treated this machine, or null while it has never been solved. */
    public Balancer.NodeBalance balance() {
        return canvas.getGraph()
            .balance()
            .nodeBalances()
            .get(data.getId());
    }

    /** Port state and tooltip rows share one evaluation for the current graph revision. */
    public @Nullable EffectResult effectSnapshot() {
        if (!data.isAvailable()) return null;
        final long version = canvas.getGraph()
            .getVersion();
        if (effectVersion != version) {
            effectVersion = version;
            try {
                effect = data.computeEffect();
            } catch (RuntimeException | LinkageError failure) {
                effect = null;
                PlanNH.LOG.warn("Could not evaluate machine effect for {}", data.getMachineName(), failure);
            }
        }
        return effect;
    }

    /** The mode the whole chart is being solved in, which is what decides which pins exist at all. */
    public BalanceMode balanceMode() {
        return canvas.getGraph()
            .getBalanceMode();
    }

    /**
     * Whether this machine's rate targets are in force: Rate is the selected target, and the pins of
     * {@link #balanceMode} have {@link Pin#TARGET_RATE}.
     */
    public boolean isRateTargeted() {
        final Pin targetKind = data.getMachineConfig()
            .getTargetKind();
        return targetKind == Pin.TARGET_RATE && balanceMode().pins()
            .contains(Pin.TARGET_RATE);
    }

    /** Whether Copies is the selected target, and the pins of {@link #balanceMode} have {@link Pin#FIXED_COPIES}. */
    public boolean isCopiesTargeted() {
        return data.getMachineConfig()
            .isCopiesTargeted()
            && balanceMode().pins()
                .contains(Pin.FIXED_COPIES);
    }

    public void editCopies(final int copies) {
        final CopyCountTarget target = data.getMachineConfig()
            .getCopies();
        commitEdit(() -> target.setCopies(copies));
    }
}
