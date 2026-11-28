package com.sbancuz.plannh.gui.route;

import java.util.List;

/**
 * The drawn state of one net.
 *
 * @param key the lowest edge id of the net. The key stays the same while that edge is in the net
 */
public record RoutedNet(int key, List<Polyline> routes, NetParts parts) {

    public RoutedNet {
        routes = List.copyOf(routes);
    }
}
