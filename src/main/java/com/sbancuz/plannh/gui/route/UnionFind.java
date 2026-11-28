package com.sbancuz.plannh.gui.route;

/** Disjoint sets of the ints from 0 to {@code size - 1}. Each set starts with one member. */
public final class UnionFind {

    private final int[] parent;

    public UnionFind(final int size) {
        parent = new int[size];
        for (int member = 0; member < size; member++) parent[member] = member;
    }

    /** Join the set of {@code member} into the set of {@code into}. The root of {@code into} is the joined root. */
    public void union(final int member, final int into) {
        final int root = find(member);
        parent[root] = find(into);
    }

    /** @return the root of the set of {@code member} */
    public int find(final int member) {
        int root = member;
        while (parent[root] != root) {
            // path halving
            parent[root] = parent[parent[root]];
            root = parent[root];
        }
        return root;
    }
}
