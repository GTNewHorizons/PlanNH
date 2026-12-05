package com.sbancuz.plannh.gui.common;

import java.util.OptionalInt;
import java.util.function.IntConsumer;

import net.minecraft.client.Minecraft;

import lombok.Getter;

/**
 * A number that the player steps with the mouse wheel. {@link #getValue} returns the number of the last step until
 * {@link #commitIfDue} passes the number to the plan edit. {@link #commitIfDue} waits until the player stops scrolling,
 * so a burst of steps is one undo step and one solve.
 */
public final class ScrollPreview {

    private final IntConsumer commit;
    @Getter
    private OptionalInt value = OptionalInt.empty();
    private long dueMillis;

    public ScrollPreview(final IntConsumer commit) {
        this.commit = commit;
    }

    public void preview(final int next) {
        final long QUIET_MILLIS = 200;
        value = OptionalInt.of(next);
        dueMillis = Minecraft.getSystemTime() + QUIET_MILLIS;
    }

    public void commitIfDue() {
        if (Minecraft.getSystemTime() < dueMillis) return;
        commitNow();
    }

    public void commitNow() {
        if (value.isEmpty()) return;
        final int next = value.getAsInt();
        value = OptionalInt.empty();
        commit.accept(next);
    }
}
