package com.sbancuz.plannh.gui.knot;

import java.util.Collection;
import java.util.UUID;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.sbancuz.plannh.data.flowchart.balancer.PortRef;
import com.sbancuz.plannh.gui.edge.ArrowLayer;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntIntPair;
import it.unimi.dsi.fastutil.ints.IntList;

public final class KnotPlacer {

    // the gap between the badge and the pins of the one side that the badge is next to
    private static final int SIDE_GAP = 24;

    private final ArrowLayer arrows;

    public KnotPlacer(final ArrowLayer arrows) {
        this.arrows = arrows;
    }

    /**
     * Return the top-left corner of the badge for {@code ports}. Return null when the ports don't have widgets.
     */
    public @Nullable IntIntPair findCorner(final Collection<PortRef> ports,
        final Function<UUID, IntIntPair> nodeCorners) {
        final IntList pinYs = new IntArrayList();
        int rightmostOutput = Integer.MIN_VALUE;
        int leftmostInput = Integer.MAX_VALUE;
        for (final PortRef ref : ports) {
            final IntIntPair offset = arrows.findPinOffset(ref);
            final IntIntPair corner = nodeCorners.apply(ref.nodeId());
            if (offset == null || corner == null) continue;

            final int pinX = corner.leftInt() + offset.leftInt();
            pinYs.add(corner.rightInt() + offset.rightInt());
            if (ref.input()) leftmostInput = Math.min(leftmostInput, pinX);
            else rightmostOutput = Math.max(rightmostOutput, pinX);
        }
        if (pinYs.isEmpty()) return null;

        pinYs.sort(null);
        final int y = pinYs.getInt((pinYs.size() - 1) / 2) - KnotWidget.ROPE_END_Y;
        final boolean hasOutputs = rightmostOutput != Integer.MIN_VALUE;
        final boolean hasInputs = leftmostInput != Integer.MAX_VALUE;
        final int x;
        if (hasOutputs && hasInputs && leftmostInput - rightmostOutput >= KnotWidget.ROPE_WIDTH) {
            x = (rightmostOutput + leftmostInput - KnotWidget.ROPE_WIDTH) / 2;
        } else if (hasOutputs) x = rightmostOutput + SIDE_GAP;
        else x = leftmostInput - SIDE_GAP - KnotWidget.ROPE_WIDTH;
        return IntIntPair.of(x, y);
    }
}
