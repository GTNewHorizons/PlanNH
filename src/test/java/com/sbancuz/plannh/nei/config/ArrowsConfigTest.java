package com.sbancuz.plannh.nei.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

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

}
