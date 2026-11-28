package com.sbancuz.plannh.gui.edge;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ForkJoinPool;

import javax.annotation.Nullable;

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
 * rebuilds the other widgets, so an undo reroutes only the nets that the undo changed.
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
    private @Nullable NetWidget preview;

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
    }

    /** @return true when the size of a node changed, so the anchors of the pins of the node can change */
    private boolean putNodes() {
        final Area canvasArea = canvas.getArea();
        boolean isResized = false;
        for (final FlowchartWidget<?, ?> widget : canvas.getFlowchartWidgets()
            .values()) {
            final Area area = widget.getArea();
            if (!(widget.isObstacle() && area.w() > 0 && area.h() > 0)) continue;

            // the data has the position of this frame. The area of the parent is from the last layout
            final int id = idOf(
                nodeIds,
                widget.getData()
                    .getId());
            box.set(
                area.x - area.rx
                    + widget.getData()
                        .getX()
                    - canvasArea.x,
                area.y - area.ry
                    + widget.getData()
                        .getY()
                    - canvasArea.y,
                area.w(),
                area.h());
            router.putNode(id, box);
            nodeSeenAt.put(id, frame);

            final long size = ((long) area.w() << Integer.SIZE) | area.h();
            if (nodeSizes.put(id, size) != size) isResized = true;
        }
        return isResized;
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
            widget = new NetWidget(this, settings.headLength());
            nets.put(net.key(), widget);
            child(widget);
        }

        // the net has the colour of the ingredient of the edge with the lowest id
        final int fill = arrowColorOf(edges.get(net.key()));
        widget.show(net.parts(), fill);
    }

    @Override
    public void netRemoved(final int key) {
        final NetWidget widget = nets.remove(key);
        if (widget != null) remove(widget);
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
     * Show the arrow that a drag from {@code port} would add. The arrow runs from the pin of the port to the mouse. The
     * arrow is a child of the canvas, so the arrow is above the nodes.
     */
    public void showPreview(final PortWidget port, final int mouseX, final int mouseY) {
        final NodeWidget node = canvas.getNodeWidgets()
            .get(
                port.getNode()
                    .getId());
        if (node == null) return;

        final boolean isInput = port.isInput();
        final Anchor anchor = anchorOf(node, port, isInput);
        final int pinX = canvas.getCanvasPosX(node.getArea().x) + anchor.dx();
        final int pinY = canvas.getCanvasPosY(node.getArea().y) + anchor.dy();

        // a zigzag from the output end to the input end. The vertical run is halfway between the ends
        final int sourceX = isInput ? mouseX : pinX;
        final int sourceY = isInput ? mouseY : pinY;
        final int targetX = isInput ? pinX : mouseX;
        final int targetY = isInput ? pinY : mouseY;
        final int middleX = (sourceX + targetX) / 2;
        final IntList points = IntArrayList.of(sourceX, sourceY, middleX, sourceY, middleX, targetY, targetX, targetY);

        // the preview isn't an edge of the chart
        final int PREVIEW_EDGE = -1;
        final Polyline line = new Polyline(PREVIEW_EDGE, RouteKind.CLEAR, points);

        if (preview == null) {
            preview = new NetWidget(this, settings.headLength());
            canvas.child(preview);
        }
        final int fill = PlannhColors.OUTLINE_LIGHT.getColor();
        preview.show(new NetParts(List.of(line)), fill);
    }

    public void hidePreview() {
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
