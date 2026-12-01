package com.sbancuz.plannh;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.sbancuz.plannh.data.flowchart.balancer.Budget;

/**
 * {@link Budget#split} shares the cancel flag of a budget. {@code LiveBalance} cancels a solve on an edit.
 */
class BudgetTest {

    @Test
    void cancellingAnyBudgetOfASplitChainSpendsTheWholeChain() {
        final Random random = new Random(7);
        final List<Long> lengths = new ArrayList<>(List.of(0L, 1L, 3_600_000L));
        for (int i = 0; i < 64; i++) lengths.add(1 + (long) random.nextInt(3_600_000));

        for (final long millis : lengths) {
            final List<Budget> chain = new ArrayList<>(List.of(Budget.of(millis)));
            final int splits = random.nextInt(4);
            for (int i = 0; i < splits; i++) chain.add(
                chain.getLast()
                    .split(millis));

            chain.get(random.nextInt(chain.size()))
                .cancel();

            for (final Budget budget : chain) {
                assertTrue(budget.expired(), "a budget of " + millis + " ms outlived the cancel of its chain");
            }
        }
    }

    @Test
    void anUncancelledBudgetLastsUntilItsDeadline() {
        final Budget budget = Budget.of(3_600_000);
        final Budget split = budget.split(3_600_000);

        assertFalse(budget.expired());
        assertFalse(split.expired());
    }
}
