package com.sbancuz.plannh.gui.route;

/**
 * A terminal is the point where a route attaches to a node. Two edges from one port have equal terminals, so their
 * routes share a trunk. The stub from the terminal to {@link #stubX} ends outside the padding of the node.
 *
 * @param obstacle the id of the padded node in the {@link AreaIndex} the route is searched against
 */
public record Terminal(int x, int y, Side side, int obstacle) {

    public int stubX(final RouteSettings settings) {
        return x + side.stub.dx * settings.effectiveStub();
    }

    /** Recipes flow east, so output terminals are on the east side of a node and input terminals on the west side. */
    public enum Side {

        OUTPUT(Direction.EAST, Direction.WEST),
        INPUT(Direction.WEST, Direction.EAST);

        public final Direction stub;

        /** The heading of the last step into the stub end, for a search that ends at this terminal. */
        public final Direction arrival;

        Side(final Direction stub, final Direction arrival) {
            this.stub = stub;
            this.arrival = arrival;
        }
    }
}
