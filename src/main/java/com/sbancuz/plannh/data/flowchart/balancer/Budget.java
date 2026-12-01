package com.sbancuz.plannh.data.flowchart.balancer;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A wall-clock ceiling shared by every model in one solve, so separate entry points can budget
 * independently. Passed around rather than held statically; optional stages skip themselves once it
 * is spent, and the non-optional ones get a workable slice even if that overshoots.
 *
 * <p>
 * {@link #expired} returns true after {@link #cancel} on this budget or on another budget of the same {@link #split}
 * chain.
 */
public final class Budget {

    private final long deadlineMillis;
    private final AtomicBoolean cancelled;

    private Budget(final long deadlineMillis, final AtomicBoolean cancelled) {
        this.deadlineMillis = deadlineMillis;
        this.cancelled = cancelled;
    }

    public static Budget of(final long millis) {
        return new Budget(System.currentTimeMillis() + millis, new AtomicBoolean());
    }

    public Budget split(final long millis) {
        return new Budget(System.currentTimeMillis() + millis, cancelled);
    }

    public void cancel() {
        cancelled.set(true);
    }

    public boolean isCancelled() {
        return cancelled.get();
    }

    public long remaining() {
        if (cancelled.get()) return 0;
        return Math.max(0, deadlineMillis - System.currentTimeMillis());
    }

    public boolean expired() {
        return remaining() <= 0;
    }
}
