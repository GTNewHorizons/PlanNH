package com.sbancuz.plannh.gui.knot;

import java.util.function.Consumer;

import org.lwjgl.opengl.GL11;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.drawable.BufferBuilder;
import com.cleanroommc.modularui.screen.viewport.GuiContext;
import com.cleanroommc.modularui.theme.WidgetTheme;
import com.cleanroommc.modularui.utils.Color;
import com.cleanroommc.modularui.utils.Platform;
import com.sbancuz.plannh.gui.edge.ArrowStyle;

public final class RopeDrawable implements IDrawable {

    private static final int CAP_STEPS = 8;
    private static final int MIN_WRAPS = 2;
    private static final int MAX_WRAPS = 5;
    private static final float COIL_LENGTH = 18;

    private final Consumer<BufferBuilder> bandWriter = this::writeBand;
    private final Consumer<BufferBuilder> straightWriter = this::writeStraight;

    // the half circle of a round cap. The angles run from -90 to 90 degrees round the direction of the band
    private final float[] capCos = new float[CAP_STEPS + 1];
    private final float[] capSin = new float[CAP_STEPS + 1];

    // the points of the coil from the middle of the rope
    private final float[] coilXs = new float[2 * MAX_WRAPS + 2];
    private final float[] coilYs = new float[2 * MAX_WRAPS + 2];

    private ArrowStyle style;

    private int coilPoints;
    private int fill;
    private int outline;

    // the line that `writeBand()` and `writeStraight()` write
    private int bandPoint;
    private float lineHalfWidth;
    private int lineColor;
    private float left;
    private float right;
    private float middleX;
    private float middleY;

    public RopeDrawable(final ArrowStyle style) {
        this.style = style;
        for (int step = 0; step <= CAP_STEPS; step++) {
            final double angle = Math.PI * step / CAP_STEPS - Math.PI / 2;
            capCos[step] = (float) Math.cos(angle);
            capSin[step] = (float) Math.sin(angle);
        }
        layOutCoil();
    }

    public RopeDrawable style(final ArrowStyle arrowStyle) {
        final boolean isCoilStale = arrowStyle.width() != style.width() || arrowStyle.outline() != style.outline();
        style = arrowStyle;
        if (isCoilStale) layOutCoil();
        return this;
    }

    /** Fit the coil to the line width, so the front bands touch at each width and the coil stays the same length. */
    private void layOutCoil() {
        final int lineWidth = style.width();
        // the coil stays taller than the straight rope at each line width
        final float radius = 0.75f * lineWidth + 1.5f;
        // two front bands overlap by one outline, so one outline separates the fills of the two bands
        final float bandSpacing = Math.max(1, lineWidth - style.outline());
        final double pitch = 4 * radius * bandSpacing / Math.sqrt(16 * radius * radius - bandSpacing * bandSpacing);
        final int wraps = Math.clamp((int) Math.round(COIL_LENGTH / pitch), MIN_WRAPS, MAX_WRAPS);

        // each wrap has a top point at a quarter turn and a bottom point at three quarters of a turn
        final double startX = -wraps * pitch / 2;
        coilPoints = 2 * wraps + 2;
        coilXs[0] = (float) startX;
        coilYs[0] = 0;
        for (int wrap = 0; wrap < wraps; wrap++) {
            coilXs[2 * wrap + 1] = (float) (startX + pitch * (wrap + 0.25));
            coilYs[2 * wrap + 1] = -radius;
            coilXs[2 * wrap + 2] = (float) (startX + pitch * (wrap + 0.75));
            coilYs[2 * wrap + 2] = radius;
        }
        coilXs[coilPoints - 1] = (float) -startX;
        coilYs[coilPoints - 1] = 0;
    }

    public RopeDrawable colors(final int fillColor, final int outlineColor) {
        fill = fillColor;
        outline = outlineColor;
        return this;
    }

    @Override
    public void draw(final GuiContext context, final int x, final int y, final int width, final int height,
        final WidgetTheme widgetTheme) {
        left = x;
        right = x + width;
        middleX = x + width / 2f;
        middleY = y + height / 2f;

        // face culling is on in the GUI, and the fan of a band can wind either way
        final boolean wasCulling = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_CULL_FACE);
        Platform.setupDrawColor();
        for (int band = 0; band < coilPoints - 1; band += 2) drawLine(band, bandWriter);
        drawLine(0, straightWriter);
        for (int band = 1; band < coilPoints - 1; band += 2) drawLine(band, bandWriter);
        Platform.endDrawColor();
        if (wasCulling) GL11.glEnable(GL11.GL_CULL_FACE);
    }

    /** Draw the outline of a line, then the fill when the outline leaves room for one. */
    private void drawLine(final int point, final Consumer<BufferBuilder> writer) {
        final float halfWidth = style.width() / 2f;
        bandPoint = point;
        lineHalfWidth = halfWidth;
        lineColor = outline;
        Platform.startDrawing(Platform.DrawMode.TRIANGLE_FAN, Platform.VertexFormat.POS_COLOR, writer);

        lineHalfWidth = halfWidth - style.outline();
        lineColor = fill;
        if (lineHalfWidth > 0) {
            Platform.startDrawing(Platform.DrawMode.TRIANGLE_FAN, Platform.VertexFormat.POS_COLOR, writer);
        }
    }

    /**
     * Write the band from point {@link #bandPoint} of the coil to the next point. The band has a round cap at each end.
     */
    private void writeBand(final BufferBuilder buffer) {
        final float startX = middleX + coilXs[bandPoint];
        final float startY = middleY + coilYs[bandPoint];
        final float endX = middleX + coilXs[bandPoint + 1];
        final float endY = middleY + coilYs[bandPoint + 1];
        final float length = (float) Math.hypot(endX - startX, endY - startY);
        final float alongX = (endX - startX) / length * lineHalfWidth;
        final float alongY = (endY - startY) / length * lineHalfWidth;

        // a fan from the middle of the band round the cap at the end, then round the cap at the start
        writeVertex(buffer, (startX + endX) / 2, (startY + endY) / 2);
        for (int step = 0; step <= CAP_STEPS; step++) writeCapVertex(buffer, endX, endY, alongX, alongY, step);
        for (int step = 0; step <= CAP_STEPS; step++) writeCapVertex(buffer, startX, startY, -alongX, -alongY, step);
        writeCapVertex(buffer, endX, endY, alongX, alongY, 0);
    }

    private void writeCapVertex(final BufferBuilder buffer, final float centreX, final float centreY,
        final float alongX, final float alongY, final int step) {
        final float cos = capCos[step];
        final float sin = capSin[step];
        writeVertex(buffer, centreX + cos * alongX - sin * alongY, centreY + cos * alongY + sin * alongX);
    }

    private void writeStraight(final BufferBuilder buffer) {
        writeVertex(buffer, left, middleY - lineHalfWidth);
        writeVertex(buffer, right, middleY - lineHalfWidth);
        writeVertex(buffer, right, middleY + lineHalfWidth);
        writeVertex(buffer, left, middleY + lineHalfWidth);
    }

    private void writeVertex(final BufferBuilder buffer, final float x, final float y) {
        final int red = Color.getRed(lineColor);
        final int green = Color.getGreen(lineColor);
        final int blue = Color.getBlue(lineColor);
        buffer.pos(x, y, 0)
            .color(red, green, blue, Color.getAlpha(lineColor))
            .endVertex();
    }
}
