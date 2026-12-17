package com.sbancuz.plannh.gui.edge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.sizer.Area;
import com.sbancuz.plannh.PlanNH;
import com.sbancuz.plannh.api.PlanAPI;
import com.sbancuz.plannh.data.flowchart.Edge;
import com.sbancuz.plannh.data.flowchart.Graph;
import com.sbancuz.plannh.data.flowchart.Knot;
import com.sbancuz.plannh.data.flowchart.balancer.PortRef;
import com.sbancuz.plannh.gui.CanvasWidget;
import com.sbancuz.plannh.gui.PlannhColors;
import com.sbancuz.plannh.gui.common.FlowchartWidget;
import com.sbancuz.plannh.gui.knot.KnotWidget;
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
import com.sbancuz.plannh.nei.config.ArrowsConfig;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntComparators;
import it.unimi.dsi.fastutil.ints.IntIntPair;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import lombok.Getter;

/**
 * The arrows of a canvas. {@link #sync} hands the changes of the chart to a {@link ChartRouter} and shows each routed
 * net as a {@link NetWidget}.
 *
 * <p>
 * The layer is the first child of the canvas, so the arrows are under the nodes. The focus, the preview and
 * {@link #covered} are children of the canvas after the nodes.
 */
public final class ArrowLayer extends ParentWidget<ArrowLayer> implements RouteListener {

    /** Frames without a node move before the nets near the moved nodes are routed again. */
    private static final int SETTLE_FRAMES = 10;

    private final CanvasWidget canvas;
    private RouteSettings settings = ArrowsConfig.routeSettings();
    private ChartRouter router = new ChartRouter(settings, PlanNH.BACKGROUND.getWorkers());
    @Getter
    private ArrowStyle style = ArrowsConfig.style();

    // each node and knot badge has an int id in the router, and so does each edge and knot branch
    private final Object2IntMap<UUID> nodeIds = new Object2IntOpenHashMap<>();
    private final Object2IntMap<Object> edgeIds = new Object2IntOpenHashMap<>();
    private final Int2ObjectMap<Edge> edges = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectMap<Branch> branches = new Int2ObjectOpenHashMap<>();

    private final Int2LongMap nodeSizes = new Int2LongOpenHashMap();
    private final Int2IntMap nodeSeenAt = new Int2IntOpenHashMap();
    private final Area box = new Area();
    private final Area visible = new Area();
    private int frame;
    private int quietFrames = SETTLE_FRAMES;

    private @Nullable Graph syncedGraph;
    private long syncedVersion;

    private final ParentWidget<?> lines = new ParentWidget<>().name("arrows.lines")
        .size(0);
    private final ParentWidget<?> dots = new ParentWidget<>().name("arrows.dots")
        .size(0);
    @Getter
    private final ParentWidget<?> covered = new ParentWidget<>().name("arrows.covered")
        .size(0);
    private final Int2ObjectMap<ShownNet> nets = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectMap<RoutedNet> routed = new Int2ObjectOpenHashMap<>();

    private @Nullable FocusOverlay focus;
    private final IntList hoveredEdges = new IntArrayList();
    private final IntList focusedEdges = new IntArrayList();
    private final IntSet focusedNets = new IntOpenHashSet();
    private boolean isFocusStale;

    private @Nullable NetWidget preview;
    private @Nullable NetWidget previewEscapes;
    private @Nullable PortWidget previewTarget;
    private @Nullable Polyline previewRoute;

    public ArrowLayer(final CanvasWidget canvas) {
        this.canvas = canvas;
        name("arrows");
        size(0);
        child(lines);
        child(dots);
    }

    /**
     * Route the changes of the chart since the last sync and show the nets that changed. Call once per frame, before
     * the children of the canvas draw.
     */
    public void sync() {
        frame++;
        final RouteSettings configured = ArrowsConfig.routeSettings();
        if (!configured.equals(settings)) resetRouter(configured);
        final ArrowStyle configuredStyle = ArrowsConfig.style();
        final boolean isRestyled = !configuredStyle.equals(style);
        style = configuredStyle;

        final boolean isMoved = putNodes();
        removeMissingNodes();

        final Graph graph = canvas.getGraph();
        if (isMoved || graph != syncedGraph || graph.getVersion() != syncedVersion) putEdges(graph);

        // a settle after a drag reroutes the nets near the path of the drag
        quietFrames = isMoved ? 0 : quietFrames + 1;
        if (quietFrames == SETTLE_FRAMES) router.settle();
        // the heads are on the icons while the covered arrows show
        final boolean isCoveredShown = graph.isShowCoveredArrows();
        final boolean isToggled = isCoveredShown != covered.isEnabled();
        covered.setEnabled(isCoveredShown);
        if (isToggled || isRestyled) {
            for (final RoutedNet net : routed.values()) showNet(net, nets.get(net.key()));
            isFocusStale = true;
        }
        router.update(ArrowsConfig.routeBudget().nanos, this);

        // the slots of the icons can move when a node changes size
        if (isMoved) {
            for (final RoutedNet net : routed.values()) showEscapes(net, nets.get(net.key()));
        }

        cullNets();
        updateFocus();
    }

    /** Route every net again with {@code configured}. The nodes and the edges go to a new router on this sync. */
    private void resetRouter(final RouteSettings configured) {
        settings = configured;
        router = new ChartRouter(configured, PlanNH.BACKGROUND.getWorkers());
        final IntList keys = new IntArrayList(nets.keySet());
        for (int k = 0; k < keys.size(); k++) netRemoved(keys.getInt(k));
        nodeSizes.clear();
        syncedGraph = null;
        previewTarget = null;
    }

    /** @return true when a node changed size */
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

    /**
     * Put each edge whose nodes and ports have widgets, and each branch of a knot, and remove the other edges and
     * branches from the router. The router gets the branches of a knot in place of the edges of the knot.
     */
    private void putEdges(final Graph graph) {
        syncedGraph = graph;
        syncedVersion = graph.getVersion();

        final Set<UUID> knotEdgeIds = new HashSet<>();
        final Int2ObjectMap<Branch> presentBranches = new Int2ObjectOpenHashMap<>();
        for (final Knot knot : graph.getKnots()
            .values()) {
            for (final Edge edge : graph.listKnotEdges(knot)) knotEdgeIds.add(edge.getId());
            putBranches(knot, presentBranches);
        }

        final Int2ObjectMap<Edge> present = new Int2ObjectOpenHashMap<>();
        for (final Edge edge : graph.getEdges()
            .values()) {
            if (knotEdgeIds.contains(edge.getId())) continue;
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
        for (final int id : branches.keySet()) if (!presentBranches.containsKey(id)) router.removeEdge(id);
        edges.clear();
        edges.putAll(present);
        branches.clear();
        branches.putAll(presentBranches);
    }

    /**
     * Put a branch from each output port of {@code knot} into the west end of the rope of the badge, and from the east
     * end to each input port. A port without a widget doesn't get a branch.
     */
    private void putBranches(final Knot knot, final Int2ObjectMap<Branch> present) {
        final FlowchartWidget<?, ?> badge = canvas.getFlowchartWidgets()
            .get(knot.getId());
        final int badgeId = nodeIds.getOrDefault(knot.getId(), -1);
        // `putNodes()` puts a badge in the router after the first layout of the badge
        if (badge == null || nodeSeenAt.get(badgeId) != frame) return;

        final Area badgeArea = badge.getArea();
        final int endY = KnotWidget.ROPE_END_Y;
        final Anchor west = new Anchor(badgeId, 0, endY);
        final Anchor east = new Anchor(badgeId, badgeArea.w(), endY);
        for (final PortRef ref : knot.getPorts()) {
            final NodeWidget node = canvas.getNodeWidgets()
                .get(ref.nodeId());
            final PortWidget port = portOf(ref);
            if (node == null || port == null) continue;

            final Branch branch = new Branch(knot.getId(), ref);
            final int id = idOf(edgeIds, branch);
            present.put(id, branch);
            final Anchor portAnchor = anchorOf(node, port, ref.input());
            router.putEdge(ref.input() ? new EdgeSpec(id, east, portAnchor) : new EdgeSpec(id, portAnchor, west));
        }
    }

    /**
     * The pin of an input is on the left side of the node, and the pin of an output on the right side. The port nearest
     * the side has the pin at the height of the icon. The pins of the other ports of the row are 2 pixels apart above
     * the ports.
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

    private <K> int idOf(final Object2IntMap<K> ids, final K id) {
        if (!ids.containsKey(id)) ids.put(id, ids.size());
        return ids.getInt(id);
    }

    private void cullNets() {
        final Graph graph = canvas.getGraph();
        final Area canvasArea = canvas.getArea();
        final float zoom = graph.getZoom();
        visible.set(
            Math.round(-graph.getPanX() / zoom),
            Math.round(-graph.getPanY() / zoom),
            Math.round(canvasArea.w() / zoom),
            Math.round(canvasArea.h() / zoom));
        for (final ShownNet net : nets.values()) net.cull(visible);
    }

    @Override
    public void netChanged(final RoutedNet net) {
        ShownNet shown = nets.get(net.key());
        if (shown == null) {
            final NetWidget netLines = new NetWidget(this, net.key(), NetWidget.Shown.LINES);
            final NetWidget netDots = new NetWidget(this, net.key(), NetWidget.Shown.DOTS);
            final NetWidget netEscapes = new NetWidget(this, NetWidget.OVERLAY, NetWidget.Shown.DIMMED_LINES);
            shown = new ShownNet(netLines, netDots, netEscapes);
            nets.put(net.key(), shown);
            lines.child(netLines);
            dots.child(netDots);
            covered.child(netEscapes);
        }
        routed.put(net.key(), net);
        if (focusedNets.contains(net.key())) isFocusStale = true;
        showNet(net, shown);
    }

    private void showNet(final RoutedNet net, final ShownNet shown) {
        // the net has the colour of the ingredient of the edge with the lowest id
        final int fill = arrowColorOf(net.key());
        final NetParts parts = net.parts();
        final NetWidget netLines = shown.lines();
        final NetWidget netDots = shown.dots();
        netLines.setHeadShown(!covered.isEnabled());
        netLines.show(parts, fill);
        netDots.show(parts, fill);
        showEscapes(net, shown);
    }

    /** Show the paths between the icons of the edges of {@code net} and the pins. */
    private void showEscapes(final RoutedNet net, final ShownNet shown) {
        final List<Polyline> toIcons = new ArrayList<>();
        final List<Polyline> fromIcons = new ArrayList<>();
        for (final Polyline route : net.routes()) addEscapes(route.edge.id(), toIcons, fromIcons, null);

        final NetWidget netEscapes = shown.escapes();
        netEscapes.show(new NetParts(toIcons, fromIcons), arrowColorOf(net.key()));
    }

    @Override
    public void netRemoved(final int key) {
        final ShownNet shown = nets.remove(key);
        if (shown != null) {
            lines.remove(shown.lines());
            dots.remove(shown.dots());
            covered.remove(shown.escapes());
        }
        routed.remove(key);
        if (focusedNets.contains(key)) isFocusStale = true;
    }

    private int arrowColorOf(final int id) {
        final PortWidget port = findPortOf(id);
        return port == null ? PlannhColors.OUTLINE_DARK.getColor()
            : port.getPort()
                .getArrowColor();
    }

    /** Show the edges under the mouse over the nodes. */
    private void updateFocus() {
        findHoveredEdges();
        if (hoveredEdges.equals(focusedEdges) && !isFocusStale) return;

        focusedEdges.clear();
        focusedEdges.addAll(hoveredEdges);
        focusedNets.clear();
        isFocusStale = false;
        if (focusedEdges.isEmpty()) {
            if (focus != null) focus.setEnabled(false);
            return;
        }

        // the routes of the focused edges in each net, and the paths from the icons to the pins
        final List<FocusOverlay.FocusedNet> shown = new ArrayList<>();
        final List<Area> slots = new ArrayList<>();
        for (final RoutedNet net : routed.values()) {
            final List<Polyline> routes = new ArrayList<>();
            final List<Polyline> toIcons = new ArrayList<>();
            final List<Polyline> fromIcons = new ArrayList<>();
            for (final Polyline route : net.routes()) {
                if (!focusedEdges.contains(route.edge.id())) continue;
                routes.add(route);
                addEscapes(route.edge.id(), toIcons, fromIcons, slots);
            }
            if (routes.isEmpty()) continue;

            // the heads of the focused edges are on the icons
            focusedNets.add(net.key());
            final int fill = arrowColorOf(net.key());
            final NetParts routeParts = new NetParts(List.of(), routes);
            shown.add(new FocusOverlay.FocusedNet(routeParts, new NetParts(toIcons, fromIcons), fill));
        }

        if (focus == null) {
            focus = new FocusOverlay(this);
            canvas.child(focus);
        }
        focus.show(shown, slots);
    }

    /** Set {@link #hoveredEdges} to the edges under the mouse, in ascending order. A drag doesn't have a focus. */
    private void findHoveredEdges() {
        hoveredEdges.clear();
        final IWidget hovered = getContext().getHovered();
        // the hovered widgets are from the start of the frame. A reroute since then can remove the hovered part
        if (!(hovered != null && hovered.isValid() && !getContext().hasDraggable())) return;

        if (hovered instanceof PartWidget widget && widget.getPart() != null) {
            final ArrowPart part = widget.getPart();
            final RoutedNet net = hovered.getParent() instanceof NetWidget netWidget ? routed.get(netWidget.getKey())
                : null;
            if (part.isTrunk() && net != null) {
                for (final Polyline route : net.routes()) hoveredEdges.add(route.edge.id());
            } else hoveredEdges.addAll(part.edgeIds());
        } else if (hovered instanceof PortWidget port) {
            for (final Int2ObjectMap.Entry<Edge> entry : edges.int2ObjectEntrySet()) {
                if (portOf(entry.getValue(), port.isInput()) == port) hoveredEdges.add(entry.getIntKey());
            }
            for (final Int2ObjectMap.Entry<Branch> entry : branches.int2ObjectEntrySet()) {
                if (portOf(
                    entry.getValue()
                        .port())
                    == port) hoveredEdges.add(entry.getIntKey());
            }
        } else if (hovered instanceof KnotWidget badge) {
            final UUID knotId = badge.getData()
                .getId();
            for (final Int2ObjectMap.Entry<Branch> entry : branches.int2ObjectEntrySet()) {
                if (entry.getValue()
                    .knotId()
                    .equals(knotId)) hoveredEdges.add(entry.getIntKey());
            }
        }
        hoveredEdges.unstableSort(IntComparators.NATURAL_COMPARATOR);
    }

    private @Nullable PortWidget portOf(final Edge edge, final boolean isInput) {
        final UUID nodeId = isInput ? edge.getTargetNodeId() : edge.getSourceNodeId();
        final IntIntPair index = isInput ? edge.getTargetInputIndex() : edge.getSourceOutputIndex();
        final NodeWidget node = canvas.getNodeWidgets()
            .get(nodeId);
        return node == null ? null : node.getPortWidget(index, isInput);
    }

    private @Nullable PortWidget portOf(final PortRef ref) {
        final NodeWidget node = canvas.getNodeWidgets()
            .get(ref.nodeId());
        return node == null ? null : node.getPortWidget(IntIntPair.of(ref.portIndex(), 0), ref.input());
    }

    /** Return the pin of the port of {@code ref} from the top-left corner of the node, or null without a widget. */
    public @Nullable IntIntPair findPinOffset(final PortRef ref) {
        final NodeWidget node = canvas.getNodeWidgets()
            .get(ref.nodeId());
        final PortWidget port = portOf(ref);
        if (node == null || port == null) return null;

        final Anchor anchor = anchorOf(node, port, ref.input());
        return IntIntPair.of(anchor.dx(), anchor.dy());
    }

    /** Return the top-left corner of the node {@code nodeId} on the canvas in this frame, or null without a widget. */
    public @Nullable IntIntPair findNodeCorner(final UUID nodeId) {
        final NodeWidget node = canvas.getNodeWidgets()
            .get(nodeId);
        if (node == null) return null;

        final Area corner = placeNode(node, new Area());
        return IntIntPair.of(corner.x, corner.y);
    }

    /**
     * Add the paths between the pins and the icons of the edge or the branch with the router id {@code id}, and the
     * slots of the icons to {@code slots}. A branch has one port, and the other end of the branch is the badge.
     */
    private void addEscapes(final int id, final List<Polyline> toIcons, final List<Polyline> fromIcons,
        @Nullable final List<Area> slots) {
        final Edge edge = edges.get(id);
        final Branch branch = branches.get(id);
        final List<PortWidget> ends = new ArrayList<>(2);
        if (edge != null) {
            ends.add(portOf(edge, false));
            ends.add(portOf(edge, true));
        } else if (branch != null) ends.add(portOf(branch.port()));
        if (ends.contains(null)) return;

        for (final PortWidget port : ends) {
            (port.isInput() ? toIcons : fromIcons).add(escapeOf(port));
            if (slots != null) slots.add(slotOf(port));
        }
    }

    /**
     * The path of the arrow between the pin and the icon of {@code port}. The path of an input ends on the side of the
     * slot when the pin is at the height of the icon.
     */
    private Polyline escapeOf(final PortWidget port) {
        final NodeWidget node = nodeOf(port);
        final boolean isInput = port.isInput();
        final Anchor anchor = anchorOf(node, port, isInput);
        final Area nodeBox = placeNode(node, new Area());
        final Area slot = slotOf(port);

        final int iconX = slot.x + slot.w() / 2;
        final int iconY = slot.y + slot.h() / 2;
        final int pinX = nodeBox.x + anchor.dx();
        final int pinY = nodeBox.y + anchor.dy();
        final IntList points;
        if (!isInput) points = IntArrayList.of(iconX, iconY, iconX, pinY, pinX, pinY);
        else if (pinY == iconY) points = IntArrayList.of(pinX, pinY, slot.x, pinY);
        else points = IntArrayList.of(pinX, pinY, iconX, pinY, iconX, iconY);
        return new Polyline(NetWidget.OVERLAY, RouteKind.CLEAR, points);
    }

    /** @return the area of {@code port} on the canvas. The area has the position of the node in this frame */
    private Area slotOf(final PortWidget port) {
        final NodeWidget node = nodeOf(port);
        final Area nodeBox = placeNode(node, new Area());
        final Area portArea = port.getArea();
        final Area nodeArea = node.getArea();
        return new Area(
            nodeBox.x + portArea.x - nodeArea.x,
            nodeBox.y + portArea.y - nodeArea.y,
            portArea.w(),
            portArea.h());
    }

    private @Nullable NodeWidget nodeOf(final PortWidget port) {
        final UUID nodeId = port.getNode()
            .getId();
        return canvas.getNodeWidgets()
            .get(nodeId);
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

        // while the covered arrows show, the heads are on the icons
        final List<Polyline> toIcons = new ArrayList<>();
        final List<Polyline> fromIcons = new ArrayList<>();
        if (covered.isEnabled()) {
            (isInput ? toIcons : fromIcons).add(escapeOf(port));
            if (target != null && previewRoute != null) (isInput ? fromIcons : toIcons).add(escapeOf(target));
        }

        final int fill = port.getPort()
            .getArrowColor();
        showPreviewLine(line, toIcons, fromIcons, fill);
    }

    /**
     * Show the arrow of a drag from {@code badge}. When {@code target} isn't null, the arrow runs between the pin of
     * {@code target} and the end of the rope on the side of {@code target}. Otherwise the arrow runs from the east end
     * of the rope to the mouse.
     */
    public void showKnotPreview(final KnotWidget badge, @Nullable final PortWidget target, final int mouseX,
        final int mouseY) {
        placeNode(badge, box);
        final int westX = box.x;
        final int eastX = box.x + box.w();
        final int endY = box.y + KnotWidget.ROPE_END_Y;
        final NodeWidget targetNode = target == null ? null : nodeOf(target);

        Polyline line = lineBetween(eastX, endY, mouseX, mouseY);
        if (target != null && targetNode != null) {
            final Anchor pin = anchorOf(targetNode, target, target.isInput());
            placeNode(targetNode, box);
            final int pinX = box.x + pin.dx();
            final int pinY = box.y + pin.dy();
            line = target.isInput() ? lineBetween(eastX, endY, pinX, pinY) : lineBetween(pinX, pinY, westX, endY);
        }
        showPreviewLine(line, List.of(), List.of(), badge.getRopeColor());
    }

    /**
     * Show {@code line} in the colour {@code fill}, and the dimmed paths of {@code toIcons} and {@code fromIcons} under
     * {@code line}. When {@code toIcons} has a path, the head of {@code line} is on the icon.
     */
    private void showPreviewLine(final Polyline line, final List<Polyline> toIcons, final List<Polyline> fromIcons,
        final int fill) {
        if (preview == null || previewEscapes == null) {
            previewEscapes = new NetWidget(this, NetWidget.OVERLAY, NetWidget.Shown.DIMMED_LINES);
            preview = new NetWidget(this, NetWidget.OVERLAY, NetWidget.Shown.LINES);
            canvas.child(previewEscapes);
            canvas.child(preview);
        }
        previewEscapes.show(new NetParts(toIcons, fromIcons), fill);
        preview.setHeadShown(toIcons.isEmpty());
        preview.show(new NetParts(List.of(line)), fill);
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
        if (preview == null || previewEscapes == null) return;

        canvas.remove(preview);
        canvas.remove(previewEscapes);
        preview = null;
        previewEscapes = null;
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

    /** Return the output port of the edge with the router id {@code id}, or the port of the knot branch with the id. */
    public @Nullable PortWidget findPortOf(final int id) {
        final Edge edge = edges.get(id);
        if (edge != null) return portOf(edge, false);

        final Branch branch = branches.get(id);
        return branch == null ? null : portOf(branch.port());
    }

    /**
     * Take the port of the branch with the router id {@code id} out of the knot, and remove the links of the port in
     * the knot.
     */
    public void untieBranch(final int id) {
        final Branch branch = branches.get(id);
        if (branch == null) return;

        final Graph graph = canvas.getGraph();
        final Knot knot = graph.getKnots()
            .get(branch.knotId());
        if (knot != null) canvas.editKnots(() -> graph.untiePort(knot, branch.port()));
    }

    public boolean isKnotBranch(final int id) {
        return branches.containsKey(id);
    }

    /** A {@code Branch} is the arrow between a port of a knot and the badge of the knot. */
    private record Branch(UUID knotId, PortRef port) {}

    private record ShownNet(NetWidget lines, NetWidget dots, NetWidget escapes) {

        /** Disable the widgets outside {@code visible}. The draw pass of MUI2 skips a disabled widget. */
        private void cull(final Area visible) {
            lines.setEnabled(lines.bounds.isTouching(visible));
            dots.setEnabled(dots.bounds.isTouching(visible));
            escapes.setEnabled(escapes.bounds.isTouching(visible));
        }
    }
}
