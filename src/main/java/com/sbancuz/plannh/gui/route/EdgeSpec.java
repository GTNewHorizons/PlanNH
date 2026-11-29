package com.sbancuz.plannh.gui.route;

/** An edge of the chart. The source is an output terminal, and the target is an input terminal. */
public record EdgeSpec(int id, Anchor source, Anchor target) {}
