package com.sbancuz.plannh.gui.node;

import com.sbancuz.plannh.gui.tooltips.TooltipTheme;

import lombok.Getter;

/**
 * A number with a target, such as the rate of an output or the machine count of a node, gets a colour and a tooltip
 * line from {@link TargetMark}. A number without a target doesn't get a mark.
 */
public enum TargetMark {

    PENDING(TooltipTheme.Role.IDENTITY, "plannh.gui.node.port.target.pending"),
    MET(TooltipTheme.Role.ACCENT, "plannh.gui.node.port.target.met"),
    OVERSHOT(TooltipTheme.Role.TUNABLE, "plannh.gui.node.port.target.overshot"),
    MISSED(TooltipTheme.Role.TUNABLE, "plannh.gui.node.port.target.missed");

    @Getter
    private final TooltipTheme.Role role;
    @Getter
    private final String langKey;

    private TargetMark(final TooltipTheme.Role role, final String langKey) {
        this.role = role;
        this.langKey = langKey;
    }
}
