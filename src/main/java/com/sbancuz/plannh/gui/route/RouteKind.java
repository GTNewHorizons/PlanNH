package com.sbancuz.plannh.gui.route;

/** The distance between a route and the nodes. */
public enum RouteKind {
    /** The route is {@link RouteSettings#clearance} from each node. */
    CLEAR,
    /**
     * The route is at the clearance of {@link RouteSettings#tightened} from each node. A net gets tight routes when a
     * gap between two nodes is too narrow for {@code CLEAR} routes.
     */
    TIGHT,
    /** Each search failed. The route is a zigzag through the nodes. */
    BLOCKED
}
