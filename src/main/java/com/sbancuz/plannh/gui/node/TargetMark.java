package com.sbancuz.plannh.gui.node;

import com.sbancuz.plannh.data.setting.RateTarget;
import com.sbancuz.plannh.gui.tooltips.TooltipTheme;

import lombok.Getter;

/**
 * A number with a target, such as the rate of an output or the machine count of a node, gets a colour and a tooltip
 * line from {@link TargetMark}. A number without a target doesn't get a mark.
 */
public enum TargetMark {

    /** The solve of the last edit is running. The number is the target. */
    PENDING(TooltipTheme.Role.IDENTITY, "plannh.gui.node.port.target.pending"),
    /** The solved number is the target. A rate is the target of {@link RateTarget#binding}. */
    MET(TooltipTheme.Role.ACCENT, "plannh.gui.node.port.target.met"),
    /** The output overshoots this target. The machine count for another target of the machine is higher. */
    OVERSHOT(TooltipTheme.Role.TUNABLE, "plannh.gui.node.port.target.overshot"),
    /** The solved number differs from the target. The number is the solved number. */
    MISSED(TooltipTheme.Role.TUNABLE, "plannh.gui.node.port.target.missed");

    @Getter
    private final TooltipTheme.Role role;
    @Getter
    private final String langKey;

    TargetMark(final TooltipTheme.Role role, final String langKey) {
        this.role = role;
        this.langKey = langKey;
    }
}
