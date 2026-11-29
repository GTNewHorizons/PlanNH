package com.sbancuz.plannh.nei.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.sbancuz.plannh.gui.route.RouteSettings;

/** The default arrow settings of {@link ArrowsConfig}. */
public final class ArrowsConfigTest {

    @Test
    public void theDefaultSettingsAreTheSettingsTheRouterIsTestedWith() {
        assertEquals(RouteSettings.DEFAULT, ArrowsConfig.routeSettings());
    }

    @Test
    public void theDefaultHeadIsTheHeadTheRouterLeavesRoomFor() {
        assertEquals(
            RouteSettings.DEFAULT.headLength(),
            ArrowsConfig.style()
                .headLength());
    }

    @Test
    public void theDefaultRouteBudgetIsMedium() {
        assertEquals(ArrowsConfig.RouteBudget.MEDIUM, ArrowsConfig.routeBudget());
    }

    @Test
    public void eachRouteBudgetIsLongerThanTheOneBefore() {
        final ArrowsConfig.RouteBudget[] budgets = ArrowsConfig.RouteBudget.values();
        for (int k = 1; k < budgets.length; k++) {
            assertTrue(budgets[k].nanos > budgets[k - 1].nanos, budgets[k].toString());
        }
    }
}
