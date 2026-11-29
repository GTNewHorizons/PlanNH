package com.sbancuz.plannh.gui.route;

/**
 * Receives the nets that {@link ChartRouter#update} changed. {@link ChartRouter#update} calls the listener on the
 * thread of the update call.
 */
public interface RouteListener {

    void netChanged(RoutedNet net);

    void netRemoved(int key);
}
