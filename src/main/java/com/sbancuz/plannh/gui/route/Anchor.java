package com.sbancuz.plannh.gui.route;

/**
 * A terminal position relative to the top left corner of the node. A drag of the node moves the terminal with the node.
 *
 * @param node the id of the node in {@link ChartRouter}
 */
public record Anchor(int node, int dx, int dy) {}
