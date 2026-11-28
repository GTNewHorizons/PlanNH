package com.sbancuz.plannh.gui.edge;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.screen.viewport.GuiContext;
import com.cleanroommc.modularui.theme.WidgetTheme;
import com.cleanroommc.modularui.utils.Color;
import com.cleanroommc.modularui.utils.Platform;

/**
 * {@code QuarterRing} draws a quarter of a ring for a rounded corner of an arrow. The centre of the ring is the corner
 * of the drawn area toward ({@code towardX}, {@code towardY}), and the ring arcs around the opposite corner.
 */
public final class QuarterRing implements IDrawable {

    private static final int SEGMENTS = 6;

    private final int towardX;
    private final int towardY;
    private final float innerRadius;
    private final float outerRadius;
    private int color = Color.WHITE.main;

    /**
     * @param towardX 1 when the centre is on the right side of the drawn area, -1 when on the left
     * @param towardY 1 when the centre is on the bottom side of the drawn area, -1 when on the top
     */
    public QuarterRing(final int towardX, final int towardY, final float innerRadius, final float outerRadius) {
        this.towardX = towardX;
        this.towardY = towardY;
        this.innerRadius = Math.max(0, innerRadius);
        this.outerRadius = outerRadius;
    }

    public QuarterRing color(final int ringColor) {
        color = ringColor;
        return this;
    }

    @Override
    public void draw(final GuiContext context, final int x, final int y, final int width, final int height,
        final WidgetTheme widgetTheme) {
        final float centreX = towardX > 0 ? x + width : x;
        final float centreY = towardY > 0 ? y + height : y;
        final int red = Color.getRed(color);
        final int green = Color.getGreen(color);
        final int blue = Color.getBlue(color);
        final int alpha = Color.getAlpha(color);

        // face culling is on in the GUI, so a strip that winds the other way isn't drawn. A ring mirrored on one axis
        // winds the other way unless the strip starts on the inner edge
        final boolean isMirrored = towardX * towardY < 0;
        final float firstRadius = isMirrored ? innerRadius : outerRadius;
        final float secondRadius = isMirrored ? outerRadius : innerRadius;

        Platform.setupDrawColor();
        Platform.startDrawing(Platform.DrawMode.TRIANGLE_STRIP, Platform.VertexFormat.POS_COLOR, buffer -> {
            for (int k = 0; k <= SEGMENTS; k++) {
                final double angle = Math.PI / 2 * k / SEGMENTS;
                final float dx = (float) (-towardX * Math.cos(angle));
                final float dy = (float) (-towardY * Math.sin(angle));
                buffer.pos(centreX + dx * firstRadius, centreY + dy * firstRadius, 0)
                    .color(red, green, blue, alpha)
                    .endVertex();
                buffer.pos(centreX + dx * secondRadius, centreY + dy * secondRadius, 0)
                    .color(red, green, blue, alpha)
                    .endVertex();
            }
        });
        Platform.endDrawColor();
    }
}
