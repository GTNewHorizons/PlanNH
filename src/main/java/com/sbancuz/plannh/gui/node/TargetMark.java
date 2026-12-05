package com.sbancuz.plannh.gui.node;

import com.sbancuz.plannh.data.setting.RateTarget;
import com.sbancuz.plannh.gui.tooltips.TooltipTheme;

import lombok.Getter;

/** The colour of a targeted rate and the tooltip line for the colour. */
public enum TargetMark {

    /** The target of {@link RateTarget#binding}. The output makes this rate at the solved machine count. */
    MET(TooltipTheme.Role.ACCENT, "plannh.gui.node.port.target.met"),
    /** The output overshoots this target. The machine count for another target of the machine is higher. */
    OVERSHOT(TooltipTheme.Role.TUNABLE, "plannh.gui.node.port.target.overshot");

    @Getter
    private final TooltipTheme.Role role;
    @Getter
    private final String langKey;

    TargetMark(final TooltipTheme.Role role, final String langKey) {
        this.role = role;
        this.langKey = langKey;
    }
}
