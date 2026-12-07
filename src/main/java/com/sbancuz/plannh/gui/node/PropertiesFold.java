package com.sbancuz.plannh.gui.node;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.utils.Alignment;
import com.sbancuz.plannh.data.effect.EffectResult;
import com.sbancuz.plannh.data.flowchart.Node;
import com.sbancuz.plannh.data.properties.RecipeProperty;
import com.sbancuz.plannh.data.properties.SummaryProperty;
import com.sbancuz.plannh.gui.GuiLayout;
import com.sbancuz.plannh.gui.common.FlowchartFlow;
import com.sbancuz.plannh.gui.common.FlowchartTextWidget;
import com.sbancuz.plannh.gui.theme.PlannhThemes;

/** {@code PropertiesFold} lists the recipe properties of a node, and rebuilds the rows on a graph edit. */
public class PropertiesFold extends NodeFold {

    private static final String LANG = "plannh.gui.node.properties.";
    private long lastVersion = Long.MIN_VALUE;

    public PropertiesFold(final NodeWidget node) {
        super(
            node,
            () -> node.getData()
                .isPropertiesOpen());
        name("node.fold.properties");
        onUpdateListener(w -> {
            final long version = node.getCanvas()
                .getGraph()
                .getVersion();
            if (version != lastVersion) {
                lastVersion = version;
                markStale();
            }
        }, true);
    }

    @Override
    protected void rebuild() {
        removeAll();

        final Node data = node.getData();
        final EffectResult effect = node.effectSnapshot();
        final Map<RecipeProperty<?>, Object> properties = effect == null ? data.getProperties()
            : data.displayProperties(effect);

        // Filter and sort the same snapshot used for the displayed values.
        final List<SummaryProperty<?>> visible = new ArrayList<>();
        for (final Map.Entry<RecipeProperty<?>, Object> entry : properties.entrySet()) {
            if (entry.getKey() instanceof SummaryProperty<?>prop && entry.getValue() instanceof Number number
                && number.doubleValue() != 0) visible.add(prop);
        }
        visible.sort(Comparator.comparing(PropertiesFold::name));

        for (final SummaryProperty<?> prop : visible) {
            final String name = name(prop);
            final double amount = ((Number) properties.get(prop)).doubleValue();

            child(
                FlowchartFlow.row(node)
                    .name("node.fold.properties.value")
                    .fullWidth()
                    .marginBottom(GuiLayout.GAP)
                    .coverChildrenHeight()
                    .childPadding(GuiLayout.TIGHT_GAP)
                    .mainAxisAlignment(Alignment.MainAxis.SPACE_BETWEEN)
                    .child(
                        FlowchartFlow.row(node)
                            .widthRel(LABEL_RATIO)
                            .crossAxisAlignment(Alignment.CrossAxis.START)
                            .coverChildrenHeight()
                            .childPadding(GuiLayout.TIGHT_GAP)
                            .child(new FlowchartTextWidget(IKey.str(name), node)))
                    .child(
                        new FlowchartTextWidget(IKey.str(prop.formatAmount(amount)), node)
                            // A property named per tick is energy, and the pack marks energy in its
                            // own colour wherever it turns up - the tooltip's rule, kept.
                            .widgetTheme(name.endsWith("/t") ? PlannhThemes.CARD_POWER : PlannhThemes.CARD_INFO)
                            .widthRel(1 - LABEL_RATIO)
                            .textAlign(Alignment.CenterRight)));
        }

        if (getChildren().isEmpty()) child(hint(LANG + "none_hint"));
        scheduleResize();
    }

    /** What a property calls itself. */
    private static <T> String name(final SummaryProperty<T> prop) {
        return prop.formatDisplayName(prop.getDefaultValue());
    }
}
