package com.sbancuz.plannh.gui.edge;

/**
 * The look of the arrows. Lengths are in canvas pixels.
 *
 * @param width          the width of a line. The width includes the outline
 * @param outline        the width of the outline on each side of a line
 * @param cornerRadius   the radius of a corner
 * @param headLength     the length of an arrow head
 * @param headWidth      the width of the base of an arrow head
 * @param junctionRadius the radius of the dot where a net branches
 * @param coveredAlpha   the alpha of a part of an arrow that is drawn over a node. The alpha is from 0 to 1
 */
public record ArrowStyle(int width, int outline, int cornerRadius, int headLength, int headWidth, int junctionRadius,
    float coveredAlpha) {}
