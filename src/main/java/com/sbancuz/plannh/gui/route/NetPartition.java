package com.sbancuz.plannh.gui.route;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

/**
 * The split of edges into nets. Two edges are in one net when a chain of shared terminals joins them, so a fan-out, a
 * fan-in, and a bus of both each route as one tree. Each net is sorted by edge id, and the nets sort by their lowest
 * edge id.
 */
public final class NetPartition {

    private final List<List<EdgeEnds>> nets = new ArrayList<>();

    public NetPartition(final List<EdgeEnds> edges) {
        final Object2IntMap<Terminal> terminalIds = new Object2IntOpenHashMap<>();
        for (final EdgeEnds edge : edges) {
            terminalIds.putIfAbsent(edge.source(), terminalIds.size());
            terminalIds.putIfAbsent(edge.target(), terminalIds.size());
        }

        final UnionFind sets = new UnionFind(terminalIds.size());
        for (final EdgeEnds edge : edges)
            sets.union(terminalIds.getInt(edge.source()), terminalIds.getInt(edge.target()));

        // one list per root
        final List<List<EdgeEnds>> byRoot = new ArrayList<>();
        for (int terminal = 0; terminal < terminalIds.size(); terminal++) byRoot.add(null);
        for (final EdgeEnds edge : edges) {
            final int root = sets.find(terminalIds.getInt(edge.source()));
            if (byRoot.get(root) == null) {
                byRoot.set(root, new ArrayList<>());
                nets.add(byRoot.get(root));
            }
            byRoot.get(root)
                .add(edge);
        }

        // a fixed order of the nets and of the edges in a net, so the routes don't depend on the order of the edges
        for (final List<EdgeEnds> net : nets) net.sort(Comparator.comparingInt(EdgeEnds::id));
        nets.sort(
            Comparator.comparingInt(
                net -> net.get(0)
                    .id()));
    }

    public List<List<EdgeEnds>> nets() {
        return nets;
    }
}
