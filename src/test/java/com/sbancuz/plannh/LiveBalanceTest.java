package com.sbancuz.plannh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.sbancuz.plannh.data.flowchart.Graph;
import com.sbancuz.plannh.data.flowchart.balancer.BalanceMode;
import com.sbancuz.plannh.data.flowchart.balancer.BalanceResult;
import com.sbancuz.plannh.data.flowchart.balancer.Balancer;
import com.sbancuz.plannh.harness.GtnhFlowLoader;

/**
 * Balances solved on a worker thread, read the way the canvas reads them: with one {@link Graph#balance()} per frame.
 */
class LiveBalanceTest {

    private static Graph chart(final String name) {
        return GtnhFlowLoader.load(name)
            .graph();
    }

    /** Calls {@link Graph#balance()} once per millisecond until a solve of the current chart finishes. */
    private static BalanceResult solved(final Graph graph) throws InterruptedException {
        final long TIMEOUT_MILLIS = 60_000;
        final long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
        BalanceResult result = graph.balance();
        while (graph.isBalancing() && System.currentTimeMillis() < deadline) {
            Thread.sleep(1);
            result = graph.balance();
        }
        assertFalse(graph.isBalancing(), "the solve didn't finish");
        return result;
    }

    @Test
    void theFirstAskOfAnAutoChartHasNoQuantitiesAndStartsASolve() {
        final Graph graph = chart("excess_choice");

        final BalanceResult first = graph.balance();

        assertTrue(graph.isBalancing());
        assertInstanceOf(BalanceResult.Fallback.class, first);
        assertEquals(0, first.totalOperations());
    }

    @Test
    void aSolveCancelledBySwitchingChartsStartsAgainOnTheNextAsk() throws InterruptedException {
        final Graph graph = chart("excess_choice");
        graph.balance();

        graph.stopBalancing();

        assertInstanceOf(BalanceResult.Solved.class, solved(graph));
    }

    @Test
    void aSolveOnAWorkerMatchesTheSolveOnTheCallingThread() throws InterruptedException {
        final BalanceResult background = solved(chart("excess_choice"));
        final BalanceResult inline = Balancer.balance(chart("excess_choice"), BalanceMode.AUTO);

        assertInstanceOf(BalanceResult.Solved.class, background);
        assertEquals(
            inline.nodeBalances()
                .keySet(),
            background.nodeBalances()
                .keySet());
        assertEquals(inline.totalOperations(), background.totalOperations(), 1e-6);
    }

    @Test
    void theBalanceStaysUntilTheSolveOfAnEditFinishes() throws InterruptedException {
        final Graph graph = chart("excess_choice");
        final BalanceResult before = solved(graph);
        assertSame(before, graph.balance());

        graph.bumpVersion();

        assertSame(before, graph.balance());
        assertTrue(graph.isBalancing());
    }

    @Test
    void anEditDropsTheAnswerOfTheSolveItCancels() throws InterruptedException {
        final Graph graph = chart("excess_choice");
        graph.balance();

        graph.bumpVersion();

        assertInstanceOf(BalanceResult.Solved.class, solved(graph));
    }

    @Test
    void aChartWithoutASolverIsBalancedOnTheCallingThread() {
        final Graph graph = chart("excess_choice");
        graph.setBalanceMode(BalanceMode.NONE);

        final BalanceResult result = graph.balance();

        assertFalse(graph.isBalancing());
        assertSame(result, graph.balance());
    }
}
