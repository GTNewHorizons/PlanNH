package com.sbancuz.plannh.gui.edge;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ForkJoinPool;

import javax.annotation.Nullable;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.sizer.Area;
import com.sbancuz.plannh.api.PlanAPI;
import com.sbancuz.plannh.data.flowchart.Edge;
import com.sbancuz.plannh.data.flowchart.Graph;
import com.sbancuz.plannh.gui.CanvasWidget;
import com.sbancuz.plannh.gui.PlannhColors;
import com.sbancuz.plannh.gui.common.FlowchartWidget;
import com.sbancuz.plannh.gui.node.NodeWidget;
import com.sbancuz.plannh.gui.node.PortWidget;
import com.sbancuz.plannh.gui.route.Anchor;
import com.sbancuz.plannh.gui.route.ArrowPart;
import com.sbancuz.plannh.gui.route.ChartRouter;
import com.sbancuz.plannh.gui.route.EdgeSpec;
import com.sbancuz.plannh.gui.route.NetParts;
import com.sbancuz.plannh.gui.route.Polyline;
import com.sbancuz.plannh.gui.route.RouteKind;
import com.sbancuz.plannh.gui.route.RouteListener;
import com.sbancuz.plannh.gui.route.RouteSettings;
import com.sbancuz.plannh.gui.route.RoutedNet;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

/**
 * The arrows of a canvas. {@link #sync} reads the nodes and edges of the canvas, hands the changes to a
 * {@link ChartRouter}, and shows each routed net as a {@link NetWidget}.
 *
 * <p>
 * The layer is the first child of the canvas, so the arrows are under the nodes. The layer stays when the canvas
 * rebuilds the other widgets, so an undo reroutes only the nets that the undo changed. The edges under the mouse and
 * the preview of a new edge are children of the canvas after the nodes, so they are drawn over the nodes.
 */
public final class ArrowLayer extends ParentWidget<ArrowLayer> implements RouteListener {

    private static final long ROUTE_BUDGET_NANOS = 3_000_000;
    /** Frames without a node move before the nets near the moved nodes are routed again. */
    private static final int SETTLE_FRAMES = 10;

    private final CanvasWidget canvas;
    private final RouteSettings settings = RouteSettings.DEFAULT;
    private final ChartRouter router = new ChartRouter(settings, ForkJoinPool.commonPool());

    // each node and edge of the chart has an int id in the router
    private final Object2IntMap<UUID> nodeIds = new Object2IntOpenHashMap<>();
    private final Object2IntMap<UUID> edgeIds = new Object2IntOpenHashMap<>();
    private final Int2ObjectMap<Edge> edges = new Int2ObjectOpenHashMap<>();

    // the nodes the router has, with the size of each node and the frame of the last sync that put the node
    private final Int2LongMap nodeSizes = new Int2LongOpenHashMap();
    private final Int2IntMap nodeSeenAt = new Int2IntOpenHashMap();
    private final Area box = new Area();
    private final Area visible = new Area();
    private int frame;
    private int quietFrames = SETTLE_FRAMES;

    private @Nullable Graph syncedGraph;
    private long syncedVersion;

    private final Int2ObjectMap<NetWidget> nets = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectMap<RoutedNet> routed = new Int2ObjectOpenHashMap<>();

    // the part under the mouse, and whether the net of the part changed since the focus was shown
    private @Nullable FocusOverlay focus;
    private @Nullable ArrowPart focusedPart;
    private int focusedNet = NetWidget.OVERLAY;
    private boolean isFocusStale;

    // the preview of a new edge. `previewRoute` is the route to `previewTarget`, the port under the mouse
    private @Nullable NetWidget preview;
    private @Nullable PortWidget previewTarget;
    private @Nullable Polyline previewRoute;

    public ArrowLayer(final CanvasWidget canvas) {
        this.canvas = canvas;
        name("arrows");
        pos(0, 0);
        size(0, 0);
    }

    /**
     * Route the changes of the chart since the last sync and show the nets that changed. Call once per frame, before
     * the children of the canvas draw.
     */
    public void sync() {
        frame++;
        final boolean isMoved = putNodes();
        removeMissingNodes();

        final Graph graph = canvas.getGraph();
        if (isMoved || graph != syncedGraph || graph.getVersion() != syncedVersion) putEdges(graph);

        // a settle after a drag reroutes the nets near the path of the drag
        quietFrames = isMoved ? 0 : quietFrames + 1;
        if (quietFrames == SETTLE_FRAMES) router.settle();
        router.update(ROUTE_BUDGET_NANOS, this);

        cullNets();
        updateFocus();
    }

    /** @return true when the size of a node changed, so the anchors of the pins of the node can change */
    private boolean putNodes() {
        boolean isResized = false;
        for (final FlowchartWidget<?, ?> widget : canvas.getFlowchartWidgets()
            .values()) {
            final Area area = widget.getArea();
            if (!(widget.isObstacle() && area.w() > 0 && area.h() > 0)) continue;

            final int id = idOf(
                nodeIds,
                widget.getData()
                    .getId());
            router.putNode(id, placeNode(widget, box));
            nodeSeenAt.put(id, frame);

            final long size = ((long) area.w() << Integer.SIZE) | area.h();
            if (nodeSizes.put(id, size) != size) isResized = true;
        }
        return isResized;
    }

    /**
     * Set {@code into} to the area of {@code widget} on the canvas. The data has the position of this frame. The area
     * of the parent is from the last layout.
     */
    private Area placeNode(final FlowchartWidget<?, ?> widget, final Area into) {
        final Area area = widget.getArea();
        final Area canvasArea = canvas.getArea();
        final int x = widget.getData()
            .getX();
        final int y = widget.getData()
            .getY();
        into.set(area.x - area.rx + x - canvasArea.x, area.y - area.ry + y - canvasArea.y, area.w(), area.h());
        return into;
    }

    private void removeMissingNodes() {
        final IntList gone = new IntArrayList();
        for (final Int2IntMap.Entry seen : nodeSeenAt.int2IntEntrySet()) {
            if (seen.getIntValue() != frame) gone.add(seen.getIntKey());
        }
        for (int k = 0; k < gone.size(); k++) {
            router.removeNode(gone.getInt(k));
            nodeSeenAt.remove(gone.getInt(k));
            nodeSizes.remove(gone.getInt(k));
        }
    }

    /** Put each edge whose nodes and ports have widgets, and remove the other edges from the router. */
    private void putEdges(final Graph graph) {
        syncedGraph = graph;
        syncedVersion = graph.getVersion();

        final Int2ObjectMap<Edge> present = new Int2ObjectOpenHashMap<>();
        for (final Edge edge : graph.getEdges()
            .values()) {
            final NodeWidget source = canvas.getNodeWidgets()
                .get(edge.getSourceNodeId());
            final NodeWidget target = canvas.getNodeWidgets()
                .get(edge.getTargetNodeId());
            if (source == null || target == null || !edge.isActive(source.getData(), target.getData())) continue;

            final PortWidget output = source.getPortWidget(edge.getSourceOutputIndex(), false);
            final PortWidget input = target.getPortWidget(edge.getTargetInputIndex(), true);
            if (output == null || input == null) continue;

            final int id = idOf(edgeIds, edge.getId());
            present.put(id, edge);
            router.putEdge(new EdgeSpec(id, anchorOf(source, output, false), anchorOf(target, input, true)));
        }

        for (final int id : edges.keySet()) if (!present.containsKey(id)) router.removeEdge(id);
        edges.clear();
        edges.putAll(present);
    }

    /**
     * The pin of a port is on the left side of the node for an input and on the right side for an output. A port in the
     * column nearest to the side has the pin at the height of the icon. A port with {@code k} ports of the same row
     * between the port and the side has the pin {@code 2 * (k - 1)} pixels above the top of the port, so two pins of
     * one row get different heights.
     */
    private Anchor anchorOf(final NodeWidget node, final PortWidget port, final boolean isInput) {
        final Area nodeArea = node.getArea();
        final Area portArea = port.getArea();

        int rank = 0;
        for (final PortWidget other : node.getPortWidgets(isInput)
            .values()) {
            final Area otherArea = other.getArea();
            final boolean isNearerSide = isInput ? otherArea.x < portArea.x : otherArea.x > portArea.x;
            if (otherArea.y == portArea.y && isNearerSide) rank++;
        }

        final int top = portArea.y - nodeArea.y;
        final int dy = rank == 0 ? top + portArea.h() / 2 : top - 2 * (rank - 1);
        final int nodeId = idOf(
            nodeIds,
            node.getData()
                .getId());
        return new Anchor(nodeId, isInput ? 0 : nodeArea.w(), dy);
    }

    private int idOf(final Object2IntMap<UUID> ids, final UUID id) {
        if (!ids.containsKey(id)) ids.put(id, ids.size());
        return ids.getInt(id);
    }

    /** Disable the nets outside the visible part of the canvas. The draw pass of MUI2 skips a disabled widget. */
    private void cullNets() {
        final Graph graph = canvas.getGraph();
        final Area canvasArea = canvas.getArea();
        final float zoom = graph.getZoom();
        visible.set(
            Math.round(-graph.getPanX() / zoom),
            Math.round(-graph.getPanY() / zoom),
            Math.round(canvasArea.w() / zoom),
            Math.round(canvasArea.h() / zoom));
        for (final NetWidget net : nets.values()) net.setEnabled(net.bounds.isTouching(visible));
    }

    @Override
    public void netChanged(final RoutedNet net) {
        NetWidget widget = nets.get(net.key());
        if (widget == null) {
            widget = new NetWidget(this, net.key(), settings.headLength(), false);
            nets.put(net.key(), widget);
            child(widget);
        }
        routed.put(net.key(), net);
        if (net.key() == focusedNet) isFocusStale = true;

        // the net has the colour of the ingredient of the edge with the lowest id
        final int fill = arrowColorOf(edges.get(net.key()));
        widget.show(net.parts(), fill);
    }

    @Override
    public void netRemoved(final int key) {
        final NetWidget widget = nets.remove(key);
        if (widget != null) remove(widget);
        routed.remove(key);
        if (key == focusedNet) isFocusStale = true;
    }

    private int arrowColorOf(@Nullable final Edge edge) {
        if (edge == null) return PlannhColors.OUTLINE_DARK.getColor();

        final NodeWidget source = canvas.getNodeWidgets()
            .get(edge.getSourceNodeId());
        final PortWidget output = source == null ? null : source.getPortWidget(edge.getSourceOutputIndex(), false);
        return output == null ? PlannhColors.OUTLINE_DARK.getColor()
            : output.getPort()
                .getArrowColor();
    }

    /**
     * Show the edge under the mouse over the nodes. When the mouse is on a part of one edge, the overlay has the whole
     * edge. When the mouse is on a trunk, the overlay has the whole net.
     */
    private void updateFocus() {
        final IWidget hovered = getContext().getHovered();
        // the hovered widgets are from the start of the frame. A reroute since then can remove the hovered part
        final ArrowPart part = hovered instanceof PartWidget widget && widget.isValid() ? widget.getPart() : null;
        if (part == focusedPart && !isFocusStale) return;

        focusedPart = part;
        isFocusStale = false;
        final RoutedNet net = part != null && hovered.getParent() instanceof NetWidget netWidget
            ? routed.get(netWidget.getKey())
            : null;
        focusedNet = net == null ? NetWidget.OVERLAY : net.key();
        if (net == null) {
            if (focus != null) focus.setEnabled(false);
            return;
        }

        // the routes of the focused edges, and the paths from the icons to the pins
        final List<Polyline> routes = new ArrayList<>();
        final List<Polyline> escapes = new ArrayList<>();
        final List<Area> slots = new ArrayList<>();
        for (final Polyline route : net.routes()) {
            if (!(part.isTrunk() || part.edgeIds()
                .contains(route.edge.id()))) continue;
            routes.add(route);
            addEscapes(edges.get(route.edge.id()), escapes, slots);
        }

        if (focus == null) {
            focus = new FocusOverlay(this, settings.headLength());
            canvas.child(focus);
        }
        focus.show(new NetParts(routes), new NetParts(escapes, false), arrowColorOf(edges.get(net.key())), slots);
    }

    /** Add the paths from the icons of {@code edge} to the pins, and the slots of the icons. */
    private void addEscapes(@Nullable final Edge edge, final List<Polyline> escapes, final List<Area> slots) {
        if (edge == null) return;

        final NodeWidget source = canvas.getNodeWidgets()
            .get(edge.getSourceNodeId());
        final NodeWidget target = canvas.getNodeWidgets()
            .get(edge.getTargetNodeId());
        final PortWidget output = source == null ? null : source.getPortWidget(edge.getSourceOutputIndex(), false);
        final PortWidget input = target == null ? null : target.getPortWidget(edge.getTargetInputIndex(), true);
        if (output == null || input == null) return;

        escapes.add(escapeOf(source, output, slots));
        escapes.add(escapeOf(target, input, slots));
    }

    /**
     * The path from the icon of {@code port} to the pin: straight to the side for a pin at the height of the icon, or
     * up to the height of the pin first. The path runs from the icon to the pin for an output, and from the pin to the
     * icon for an input. Add the slot of the icon to {@code slots}.
     */
    private Polyline escapeOf(final NodeWidget node, final PortWidget port, final List<Area> slots) {
        final boolean isInput = port.isInput();
        final Anchor anchor = anchorOf(node, port, isInput);
        final Area nodeBox = placeNode(node, new Area());
        final Area portArea = port.getArea();
        final Area nodeArea = node.getArea();

        final Area slot = new Area(
            nodeBox.x + portArea.x - nodeArea.x,
            nodeBox.y + portArea.y - nodeArea.y,
            portArea.w(),
            portArea.h());
        slots.add(slot);

        final int iconX = slot.x + slot.w() / 2;
        final int iconY = slot.y + slot.h() / 2;
        final int pinX = nodeBox.x + anchor.dx();
        final int pinY = nodeBox.y + anchor.dy();
        final IntList points = isInput ? IntArrayList.of(pinX, pinY, iconX, pinY, iconX, iconY)
            : IntArrayList.of(iconX, iconY, iconX, pinY, pinX, pinY);
        return new Polyline(NetWidget.OVERLAY, RouteKind.CLEAR, points);
    }

    /**
     * Show the edge that a drag from {@code port} would add. When {@code target} is a port that takes the edge, the
     * preview has the route the edge would get. Otherwise the preview runs from the pin of {@code port} to the mouse.
     */
    public void showPreview(final PortWidget port, final int mouseX, final int mouseY,
        @Nullable final PortWidget target) {
        final NodeWidget node = nodeOf(port);
        if (node == null) return;

        final boolean isInput = port.isInput();
        final Anchor anchor = anchorOf(node, port, isInput);
        final NodeWidget targetNode = target == null ? null : nodeOf(target);

        // the route to a port changes only when the mouse moves to another port
        if (target != previewTarget) {
            previewTarget = target;
            previewRoute = null;
            if (target != null && targetNode != null) {
                final Anchor other = anchorOf(targetNode, target, target.isInput());
                final EdgeSpec edge = isInput ? new EdgeSpec(NetWidget.OVERLAY, other, anchor)
                    : new EdgeSpec(NetWidget.OVERLAY, anchor, other);
                previewRoute = router.routeSingleEdge(edge);
            }
        }

        placeNode(node, box);
        final int pinX = box.x + anchor.dx();
        final int pinY = box.y + anchor.dy();
        final Polyline line;
        if (previewRoute != null) line = previewRoute;
        else if (isInput) line = lineBetween(mouseX, mouseY, pinX, pinY);
        else line = lineBetween(pinX, pinY, mouseX, mouseY);

        if (preview == null) {
            preview = new NetWidget(this, NetWidget.OVERLAY, settings.headLength(), false);
            canvas.child(preview);
        }
        final int fill = port.getPort()
            .getArrowColor();
        preview.show(new NetParts(List.of(line)), fill);
    }

    private @Nullable NodeWidget nodeOf(final PortWidget port) {
        final UUID nodeId = port.getNode()
            .getId();
        return canvas.getNodeWidgets()
            .get(nodeId);
    }

    /** A line from the output end to the input end. The head of the line points east into the input end. */
    private Polyline lineBetween(final int sourceX, final int sourceY, final int targetX, final int targetY) {
        final int stub = settings.effectiveStub();

        // a zigzag halfway between the ends, or a loop below both ends when the input end is behind the output end
        final IntList points = IntArrayList.of(sourceX, sourceY);
        if (targetX - stub >= sourceX + stub) {
            final int middleX = (sourceX + targetX) / 2;
            points.addAll(IntArrayList.of(middleX, sourceY, middleX, targetY));
        } else {
            final int loopY = Math.max(sourceY, targetY) + stub;
            points.addAll(IntArrayList.of(sourceX + stub, sourceY, sourceX + stub, loopY));
            points.addAll(IntArrayList.of(targetX - stub, loopY, targetX - stub, targetY));
        }
        points.add(targetX);
        points.add(targetY);
        return new Polyline(NetWidget.OVERLAY, RouteKind.CLEAR, points);
    }

    public void hidePreview() {
        previewTarget = null;
        previewRoute = null;
        if (preview == null) return;

        canvas.remove(preview);
        preview = null;
    }

    /**
     * Remove the edge with the router id {@code edgeId} from the graph. The removal is one edit in the undo history.
     */
    public void removeEdge(final int edgeId) {
        final Edge edge = edges.get(edgeId);
        if (edge == null) return;

        final Graph graph = canvas.getGraph();
        PlanAPI.recordEdit(graph, () -> graph.removeEdge(edge.getId()));
        PlanAPI.save();
    }
}
