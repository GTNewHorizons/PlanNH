package com.sbancuz.plannh.gui.node;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.value.BoolValue;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.CycleButtonWidget;
import com.sbancuz.plannh.data.MachineConfig;
import com.sbancuz.plannh.data.MachineProfile;
import com.sbancuz.plannh.data.RecipeContext;
import com.sbancuz.plannh.data.flowchart.Node;
import com.sbancuz.plannh.data.setting.SettingDef;
import com.sbancuz.plannh.gui.GuiIcon;
import com.sbancuz.plannh.gui.GuiLayout;
import com.sbancuz.plannh.gui.LangScope;
import com.sbancuz.plannh.gui.common.FlowchartFlow;
import com.sbancuz.plannh.gui.common.FlowchartTextWidget;
import com.sbancuz.plannh.gui.common.ResetRow;
import com.sbancuz.plannh.gui.theme.PlannhThemes;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;
import com.sbancuz.plannh.gui.tooltips.TooltipTheme;

public class SettingsFold extends NodeFold {

    private static final LangScope SETTINGS = LangScope.ROOT.child("gui.node.settings");
    private static final LangScope OVERRIDES = SETTINGS.child("overrides");
    private final Node data;
    private boolean overridesOpen;
    private boolean overridesWereExplicit;
    private MachineConfig savedConfig;
    private MachineProfile savedProfile;
    private long savedVersion = Long.MIN_VALUE;

    public SettingsFold(final NodeWidget node) {
        super(
            node,
            () -> node.getData()
                .isSettingsOpen());
        name("node.fold.settings");

        data = node.getData();
        savedConfig = data.getMachineConfig();
        savedProfile = savedConfig.getProfile();

        onUpdateListener(w -> {
            final MachineConfig currentConfig = data.getMachineConfig();
            final MachineProfile currentProfile = currentConfig.getProfile();
            final long currentVersion = node.getCanvas()
                .getGraph()
                .getVersion();
            if (savedConfig != currentConfig || savedProfile != currentProfile || savedVersion != currentVersion) {
                savedConfig = currentConfig;
                savedProfile = currentProfile;
                savedVersion = currentVersion;
                markStale();
            }
        }, true);
    }

    @Override
    protected void rebuild() {
        removeAll();

        final MachineConfig cfg = data.getMachineConfig();
        final RecipeContext ctx = data.recipeContext();
        final List<SettingDef<?>> overrides = new ArrayList<>();
        final List<SettingDef<?>> edited = new ArrayList<>();
        final List<MachineProfile.Entry> visible = cfg.getProfile()
            .visibleEntries(cfg, ctx)
            .toList();
        for (final MachineProfile.Entry entry : visible) {
            final SettingDef<?> def = entry.def();
            if (entry.override()) overrides.add(def);
            else child(createSettingRow(cfg, ctx, def));
            edited.addAll(def.editedSettings());
        }

        if (!overrides.isEmpty()) addOverrides(cfg, ctx, overrides);
        if (edited.stream()
            .anyMatch(cfg::isExplicit)) child(resetButton(cfg, edited));

        scheduleResize();
    }

    /**
     * Return the row of {@code def}. The row has a marker while a setting of the row is explicit, the editor, and a
     * tooltip with the description and the reset rows.
     */
    private <T> IWidget createSettingRow(final MachineConfig cfg, final RecipeContext ctx, final SettingDef<T> def) {
        final IWidget editor = def.settingsWidget(cfg, ctx, change -> {
            commitEdit(change);
            markStale();
        });
        final List<? extends SettingDef<?>> edited = def.editedSettings();
        final String descriptionKey = "plannh.settings." + def.getKey() + ".desc";
        final BooleanSupplier explicit = () -> edited.stream()
            .anyMatch(cfg::isExplicit);
        final ResetRow row = new ResetRow(node, explicit, () -> {
            commitEdit(() -> edited.forEach(cfg::reset));
            markStale();
        });
        row.name(def.isFullWidthEditor() ? "settings.composite" : "settings.row")
            .fullWidth()
            .marginBottom(GuiLayout.GAP)
            .coverChildrenHeight()
            .childPadding(GuiLayout.TIGHT_GAP)
            .tooltipBuilder(TooltipBuilder.build(out -> {
                if (StatCollector.canTranslate(descriptionKey))
                    out.line(TooltipTheme.BODY.style(IKey.lang(descriptionKey)));
                out.resetHint(row.isExplicit());
            }))
            .tooltipAutoUpdate(true);

        if (row.isExplicit()) row.child(
            new FlowchartTextWidget(SETTINGS.lang("changed"), node).name("settings.row.changed")
                .widgetTheme(PlannhThemes.CARD_CHANGED));
        final String label = def.getEditorLabel();
        if (!def.isFullWidthEditor() || !label.isEmpty()) row.child(
            new FlowchartTextWidget(IKey.str(label), node).name("node.fold.settings.label")
                .expanded());
        return row.child(editor);
    }

    /**
     * Add the toggle of the override rows, and the rows below the toggle while the part is open. When an override
     * becomes explicit, this method opens the part. The player can fold the part again.
     */
    private void addOverrides(final MachineConfig cfg, final RecipeContext ctx, final List<SettingDef<?>> overrides) {
        final boolean explicit = overrides.stream()
            .anyMatch(cfg::isExplicit);
        if (explicit && !overridesWereExplicit) overridesOpen = true;
        overridesWereExplicit = explicit;

        final CycleButtonWidget toggle = new CycleButtonWidget().size(GuiLayout.SMALL_BUTTON)
            .name("settings.overrides.toggle")
            .stateCount(2)
            .stateOverlay(false, GuiIcon.FOLDED.asIcon())
            .stateOverlay(true, GuiIcon.UNFOLDED.asIcon())
            .value(new BoolValue.Dynamic(() -> overridesOpen, open -> {
                overridesOpen = open;
                markStale();
            }))
            .tooltipBuilder(TooltipBuilder.build(OVERRIDES, out -> {
                out.text("hint");
                out.hint(overridesOpen ? "hide_hint" : "show_hint");
            }));
        child(
            FlowchartFlow.row(node)
                .name("settings.overrides")
                .fullWidth()
                .coverChildrenHeight()
                .childPadding(GuiLayout.TIGHT_GAP)
                .child(toggle)
                .child(new FlowchartTextWidget(SETTINGS.lang("overrides"), node).widgetTheme(PlannhThemes.CARD_MUTED)));
        if (!overridesOpen) return;

        for (final SettingDef<?> def : overrides) {
            child(createSettingRow(cfg, ctx, def));
        }
    }

    /** Return the button for a reset of each setting of {@code edited}. The reset is one undo step. */
    private IWidget resetButton(final MachineConfig cfg, final List<SettingDef<?>> edited) {
        return new ButtonWidget<>().name("settings.reset")
            .widthRel(1f)
            .height(GuiLayout.SMALL_BUTTON)
            .overlay(SETTINGS.lang("reset"))
            .onMousePressed(clicked -> {
                if (clicked != 0) return false;
                commitEdit(() -> edited.forEach(cfg::reset));
                markStale();
                return true;
            })
            .tooltipBuilder(TooltipBuilder.build(SETTINGS, out -> out.text("reset.hint")));
    }
}
