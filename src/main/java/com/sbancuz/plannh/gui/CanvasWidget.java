package com.sbancuz.plannh.gui;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.layout.IViewport;
import com.cleanroommc.modularui.api.layout.IViewportStack;
import com.cleanroommc.modularui.api.widget.IDraggable;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.drawable.GuiTextures;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.drawable.Stencil;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Color;
import com.cleanroommc.modularui.utils.HoveredWidgetList;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.WidgetTree;
import com.cleanroommc.modularui.widget.sizer.Area;
import com.cleanroommc.modularui.widgets.ColorPickerDialog;
import com.cleanroommc.modularui.widgets.menu.Menu;
import com.sbancuz.plannh.PlanNH;
import com.sbancuz.plannh.api.PlanAPI;
import com.sbancuz.plannh.client.ScreenEffect;
import com.sbancuz.plannh.client.UIBlurEffect;
import com.sbancuz.plannh.data.flowchart.Graph;
import com.sbancuz.plannh.data.flowchart.GraphData;
import com.sbancuz.plannh.data.flowchart.Group;
import com.sbancuz.plannh.data.flowchart.Knot;
import com.sbancuz.plannh.data.flowchart.MachineGroup;
import com.sbancuz.plannh.data.flowchart.Node;
import com.sbancuz.plannh.data.flowchart.Note;
import com.sbancuz.plannh.data.flowchart.Plan;
import com.sbancuz.plannh.data.flowchart.UndoHistory;
import com.sbancuz.plannh.data.flowchart.balancer.PortRef;
import com.sbancuz.plannh.gui.common.FlowchartWidget;
import com.sbancuz.plannh.gui.drawable.ButtonFrame;
import com.sbancuz.plannh.gui.edge.ArrowLayer;
import com.sbancuz.plannh.gui.group.GroupAreaWidget;
import com.sbancuz.plannh.gui.group.GroupWidget;
import com.sbancuz.plannh.gui.knot.KnotPlacer;
import com.sbancuz.plannh.gui.knot.KnotWidget;
import com.sbancuz.plannh.gui.layout.ChartLayouter;
import com.sbancuz.plannh.gui.layout.ElkLayoutStrategy;
import com.sbancuz.plannh.gui.layout.LayoutStrategy;
import com.sbancuz.plannh.gui.node.NodeWidget;
import com.sbancuz.plannh.gui.node.PortWidget;
import com.sbancuz.plannh.gui.note.NoteWidget;
import com.sbancuz.plannh.gui.theme.PlannhThemes;
import com.sbancuz.plannh.nei.config.AppearanceConfig;

import codechicken.nei.recipe.IRecipeHandler;
import it.unimi.dsi.fastutil.ints.IntIntPair;
import lombok.Getter;
import lombok.Setter;

public class CanvasWidget extends ParentWidget<CanvasWidget> implements Interactable, IViewport, IDraggable {

    public static final int GRID_SIZE = 20;
    private static final int GRID_MAJOR = 5;
    private static final ButtonFrame FRAME = new ButtonFrame(GuiTextures.MC_BUTTON);

    private static final int NODE_W_ESTIMATE = 120;
    private static final int NODE_H_ESTIMATE = 80;
    private static final int AUTO_PLACE_GAP_X = 80;
    private static final int MIN_GRID_SPACING = 4;

    private static final float ZOOM_FACTOR = 1.15f;
    private static final float ZOOM_MIN = 0.1f;
    private static final float ZOOM_MAX = 5.0f;

    /**
     * Arranges the chart. Constructed with the engine so nothing here names a concrete implementation.
     */
    @Getter
    private final ChartLayouter layouter;

    @NotNull
    @Getter
    private Graph graph;

    @Getter
    private final Map<UUID, NodeWidget> nodeWidgets = new HashMap<>();
    @Getter
    private final Map<UUID, FlowchartWidget<?, ?>> flowchartWidgets = new HashMap<>();
    @Getter
    private final ArrowLayer arrows = new ArrowLayer(this);
    /**
     * The notes, groups and nodes. In MUI2, the backgrounds of all children of a widget are drawn before the contents
     * of any child, so the nodes are in {@code content} to be drawn over the whole {@link #arrows}.
     */
    @Getter
    private final ParentWidget<?> content = new ParentWidget<>().name("canvas.content")
        .size(0);

    private boolean panning = false;
    private int panStartMouseX, panStartMouseY;
    private float panStartX, panStartY;

    @Getter
    private boolean menuOpen;
    private final Menu<?> contextMenu;

    @Nullable
    @Getter
    @Setter
    private PortWidget neiTransferSource;

    private final ModularPanel panel;

    private final ScreenEffect effect = new UIBlurEffect();

    private final IPanelHandler colorPicker;
    @Nullable
    private Group colorTarget;

    public CanvasWidget(Menu<?> menu, ModularPanel panel) {
        this(menu, panel, new ElkLayoutStrategy());
    }

    /**
     * @param strategy the layout engine. Injected here rather than hard-wired inside {@link
     *                 ChartLayouter} because that is the one thing which varies: the layouter needs this
     *                 canvas and the canvas would otherwise need the layouter, and passing the engine in
     *                 is what breaks that cycle without giving up the seam. Nothing in this class names a
     *                 concrete implementation
     */
    public CanvasWidget(Menu<?> menu, ModularPanel panel, final LayoutStrategy strategy) {
        this.layouter = new ChartLayouter(this, strategy);
        this.graph = Plan.getActiveGraph();
        this.panel = panel;
        this.colorPicker = IPanelHandler.simple(panel, (_, _) -> {
            final Group group = colorTarget;
            return new ColorPickerDialog(
                color -> PlanAPI.recordEdit(graph, () -> group.setColor(color)),
                group.getColor(),
                true);
        }, true);

        fullWidth();
        expanded();
        name("canvas");
        widgetTheme(PlannhThemes.CANVAS);

        contextMenu = menu;
        child(arrows);
        child(content);
        child(arrows.getCovered());
        rebuildWidgets();

        final Rectangle backgroundFill = new Rectangle();
        background(new DynamicDrawable(() -> backgroundFill.color(AppearanceConfig.backgroundColor())));
    }

    /**
     * Positions an auto-wired node beside its lookup origin: producers left, consumers right.
     * Searches outward in a grid pattern from the ideal position to find the closest non-overlapping spot.
     */
    public void placeBesideOrigin(final Node added, final Node origin, final boolean addedFeedsOrigin) {
        final NodeWidget originWidget = nodeWidgets.get(origin.getId());
        if (originWidget == null) return;

        final int originW = originWidget.getArea().width;
        final int baseX = Math.round(
            addedFeedsOrigin ? origin.getX() - originW - AUTO_PLACE_GAP_X : origin.getX() + originW + AUTO_PLACE_GAP_X);
        final int baseY = Math.round(origin.getY());

        final int[] spot = findFreeSpot(baseX, baseY, NODE_W_ESTIMATE, NODE_H_ESTIMATE, content, null);
        added.setX(spot[0]);
        added.setY(spot[1]);
    }

    private boolean overlapsAnyNode(final int x, final int y, final int w, final int h, final ParentWidget<?> parent,
        @Nullable final FlowchartWidget<?, ?> ignored) {
        if (parent instanceof GroupAreaWidget && (x < 0 || y < 0)) return true;
        for (final FlowchartWidget<?, ?> widget : flowchartWidgets.values()) {
            if (widget == ignored || widget.getParent() != parent) continue;
            final GraphData n = widget.getData();
            final int nw = widget.getArea().width;
            final int nh = widget.getArea().height;

            if (x < n.getX() + nw && n.getX() < x + w && y < n.getY() + nh && n.getY() < y + h) {
                return true;
            }
        }
        return false;
    }

    /**
     * Finds a non-overlapping position near the given point, searching outward in a grid pattern.
     * Checks positions at increasing distances, preferring spots closer to the ideal location.
     */
    private int[] findFreeSpot(final int x, final int y, final int w, final int h, final ParentWidget<?> parent,
        @Nullable final FlowchartWidget<?, ?> ignored) {
        if (!overlapsAnyNode(x, y, w, h, parent, ignored)) return new int[] { x, y };
        final int step = GRID_SIZE;
        for (int ring = 1; ring <= 15; ring++) {
            for (int ox = -ring; ox <= ring; ox++) {
                for (int oy = -ring; oy <= ring; oy++) {
                    if (Math.max(Math.abs(ox), Math.abs(oy)) != ring) continue;
                    final int cx = x + ox * step;
                    final int cy = y + oy * step;
                    if (!overlapsAnyNode(cx, cy, w, h, parent, ignored)) return new int[] { cx, cy };
                }
            }
        }
        // Large groups can fill the entire local search; beyond the rightmost sibling is always free.
        int right = Math.max(0, x);
        for (final FlowchartWidget<?, ?> widget : flowchartWidgets.values()) {
            if (widget == ignored || widget.getParent() != parent) continue;
            right = Math.max(
                right,
                widget.getData()
                    .getX() + widget.getArea().width
                    + GRID_SIZE);
        }
        return new int[] { right, parent instanceof GroupAreaWidget ? Math.max(0, y) : y };
    }

    /**
     * Called by a FlowchartWidget after its size changes (e.g. settings opened).
     * Checks if the resized widget now overlaps any neighbor, and if so, pushes the neighbor away.
     */
    public void resolveOverlapsFrom(final FlowchartWidget<?, ?> source) {
        if (source instanceof GroupWidget<?>group && group.getAreaWidget()
            .isResizing()) return;
        final GraphData srcData = source.getData();
        final int srcW = source.getArea().width;
        final int srcH = source.getArea().height;

        for (final FlowchartWidget<?, ?> other : flowchartWidgets.values()) {
            if (other == source || other.getParent() != source.getParent()) continue;
            final GraphData dstData = other.getData();
            final int dstW = other.getArea().width;
            final int dstH = other.getArea().height;

            if (srcData.getX() < dstData.getX() + dstW && dstData.getX() < srcData.getX() + srcW
                && srcData.getY() < dstData.getY() + dstH
                && dstData.getY() < srcData.getY() + srcH) {
                final int[] spot = findFreeSpot(
                    dstData.getX(),
                    dstData.getY(),
                    dstW,
                    dstH,
                    (ParentWidget<?>) other.getParent(),
                    other);

                dstData.setX(spot[0]);
                dstData.setY(spot[1]);
                other.reposition();
            }
        }
    }

    public void setGraph(final Graph newGraph) {
        final Graph oldGraph = graph;
        neiTransferSource = null;
        try {
            graph = newGraph;
            rebuildWidgets();
        } catch (final Exception | LinkageError failure) {
            graph = oldGraph;
            try {
                rebuildWidgets();
            } catch (final Exception | LinkageError rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        }
        if (oldGraph != null && oldGraph != newGraph) oldGraph.stopBalancing();
    }

    /**
     * Rebuild the notes, groups, nodes and knots in one call. The rebuild empties {@link #content}, so a rebuild of one
     * kind of widget would lose the other kinds.
     */
    private void rebuildWidgets() {
        arrows.hidePreview();
        content.removeAll();
        flowchartWidgets.clear();
        nodeWidgets.clear(); // needs to be here since groups can also add nodes
        rebuildNoteWidgets();
        rebuildGroupWidgets();
        rebuildNodeWidgets();
        // a knot badge is in front of the groups that the badge overlaps
        for (final Knot knot : graph.getKnots()
            .values()) content.child(new KnotWidget(this, knot));
    }

    public void undoGraph() {
        // Ends any text-edit session first: its bracket must commit before the graph is swapped,
        // and committing after the redo snapshot is taken would clear the redo stack again.
        getContext().removeFocus();
        final UndoHistory history = PlanAPI.undoHistory();
        if (!history.canUndo()) return;
        try {
            history.undo(graph, this::adoptRestoredGraph);
            PlanAPI.save();
        } catch (final Exception | LinkageError failure) {
            PlanNH.LOG.error("Failed to undo graph edit", failure);
            PlanAPI.showMessage("plannh.error.history");
        }
    }

    public void redoGraph() {
        getContext().removeFocus();
        final UndoHistory history = PlanAPI.undoHistory();
        if (!history.canRedo()) return;
        try {
            history.redo(graph, this::adoptRestoredGraph);
            PlanAPI.save();
        } catch (final Exception | LinkageError failure) {
            PlanNH.LOG.error("Failed to redo graph edit", failure);
            PlanAPI.showMessage("plannh.error.history");
        }
    }

    // View and mode settings are not part of an edit, so they carry over from the live graph.
    // The active slot must adopt the restored graph, or the next save writes the pre-undo state back.
    private void adoptRestoredGraph(final Graph restored) {
        final Graph oldGraph = graph;
        final Plan plan = Plan.getInstance();
        final int activeIndex = plan.getActiveIndex();
        final Graph oldSlot = plan.getGraphs()
            .get(activeIndex);

        restored.setZoom(graph.getZoom());
        restored.setPanX(graph.getPanX());
        restored.setPanY(graph.getPanY());
        restored.setSnapToGrid(graph.isSnapToGrid());
        restored.setShowCoveredArrows(graph.isShowCoveredArrows());
        restored.setBalanceMode(graph.getBalanceMode());
        restored.setUndoHistory(graph.getUndoHistory());
        try {
            setGraph(restored);
            plan.getGraphs()
                .set(activeIndex, restored);
        } catch (final Exception | LinkageError failure) {
            try {
                plan.getGraphs()
                    .set(activeIndex, oldSlot);
            } catch (final Exception | LinkageError rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            try {
                setGraph(oldGraph);
            } catch (final Exception | LinkageError rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        }
    }

    // todo redo
    public void recheckMembershipAndFit() {
        /*
         * for (final Node node : graph.getNodes()) {
         * updateNodeGroupMembership(node);
         * }
         * autoFitGroups();
         */
    }

    public void autoLayout() {
        layouter.autoLayout();
    }

    public void rebuildNoteWidgets() {
        for (final Note note : graph.getNotes()
            .values()) content.child(new NoteWidget(this, note));
    }

    public void rebuildGroupWidgets() {
        for (final Group group : graph.getGroups()
            .values()) content.child(GroupWidget.of(this, group));
    }

    public void rebuildNodeWidgets() {
        for (final Node node : graph.getNodes()
            .values()) {
            content.child(new NodeWidget(this, node));
        }
    }

    @Override
    public void draw(final ModularGuiContext context, final WidgetThemeEntry<?> widgetTheme) {
        final int width = getArea().width;
        final int height = getArea().height;
        final int x = getArea().x;
        final int y = getArea().y;
        if (width <= 0 || height <= 0) return;

        super.draw(context, widgetTheme);
        effect.execute(x, y, width, height);
        if (AppearanceConfig.showGrid()) {
            final int gridColor = widgetTheme.getTheme()
                .getColor();
            drawGrid(width, height, gridColor);
        }
    }

    private void drawGrid(final int w, final int h, final int gridColor) {
        final float spacing = GRID_SIZE * graph.getZoom();
        if (spacing < MIN_GRID_SPACING) return;

        final int majorColor = Color.withAlpha(gridColor, Math.min(255, Color.getAlpha(gridColor) * 2));

        final int firstKX = (int) Math.ceil(-graph.getPanX() / spacing);
        final float startX = graph.getPanX() + firstKX * spacing;
        for (float x = startX; x < w; x += spacing) {
            final int k = firstKX + Math.round((x - startX) / spacing);
            GuiDraw.drawRect(Math.round(x), 0, 1, h, k % GRID_MAJOR == 0 ? majorColor : gridColor);
        }

        final int firstKY = (int) Math.ceil(-graph.getPanY() / spacing);
        final float startY = graph.getPanY() + firstKY * spacing;
        for (float y = startY; y < h; y += spacing) {
            final int k = firstKY + Math.round((y - startY) / spacing);
            GuiDraw.drawRect(0, Math.round(y), w, 1, k % GRID_MAJOR == 0 ? majorColor : gridColor);
        }
    }

    public int getCanvasMouseX() {
        return Math.round((getCanvasPosX(getContext().getAbsMouseX()) - graph.getPanX()) / graph.getZoom());
    }

    public int getCanvasMouseY() {
        return Math.round((getCanvasPosY(getContext().getAbsMouseY()) - graph.getPanY()) / graph.getZoom());
    }

    public int getCanvasScreenCenterX() {
        return Math.round((getArea().width / 2f - graph.getPanX()) / graph.getZoom());
    }

    public int getCanvasScreenCenterY() {
        return Math.round((getArea().height / 2f - graph.getPanY()) / graph.getZoom());
    }

    public int getCanvasPosX(int absPosX) {
        return absPosX - getArea().x;
    }

    public int getCanvasPosY(int absPosY) {
        return absPosY - getArea().y;
    }

    @Override
    public @NotNull Result onMousePressed(final int mouseButton) {
        // Close context menu on any click
        menuOpen = false;

        if (mouseButton == 1) {
            /*
             * // Check if over a group header (pass click through for its own right-click menu)
             * for (final GroupWidget gw : groupWidgets.values()) {
             * final Area a = gw.getArea();
             * if (containsPoint(a, absMx, absMy)) {
             * showGroupContextMenu(gw, absMx, absMy);
             * return Result.SUCCESS;
             * }
             * }
             * // Check if over a node
             * for (final RecipeNodeWidget widget : nodeWidgets.values()) {
             * final Area a = widget.getArea();
             * if (containsPoint(a, absMx, absMy)) {
             * showNodeContextMenu(widget, absMx, absMy);
             * return Result.SUCCESS;
             * }
             * }
             */

            // Empty canvas -> open context menu
            openContextMenu();
            return Result.SUCCESS;
        }
        return Result.IGNORE;
    }

    private void openContextMenu() {
        contextMenu.pos(getContext().getAbsMouseX(), getContext().getAbsMouseY());
        menuOpen = true;
    }

    @Override
    public boolean onMouseScroll(final UpOrDown direction, final int amount) {
        // IMPORTANT DO NOT REMOVE. LWJGL2 on Java 8 passes 120 as the `amount` of one notch. A step for each of the 120
        // would take the zoom to `ZOOM_MIN` or `ZOOM_MAX`
        final int magnitude = Math.abs(amount);
        final int notches = Math.max(1, magnitude >= 120 ? magnitude / 120 : magnitude);
        final int steps = direction == UpOrDown.UP ? notches : -notches;

        final float oldZoom = graph.getZoom();
        final float zoom = oldZoom * (float) Math.pow(ZOOM_FACTOR, steps);
        graph.setZoom(Math.clamp(zoom, ZOOM_MIN, ZOOM_MAX));
        final float ratio = graph.getZoom() / oldZoom;

        final float mxRel = getCanvasPosX(getContext().getAbsMouseX());
        final float myRel = getCanvasPosY(getContext().getAbsMouseY());

        graph.setPanX(mxRel - (mxRel - graph.getPanX()) * ratio);
        graph.setPanY(myRel - (myRel - graph.getPanY()) * ratio);
        return true;
    }

    public void addNote(int x, int y) {
        PlanAPI.recordEdit(graph, () -> {
            Note note = new Note();
            note.setX(x);
            note.setY(y);

            graph.getNotes()
                .put(note.getId(), note);
            content.child(new NoteWidget(this, note));
        });

        menuOpen = false;
    }

    /**
     * Tie {@code ports} into {@code knot} as one undo step. When a new knot has ports on both sides, the spot is the
     * corner that {@link KnotPlacer#findCorner} returns. Otherwise the spot is at the canvas point ({@code x},
     * {@code y}). {@code tieKnot} puts a new knot on the free spot nearest that spot.
     */
    public void tieKnot(final Knot knot, final Collection<PortRef> ports, final int x, final int y) {
        editKnots(() -> {
            final boolean isNew = !graph.getKnots()
                .containsKey(knot.getId());
            graph.tieKnot(knot, ports);
            if (!isNew) return;

            final boolean hasBothSides = knot.getPorts()
                .stream()
                .map(PortRef::input)
                .distinct()
                .count() == 2;
            final IntIntPair between = hasBothSides
                ? new KnotPlacer(arrows).findCorner(knot.getPorts(), arrows::findNodeCorner)
                : null;
            final IntIntPair corner = between != null ? between
                : IntIntPair.of(x - KnotWidget.ROPE_WIDTH / 2, y - KnotWidget.ROPE_END_Y);
            final int[] spot = findFreeSpot(
                corner.leftInt(),
                corner.rightInt(),
                KnotWidget.ROPE_WIDTH,
                KnotWidget.ROPE_HEIGHT,
                content,
                null);
            knot.setX(spot[0]);
            knot.setY(spot[1]);
        });
    }

    /** Run {@code edit} of the knots as one undo step, and build the widgets again. */
    public void editKnots(final Runnable edit) {
        PlanAPI.recordEdit(graph, edit);
        // `Graph.tieKnot()` can merge knots, and `Graph.untiePort()` can remove a knot, so each badge is built again
        setGraph(graph);
        PlanAPI.save();
    }

    public void addGroup(int x, int y) {
        addGroup(x, y, new Group());
    }

    public void toggleColorPicker(final Group group) {
        if (colorPicker.isPanelOpen()) {
            colorPicker.closePanel();
            return;
        }
        colorTarget = group;
        colorPicker.deleteCachedPanel();
        colorPicker.openPanel();
    }

    /** A group whose recipes share one machine; see {@link MachineGroup}. */
    public void addMachineGroup(int x, int y) {
        addGroup(x, y, new MachineGroup());
    }

    private void addGroup(final int x, final int y, final Group group) {
        PlanAPI.recordEdit(graph, () -> {
            group.setX(x);
            group.setY(y);

            graph.getGroups()
                .put(group.getId(), group);
            content.child(GroupWidget.of(this, group));
        });

        menuOpen = false;
    }

    public void addNode(int x, int y, IRecipeHandler handler, int recipeIndex) {
        Node node = null;
        final Set<UUID> previousEdges = new HashSet<>(
            graph.getEdges()
                .keySet());
        try {
            node = new Node(handler, recipeIndex);
            if (!node.isAvailable()) {
                PlanAPI.showMessage("plannh.error.recipe_add");
                return;
            }
            final String before = graph.getUndoHistory()
                .beginEdit(graph);
            if (neiTransferSource != null) {
                final PortWidget portWidget = neiTransferSource;
                final Node origin = portWidget.getNode();
                final boolean addedFeedsOrigin = !portWidget.getPortType()
                    .isEdgeSource();
                placeBesideOrigin(node, origin, addedFeedsOrigin);
            } else {
                final int[] spot = findFreeSpot(x, y, NODE_W_ESTIMATE, NODE_H_ESTIMATE, content, null);
                node.setX(spot[0]);
                node.setY(spot[1]);
            }

            NodeWidget nodeWidget = new NodeWidget(this, node);
            graph.addNode(node);
            content.child(nodeWidget);

            if (neiTransferSource != null) {
                PortWidget portWidget = neiTransferSource;
                PortWidget.PortType portType = neiTransferSource.getPortType();

                nodeWidget.getPortWidgets(portType.isEdgeSource())
                    .values()
                    .stream()
                    .filter(other -> other.canConnect(portWidget))
                    .findFirst()
                    .ifPresent(other -> {
                        PortWidget source;
                        PortWidget target;

                        if (portType.isEdgeSource()) {
                            source = portWidget;
                            target = other;
                        } else {
                            source = other;
                            target = portWidget;
                        }

                        PortWidget.addArrow(this, source, target);
                    });

            }
            graph.getUndoHistory()
                .commitEdit(before, graph);
            neiTransferSource = null;
            menuOpen = false;
        } catch (final Exception | LinkageError failure) {
            rollbackFailedNode(node, previousEdges, failure);
            PlanNH.LOG.error("Failed to add recipe node", failure);
            PlanAPI.showMessage(
                "plannh.error.recipe_add",
                handler == null ? "null"
                    : handler.getClass()
                        .getName(),
                recipeIndex);
        }
    }

    private void rollbackFailedNode(final Node node, final Set<UUID> previousEdges, final Throwable failure) {
        if (node == null) return;

        try {
            graph.getNodes()
                .remove(node.getId());
        } catch (final Exception | LinkageError cleanupFailure) {
            failure.addSuppressed(cleanupFailure);
        }

        for (final UUID edgeId : new HashSet<>(
            graph.getEdges()
                .keySet())) {
            if (previousEdges.contains(edgeId)) continue;
            try {
                graph.getEdges()
                    .remove(edgeId);
            } catch (final Exception | LinkageError cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
        }

        final FlowchartWidget<?, ?> widget = flowchartWidgets.remove(node.getId());
        nodeWidgets.remove(node.getId());
        if (widget != null) {
            try {
                if (widget.getParent() == content) content.remove(widget);
                else widget.dispose();
            } catch (final Exception | LinkageError cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
        }
        try {
            graph.bumpVersion();
        } catch (final Exception | LinkageError cleanupFailure) {
            failure.addSuppressed(cleanupFailure);
        }
    }

    @Override
    public void transformChildren(IViewportStack stack) {
        stack.translate(graph.getPanX(), graph.getPanY());
        stack.scale(graph.getZoom(), graph.getZoom());
    }

    // the hit test of a child in MUI2 isn't clipped to the canvas, so a node under the toolbar would take the hover of
    // a button. Gather the children only when the mouse is over the canvas
    @Override
    public void getWidgetsAt(IViewportStack stack, HoveredWidgetList widgets, int x, int y) {
        if (widgets.peek() == this) IViewport.super.getWidgetsAt(stack, widgets, x, y);
    }

    @Override
    public void preDraw(ModularGuiContext context, boolean transformed) {
        if (!transformed) {
            Stencil.apply(2, 2, Math.max(0, getArea().width - 4), Math.max(0, getArea().height - 4), context);
            // `drawTree()` of MUI2 calls `drawBackground()` on each child before the layout of any child. Lay out the
            // moved nodes before the draw
            for (final FlowchartWidget<?, ?> widget : flowchartWidgets.values()) {
                if (widget.requiresResize()) WidgetTree.resizeInternal(widget.resizer(), false);
            }

            // the children of the canvas draw after this call, so the arrows have the positions of this frame
            arrows.sync();
        }
    }

    @Override
    public void postDraw(ModularGuiContext context, boolean transformed) {
        if (!transformed) {
            Stencil.remove();
            // Draw after children so nodes cannot cover the frame.
            FRAME.drawAtZero(context, getArea(), getWidgetTheme(getPanel().getTheme()).getTheme());
        }
    }

    @Override
    public void drawMovingState(ModularGuiContext context, float partialTicks) {}

    @Override
    public boolean onDragStart(int button) {
        if (button == 0 || button == 2) {
            panStartX = graph.getPanX();
            panStartY = graph.getPanY();
            panStartMouseX = getContext().getAbsMouseX();
            panStartMouseY = getContext().getAbsMouseY();
            return true;
        }
        return false;
    }

    @Override
    public void onDragEnd(boolean successful) {
        if (!successful) {
            graph.setPanX(panStartX);
            graph.setPanY(panStartY);
        }
    }

    @Override
    public void onDrag(int mouseButton, long timeSinceLastClick) {
        final int dx = getContext().getAbsMouseX() - panStartMouseX;
        final int dy = getContext().getAbsMouseY() - panStartMouseY;
        graph.setPanX(panStartX + dx);
        graph.setPanY(panStartY + dy);
    }

    @Override
    public @Nullable Area getMovingArea() {
        return null;
    }

    @Override
    public boolean isMoving() {
        return panning;
    }

    @Override
    public void setMoving(boolean moving) {
        panning = moving;
    }

    public boolean isMouseInsideCanvas() {
        ModularGuiContext context = getContext();
        return isInside(context, getCanvasPosX(context.getAbsMouseX()), getCanvasPosY(context.getAbsMouseY()), false);
    }

    @Override
    public @NotNull ModularPanel getPanel() {
        return panel;
    }
}
