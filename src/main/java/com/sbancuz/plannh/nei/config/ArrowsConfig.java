package com.sbancuz.plannh.nei.config;

import java.util.List;
import java.util.concurrent.TimeUnit;

import com.sbancuz.plannh.gui.edge.ArrowStyle;
import com.sbancuz.plannh.gui.route.RouteSettings;

import codechicken.nei.NEIClientConfig;
import codechicken.nei.api.API;

/** NEI settings for the look of the arrows and the room the router leaves around them. */
public final class ArrowsConfig {

    private static final float PERCENT = 100f;
    private static final String ROUTE_BUDGET_KEY = "plannh.arrows.route_budget";
    private static final List<RouteBudget> ROUTE_BUDGETS = List.of(RouteBudget.values());

    private ArrowsConfig() {}

    public static void register() {
        for (final Setting setting : Setting.values()) {
            NEIClientConfig.global.config.getTag(setting.key)
                .setDefaultValue(Integer.toString(setting.defaultValue));
            API.addOption(new ConfigOptions.IntegerField(setting.key, setting.min, setting.max));
        }

        // NEI saves the index of the chosen preset. Keep the order of `RouteBudget`, or NEI loads another preset for a
        // saved choice
        NEIClientConfig.global.config.getTag(ROUTE_BUDGET_KEY)
            .setDefaultValue(Integer.toString(RouteBudget.MEDIUM.ordinal()));
        API.addOption(new ConfigOptions.Cycled(ROUTE_BUDGET_KEY, ROUTE_BUDGETS.size()));
    }

    public static RouteBudget routeBudget() {
        final int index = NEISettings.setting(ROUTE_BUDGET_KEY)
            .getIntValue(RouteBudget.MEDIUM.ordinal());
        return ROUTE_BUDGETS.get(Math.clamp(index, 0, ROUTE_BUDGETS.size() - 1));
    }

    public static ArrowStyle style() {
        return new ArrowStyle(
            Setting.WIDTH.read(),
            Setting.OUTLINE.read(),
            Setting.CORNER_RADIUS.read(),
            Setting.HEAD_LENGTH.read(),
            Setting.HEAD_WIDTH.read(),
            Setting.JUNCTION_RADIUS.read(),
            Setting.COVERED_OPACITY.read() / PERCENT);
    }

    /**
     * @return the settings of the router. A tight route is half the width of a line and one pixel from the nodes, so
     *         the line doesn't cover a node
     */
    public static RouteSettings routeSettings() {
        final RouteSettings defaults = RouteSettings.DEFAULT;
        final int tightClearance = Setting.WIDTH.read() / 2 + 1;
        return new RouteSettings(
            Setting.CLEARANCE.read(),
            Setting.STUB_LENGTH.read(),
            defaults.turnPenalty(),
            defaults.hugPenalty(),
            Setting.LANE_SPACING.read(),
            Setting.HEAD_LENGTH.read(),
            tightClearance);
    }

    /** The routing time per frame on the client thread. The nets left over are routed in a background job. */
    public enum RouteBudget {

        LOWEST(1),
        LOW(2),
        MEDIUM(3),
        HIGH(5),
        HIGHEST(8);

        public final long nanos;

        RouteBudget(final int millis) {
            this.nanos = TimeUnit.MILLISECONDS.toNanos(millis);
        }
    }

    /** One integer setting, with the range the setting is clamped to. */
    private enum Setting {

        WIDTH("plannh.arrows.width", 4, 2, 8),
        OUTLINE("plannh.arrows.outline", 1, 0, 2),
        CORNER_RADIUS("plannh.arrows.corner_radius", 4, 0, 12),
        HEAD_LENGTH("plannh.arrows.head_length", 7, 3, 16),
        HEAD_WIDTH("plannh.arrows.head_width", 8, 4, 20),
        JUNCTION_RADIUS("plannh.arrows.junction_radius", 3, 2, 8),
        COVERED_OPACITY("plannh.arrows.covered_opacity", 45, 10, 100),
        CLEARANCE("plannh.arrows.clearance", 8, 4, 24),
        STUB_LENGTH("plannh.arrows.stub_length", 14, 4, 40),
        LANE_SPACING("plannh.arrows.lane_spacing", 6, 2, 16);

        private final String key;
        private final int defaultValue;
        private final int min;
        private final int max;

        Setting(final String key, final int defaultValue, final int min, final int max) {
            this.key = key;
            this.defaultValue = defaultValue;
            this.min = min;
            this.max = max;
        }

        private int read() {
            final int value = NEISettings.setting(key)
                .getIntValue(defaultValue);
            return Math.clamp(value, min, max);
        }
    }
}
