package com.sbancuz.plannh.gui.route;

/**
 * The tuning of the router. Lengths are in canvas pixels, and costs are in the same unit as one pixel of route.
 *
 * @param clearance      the gap between a route and each node
 * @param stubLength     the straight run out of an output terminal and into an input terminal
 * @param turnPenalty    the cost of one bend
 * @param hugPenalty     the fraction of extra cost per pixel for a run along the border of a padded node
 * @param laneSpacing    the gap between parallel routes of different nets
 * @param headLength     the length of the arrow head
 * @param tightClearance the clearance of {@link #tightened}. A route at this clearance doesn't cover a node
 */
public record RouteSettings(int clearance, int stubLength, double turnPenalty, double hugPenalty, int laneSpacing,
    int headLength, int tightClearance) {

    public static final RouteSettings DEFAULT = new RouteSettings(8, 14, 30, 0.15, 6, 7, 3);

    public int effectiveStub() {
        return Math.max(stubLength, Math.max(clearance + 2, headLength + 1));
    }

    // the settings for a gap between nodes that is narrower than `requiredCorridor()`
    public RouteSettings tightened() {
        return new RouteSettings(tightClearance, 0, turnPenalty, hugPenalty, laneSpacing, headLength, tightClearance);
    }

    public int requiredCorridor() {
        return 2 * effectiveStub() + laneSpacing;
    }
}
