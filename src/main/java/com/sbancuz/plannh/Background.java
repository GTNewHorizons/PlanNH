package com.sbancuz.plannh;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;

import com.google.common.util.concurrent.ThreadFactoryBuilder;

/** Runs work on daemon worker threads named {@code plannh-worker-N}, and runs tasks on the client thread. */
public final class Background {

    private final ExecutorService workers = Executors.newCachedThreadPool(
        new ThreadFactoryBuilder().setNameFormat("plannh-worker-%d")
            .setDaemon(true)
            .build());

    public Executor getWorkers() {
        return workers;
    }

    /**
     * {@code onClientTick} gets the result of {@code work}, or the exception that {@code work} threw. An exception that
     * {@code onClientTick} throws is logged.
     */
    public <T> void runOnWorkerThenClient(final Supplier<T> work,
        final BiConsumer<? super T, ? super Throwable> onClientTick) {
        runOnWorker(work).handleAsync((result, failure) -> {
            onClientTick.accept(result, failure);
            return null;
        }, this::runOnClientTick)
            .exceptionally(failure -> {
                PlanNH.LOG.error("background.client_tick.failed", failure);
                return null;
            });
    }

    public <T> CompletableFuture<T> runOnWorker(final Supplier<T> work) {
        return CompletableFuture.supplyAsync(work, workers);
    }

    public void runOnClientTick(final Runnable task) {
        // func_152344_a queues the task for the client thread
        Minecraft.getMinecraft()
            .func_152344_a(task);
    }
}
