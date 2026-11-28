package com.sbancuz.plannh.gui.edge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.drawable.Circle;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.utils.Color;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.sizer.Area;
import com.sbancuz.plannh.gui.PlannhColors;
import com.sbancuz.plannh.gui.route.ArrowPart;
import com.sbancuz.plannh.gui.route.Direction;
import com.sbancuz.plannh.gui.route.NetParts;
import com.sbancuz.plannh.gui.route.RouteArea;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import lombok.Getter;

/**
 * The widgets of one net. Each {@link ArrowPart} of the net has one {@link PartWidget}. {@link #show} keeps the widget
 * of each part that stays, and reuses the widgets of the parts that are gone for the new parts.
 *
 * <p>
 * A stroke is {@link #STROKE} wide with an outline of one pixel on each side. A segment stops short of a corner by the
 * radius of the corner, and short of a head by the length of the head, so the corner and the head draw that piece.
 */
public final class NetWidget extends ParentWidget<NetWidget> {

    /** The key of a net that is drawn over the nodes. The parts of the net aren't interactive. */
    public static final int OVERLAY = -1;

    private static final int STROKE = 4;
    private static final int OUTLINE = 1;
    private static final int CORNER_RADIUS = 4;
    private static final int HEAD_HALF_WIDTH = 4;
    private static final int JUNCTION_RADIUS = 3;
    private static final float COVERED_ALPHA = 0.45f;

    private final ArrowLayer layer;
    @Getter
    private final int key;
    private final int headLength;
    private final boolean isDimmed;

    private final Map<ArrowPart, PartWidget> shown = new HashMap<>();
    private int color;
    private int fill;
    private int outline;

    /** The bounds of the shown parts. Callers must not change the area. */
    public final RouteArea bounds = new RouteArea(new Area());

    /** @param isDimmed true to show the parts at {@link #COVERED_ALPHA} */
    public NetWidget(final ArrowLayer layer, final int key, final int headLength, final boolean isDimmed) {
        this.layer = layer;
        this.key = key;
        this.headLength = headLength;
        this.isDimmed = isDimmed;
        name("arrow.net");
        pos(0, 0);
        size(0, 0);
    }

    /**
     * Show {@code parts} in the colour {@code color} of the net. The outline has the colour of
     * {@link PlannhColors#outlineFor}.
     */
    public void show(final NetParts parts, final int color) {
        final boolean isRecoloured = color != this.color;
        this.color = color;
        fill = color;
        outline = PlannhColors.outlineFor(color);
        if (isDimmed) {
            fill = Color.withAlpha(fill, COVERED_ALPHA);
            outline = Color.withAlpha(outline, COVERED_ALPHA);
        }

        // widgets of parts that are gone, or of every part when the colours changed
        final Set<ArrowPart> next = new HashSet<>(parts.segments());
        next.addAll(parts.points());
        final List<PartWidget> spare = new ArrayList<>();
        shown.entrySet()
            .removeIf(entry -> {
                final boolean isGone = isRecoloured || !next.contains(entry.getKey());
                if (isGone) spare.add(entry.getValue());
                return isGone;
            });

        // the trims at the ends of the segments
        final Long2IntMap radii = cornerRadii(parts.segments());
        final LongSet heads = new LongOpenHashSet();
        for (final ArrowPart.Point point : parts.points()) {
            if (point.kind() == ArrowPart.PointKind.HEAD) heads.add(pointKey(point.x(), point.y()));
        }

        // `Rectangle.add()` replaces an area of negative size with the added box
        bounds.set(0, 0, -1, -1);
        for (final ArrowPart part : next) {
            final Area box = new Area();
            final IDrawable[] layers = switch (part) {
                case ArrowPart.Segment segment -> placeSegment(segment, radii, heads, box);
                case ArrowPart.Point point -> switch (point.kind()) {
                    case CORNER -> placeCorner(point, radii.get(pointKey(point.x(), point.y())), box);
                    case JUNCTION -> placeJunction(point, box);
                    case HEAD -> placeHead(point, box);
                };
            };
            bounds.add(box);

            // a kept part can still move, when the radius of a corner of the part changed
            final PartWidget kept = shown.get(part);
            if (kept != null && kept.isPlacedAt(box)) continue;

            PartWidget widget = kept;
            if (widget == null && !spare.isEmpty()) widget = spare.remove(spare.size() - 1);
            if (widget == null) {
                widget = new PartWidget(layer, key != OVERLAY);
                child(widget);
            }
            shown.put(part, widget);
            widget.show(part, box, layers);
        }
        for (final PartWidget widget : spare) remove(widget);
    }

    /** The radius of each corner. A corner is at most half as wide as the shorter of the two segments of the corner. */
    private Long2IntMap cornerRadii(final List<ArrowPart.Segment> segments) {
        final Long2IntMap radii = new Long2IntOpenHashMap();
        radii.defaultReturnValue(CORNER_RADIUS);
        for (final ArrowPart.Segment segment : segments) {
            final int half = (segment.x1() - segment.x0() + segment.y1() - segment.y0()) / 2;
            if (segment.isStartCorner()) shrinkRadius(radii, pointKey(segment.x0(), segment.y0()), half);
            if (segment.isEndCorner()) shrinkRadius(radii, pointKey(segment.x1(), segment.y1()), half);
        }
        return radii;
    }

    private void shrinkRadius(final Long2IntMap radii, final long corner, final int limit) {
        radii.put(corner, Math.min(radii.get(corner), limit));
    }

    private IDrawable[] placeSegment(final ArrowPart.Segment segment, final Long2IntMap radii, final LongSet heads,
        final Area box) {
        final long start = pointKey(segment.x0(), segment.y0());
        final long end = pointKey(segment.x1(), segment.y1());
        final int startTrim = segment.isStartCorner() ? radii.get(start) : 0;
        final int endTrim = segment.isEndCorner() ? radii.get(end) : heads.contains(end) ? headLength : 0;

        // the outline runs along the two long sides of the segment
        final Rectangle inside = new Rectangle().color(fill);
        if (segment.isVertical()) {
            box.set(
                segment.x0() - STROKE / 2,
                segment.y0() + startTrim,
                STROKE,
                Math.max(0, segment.y1() - segment.y0() - startTrim - endTrim));
            return new IDrawable[] { new Rectangle().color(outline), inside.asIcon()
                .margin(OUTLINE, OUTLINE, 0, 0) };
        }
        box.set(
            segment.x0() + startTrim,
            segment.y0() - STROKE / 2,
            Math.max(0, segment.x1() - segment.x0() - startTrim - endTrim),
            STROKE);
        return new IDrawable[] { new Rectangle().color(outline), inside.asIcon()
            .margin(0, 0, OUTLINE, OUTLINE) };
    }

    /**
     * A quarter ring around the inner side of the corner. The ring is centred {@code radius} away from the corner along
     * each of the two directions that the net leaves the corner in.
     */
    private IDrawable[] placeCorner(final ArrowPart.Point corner, final int radius, final Area box) {
        final int towardX = (corner.directions() & Direction.EAST.bit) != 0 ? 1 : -1;
        final int towardY = (corner.directions() & Direction.SOUTH.bit) != 0 ? 1 : -1;
        final int half = STROKE / 2;
        box.set(
            Math.min(corner.x() - towardX * half, corner.x() + towardX * radius),
            Math.min(corner.y() - towardY * half, corner.y() + towardY * radius),
            radius + half,
            radius + half);
        return new IDrawable[] { new QuarterRing(towardX, towardY, radius - half, radius + half).color(outline),
            new QuarterRing(towardX, towardY, radius - half + OUTLINE, radius + half - OUTLINE).color(fill) };
    }

    private IDrawable[] placeJunction(final ArrowPart.Point junction, final Area box) {
        box.set(
            junction.x() - JUNCTION_RADIUS,
            junction.y() - JUNCTION_RADIUS,
            2 * JUNCTION_RADIUS,
            2 * JUNCTION_RADIUS);
        return new IDrawable[] { new Circle().color(outline), new Circle().color(fill)
            .asIcon()
            .margin(OUTLINE) };
    }

    /** A head points east. The tip is on the pin. */
    private IDrawable[] placeHead(final ArrowPart.Point head, final Area box) {
        box.set(head.x() - headLength, head.y() - HEAD_HALF_WIDTH, headLength, 2 * HEAD_HALF_WIDTH);
        final Triangle inside = new Triangle(Triangle.Direction.RIGHT).color(fill);
        return new IDrawable[] { new Triangle(Triangle.Direction.RIGHT).color(outline), inside.asIcon()
            .margin(OUTLINE, 2 * OUTLINE, OUTLINE, OUTLINE) };
    }

    private long pointKey(final int x, final int y) {
        return ((long) x << Integer.SIZE) | (y & 0xFFFF_FFFFL);
    }
}
