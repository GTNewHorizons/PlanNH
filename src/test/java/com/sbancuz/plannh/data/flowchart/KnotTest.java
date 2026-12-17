package com.sbancuz.plannh.data.flowchart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.sbancuz.plannh.data.RecipeContext;
import com.sbancuz.plannh.data.flowchart.balancer.PortRef;
import com.sbancuz.plannh.data.serialization.Serializer;
import com.sbancuz.plannh.harness.GtnhFlowLoader;

import codechicken.nei.recipe.Recipe;
import it.unimi.dsi.fastutil.ints.IntIntPair;

/** The tests tie knots on charts of unavailable nodes, so a test runs without NEI recipes. */
class KnotTest {

    private static final int PORTS_PER_SIDE = 3;

    private static LongStream seeds() {
        return new Random(0x6b6e6f74L).longs(200);
    }

    @ParameterizedTest
    @MethodSource("seeds")
    void tiedKnotsLinkEachOutputToEachInputAndNothingElse(final long seed) throws Exception {
        final Random random = new Random(seed);
        final Graph graph = randomChart(random);
        tieRandomKnots(graph, random);

        assertKnotInvariants(graph);
    }

    @ParameterizedTest
    @MethodSource("seeds")
    void tieKeepsTheLinksAndATieAgainChangesNothing(final long seed) throws Exception {
        final Random random = new Random(seed);
        final Graph graph = randomChart(random);
        tieRandomKnots(graph, random);
        final List<PortRef> ports = randomPorts(graph, random);
        final Knot knot = pickKnot(graph, random);

        final Set<Set<PortRef>> before = linksOf(graph);
        graph.tieKnot(knot, ports);
        final Set<Set<PortRef>> after = linksOf(graph);
        final Set<PortRef> tied = new HashSet<>(knot.getPorts());
        assertTrue(tied.containsAll(ports));
        assertTrue(after.containsAll(before));
        assertKnotInvariants(graph);

        graph.tieKnot(knot, ports);
        assertEquals(tied, new HashSet<>(knot.getPorts()));
        assertEquals(after, linksOf(graph));
    }

    @ParameterizedTest
    @MethodSource("seeds")
    void untiedPortLosesOnlyItsLinksIntoTheKnot(final long seed) throws Exception {
        final Random random = new Random(seed);
        final Graph graph = randomChart(random);
        tieRandomKnots(graph, random);
        final List<Knot> knots = new ArrayList<>(
            graph.getKnots()
                .values());
        if (knots.isEmpty()) return;

        final Knot knot = knots.get(random.nextInt(knots.size()));
        final PortRef port = knot.getPorts()
            .get(
                random.nextInt(
                    knot.getPorts()
                        .size()));
        final Set<Set<PortRef>> before = linksOf(graph);
        graph.untiePort(knot, port);

        final Set<Set<PortRef>> expected = new HashSet<>(before);
        expected.removeIf(link -> link.contains(port));
        assertEquals(expected, linksOf(graph));
        assertNull(graph.findKnot(port));
        assertEquals(
            knot.getPorts()
                .isEmpty(),
            !graph.getKnots()
                .containsKey(knot.getId()));
    }

    @ParameterizedTest
    @MethodSource("seeds")
    void untieKeepsTheLinksAndDeleteRemovesOnlyTheLinksOfTheKnot(final long seed) throws Exception {
        final Random random = new Random(seed);
        final Graph graph = randomChart(random);
        tieRandomKnots(graph, random);
        final List<Knot> knots = new ArrayList<>(
            graph.getKnots()
                .values());
        if (knots.size() < 2) return;

        final Set<Set<PortRef>> before = linksOf(graph);
        graph.untieKnot(knots.get(0));
        assertEquals(before, linksOf(graph));
        assertFalse(
            graph.getKnots()
                .containsKey(
                    knots.get(0)
                        .getId()));

        final Knot deleted = knots.get(1);
        graph.deleteKnot(deleted);
        final Set<Set<PortRef>> expected = new HashSet<>(before);
        expected.removeIf(
            link -> deleted.getPorts()
                .containsAll(link));
        assertEquals(expected, linksOf(graph));
    }

    @ParameterizedTest
    @MethodSource("seeds")
    void savedKnotsLoadWithTheirPortsAndLinks(final long seed) throws Exception {
        final Random random = new Random(seed);
        final Graph graph = randomChart(random);
        tieRandomKnots(graph, random);

        final Graph loaded = Serializer.decodeGraph(Serializer.encodeGraph(graph));
        assertEquals(
            graph.getKnots()
                .size(),
            loaded.getKnots()
                .size());
        for (final Knot knot : graph.getKnots()
            .values()) {
            final Knot restored = loaded.getKnots()
                .get(knot.getId());
            assertEquals(knot.getPorts(), restored.getPorts());
        }
        assertEquals(linksOf(graph), linksOf(loaded));
    }

    @Test
    void oneSidedKnotHasNoLinks() throws Exception {
        final Graph graph = chartOf(2);
        final Knot knot = new Knot();
        final List<Node> nodes = new ArrayList<>(
            graph.getNodes()
                .values());
        graph.tieKnot(knot, List.of(output(nodes.get(0), 0), output(nodes.get(1), 0)));

        assertTrue(
            graph.getEdges()
                .isEmpty());
        assertEquals(
            2,
            knot.getPorts()
                .size());
    }

    @Test
    void tyingAPortOfAnotherKnotMergesTheKnots() throws Exception {
        final Graph graph = chartOf(3);
        final List<Node> nodes = new ArrayList<>(
            graph.getNodes()
                .values());
        final Knot first = new Knot();
        graph.tieKnot(first, List.of(output(nodes.get(0), 0), input(nodes.get(1), 0)));
        final Knot second = new Knot();
        graph.tieKnot(second, List.of(input(nodes.get(2), 1), input(nodes.get(1), 0)));

        assertFalse(
            graph.getKnots()
                .containsKey(first.getId()));
        assertSame(second, graph.findKnot(output(nodes.get(0), 0)));
        assertKnotInvariants(graph);
    }

    @Test
    void untyingTheLastPortRemovesTheKnot() throws Exception {
        final Graph graph = chartOf(1);
        final Node node = graph.getNodes()
            .firstEntry()
            .getValue();
        final Knot knot = new Knot();
        graph.tieKnot(knot, List.of(output(node, 0)));
        graph.untiePort(knot, output(node, 0));

        assertTrue(
            graph.getKnots()
                .isEmpty());
    }

    @Test
    void removedNodeLeavesItsKnotsAndAnEmptyKnotGoes() throws Exception {
        final Graph graph = chartOf(2);
        final List<Node> nodes = new ArrayList<>(
            graph.getNodes()
                .values());
        final Knot shared = new Knot();
        graph.tieKnot(shared, List.of(output(nodes.get(0), 0), input(nodes.get(1), 0)));
        final Knot alone = new Knot();
        graph.tieKnot(alone, List.of(output(nodes.get(0), 1)));
        graph.removeNode(
            nodes.get(0)
                .getId());

        assertEquals(List.of(input(nodes.get(1), 0)), shared.getPorts());
        assertFalse(
            graph.getKnots()
                .containsKey(alone.getId()));
    }

    @Test
    void portWithRemovedEdgesLeavesItsKnotAndStaysUnlinkedAfterALoad() throws Exception {
        final Graph graph = chartOf(2);
        final List<Node> nodes = new ArrayList<>(
            graph.getNodes()
                .values());
        final Knot knot = new Knot();
        final PortRef removed = input(nodes.get(1), 0);
        graph.tieKnot(knot, List.of(output(nodes.get(0), 0), removed, input(nodes.get(1), 1)));
        graph.removeEdges(
            nodes.get(1)
                .getId(),
            true,
            index -> index == 0);

        final Graph loaded = Serializer.decodeGraph(Serializer.encodeGraph(graph));
        assertNull(loaded.findKnot(removed));
        assertEquals(Set.of(Set.of(output(nodes.get(0), 0), input(nodes.get(1), 1))), linksOf(loaded));
    }

    @Test
    void loadLinksTheMissingPairsOfAKnot() throws Exception {
        final Graph graph = chartOf(2);
        final List<Node> nodes = new ArrayList<>(
            graph.getNodes()
                .values());
        final Knot knot = new Knot();
        graph.tieKnot(knot, List.of(output(nodes.get(0), 0), input(nodes.get(1), 0)));
        final UUID edgeId = graph.getEdges()
            .firstKey();
        graph.removeEdge(edgeId);

        final Graph loaded = Serializer.decodeGraph(Serializer.encodeGraph(graph));
        assertEquals(Set.of(Set.of(output(nodes.get(0), 0), input(nodes.get(1), 0))), linksOf(loaded));
    }

    /**
     * Check that the chart has an edge from each output to each input of a knot, that {@link Graph#listKnotEdges} has
     * those edges, that each edge of {@link Graph#listKnotEdges} is one of those edges, that a port is in one knot, and
     * that each edge of a port in a knot ends in the same knot.
     */
    private static void assertKnotInvariants(final Graph graph) {
        final Set<Set<PortRef>> links = linksOf(graph);
        final Set<PortRef> tied = new HashSet<>();
        for (final Knot knot : graph.getKnots()
            .values()) {
            final List<PortRef> ports = knot.getPorts();
            for (final PortRef port : ports) assertTrue(tied.add(port), "port in two knots");
            int pairs = 0;
            for (final PortRef output : ports) {
                for (final PortRef input : ports) {
                    if (!(!output.input() && input.input())) continue;
                    assertTrue(links.contains(Set.of(output, input)));
                    pairs++;
                }
            }

            final Set<Set<PortRef>> knotLinks = new HashSet<>();
            for (final Edge edge : graph.listKnotEdges(knot)) knotLinks.add(Set.of(edge.getSource(), edge.getTarget()));
            for (final Set<PortRef> link : knotLinks)
                assertTrue(ports.containsAll(link), "edge out of the knot listed");
            assertEquals(pairs, knotLinks.size());
        }

        for (final Set<PortRef> link : links) {
            final List<PortRef> ends = new ArrayList<>(link);
            final Knot first = graph.findKnot(ends.get(0));
            final Knot second = graph.findKnot(ends.get(1));
            if (first != null || second != null) assertSame(first, second, "link out of a knot");
        }
    }

    private static Set<Set<PortRef>> linksOf(final Graph graph) {
        final Set<Set<PortRef>> links = new HashSet<>();
        for (final Edge edge : graph.getEdges()
            .values()) links.add(Set.of(edge.getSource(), edge.getTarget()));
        return links;
    }

    private static Graph randomChart(final Random random) throws Exception {
        final Graph graph = chartOf(2 + random.nextInt(5));
        final List<Node> nodes = new ArrayList<>(
            graph.getNodes()
                .values());
        final int edgeCount = random.nextInt(8);
        for (int k = 0; k < edgeCount; k++) {
            final Node source = nodes.get(random.nextInt(nodes.size()));
            final Node target = nodes.get(random.nextInt(nodes.size()));
            final IntIntPair output = IntIntPair.of(random.nextInt(PORTS_PER_SIDE), 0);
            final IntIntPair input = IntIntPair.of(random.nextInt(PORTS_PER_SIDE), 0);
            graph.addEdge(new Edge(UUID.randomUUID(), source.getId(), target.getId(), output, input));
        }
        return graph;
    }

    private static void tieRandomKnots(final Graph graph, final Random random) {
        final int tieCount = random.nextInt(5);
        for (int k = 0; k < tieCount; k++) graph.tieKnot(pickKnot(graph, random), randomPorts(graph, random));
    }

    private static List<PortRef> randomPorts(final Graph graph, final Random random) {
        final List<Node> nodes = new ArrayList<>(
            graph.getNodes()
                .values());
        final List<PortRef> ports = new ArrayList<>();
        final int portCount = 1 + random.nextInt(3);
        for (int p = 0; p < portCount; p++) {
            final Node node = nodes.get(random.nextInt(nodes.size()));
            final int index = random.nextInt(PORTS_PER_SIDE);
            ports.add(random.nextBoolean() ? input(node, index) : output(node, index));
        }
        return ports;
    }

    private static Knot pickKnot(final Graph graph, final Random random) {
        final List<Knot> knots = new ArrayList<>(
            graph.getKnots()
                .values());
        final boolean isNew = knots.isEmpty() || random.nextBoolean();
        return isNew ? new Knot() : knots.get(random.nextInt(knots.size()));
    }

    private static PortRef input(final Node node, final int index) {
        return new PortRef(node.getId(), index, true);
    }

    private static PortRef output(final Node node, final int index) {
        return new PortRef(node.getId(), index, false);
    }

    private static Graph chartOf(final int nodeCount) throws Exception {
        final Graph graph = new Graph("knots");
        for (int k = 0; k < nodeCount; k++) graph.addNode(unavailableNode());
        return graph;
    }

    private static Node unavailableNode() throws Exception {
        final Node node = new Node(
            UUID.randomUUID(),
            "missing",
            0,
            0,
            GtnhFlowLoader.defaultProfile(),
            Recipe.RecipeId.of(null, "test", List.of()),
            RecipeContext.builder()
                .build());
        set(node, "selectedProfile", null);
        set(node, "initialized", true);
        return node;
    }

    private static void set(final Node node, final String field, final Object value) throws Exception {
        final Field declared = Node.class.getDeclaredField(field);
        declared.setAccessible(true);
        declared.set(node, value);
    }
}
