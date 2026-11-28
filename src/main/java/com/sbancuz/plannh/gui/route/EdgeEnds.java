package com.sbancuz.plannh.gui.route;

/**
 * {@code EdgeEnds} has the terminals of one edge to route. The source is an output terminal, and the target is an input
 * terminal.
 */
public record EdgeEnds(int id, Terminal source, Terminal target) {}
