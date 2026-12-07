package com.sbancuz.plannh.gui.node;

import com.sbancuz.plannh.gui.tooltips.TooltipTheme;

import lombok.Getter;

/**
 * A number with a target, such as the rate of an output or the machine count of a node, gets a colour and a tooltip
 * line from {@link TargetMark}. A number without a target doesn't get a mark.
 */
public enum TargetMark {

    PENDING(TooltipTheme.VALUE, "plannh.gui.node.port.target.pending"),
    MET(TooltipTheme.GOOD, "plannh.gui.node.port.target.met"),
    OVERSHOT(TooltipTheme.CAUTION, "plannh.gui.node.port.target.overshot"),
    MISSED(TooltipTheme.CAUTION, "plannh.gui.node.port.target.missed");

    @Getter
    private final TooltipTheme role;
    @Getter
    private final String langKey;

    private TargetMark(final TooltipTheme role, final String langKey) {
        this.role = role;
        this.langKey = langKey;
    }
}
