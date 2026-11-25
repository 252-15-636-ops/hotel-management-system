package com.hotelmanagement.thread;

import javafx.application.Platform;
import javafx.concurrent.Task;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Runs slow work (database calls, reports, exports) on a small pool of daemon threads, and delivers
 * the result back on the JavaFX Application Thread. This is the only place that starts worker
 * threads for the UI, so the threading rule from ADR-0001 holds across the application.
 */
public final class TaskRunner {

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "hms-worker");
        t.setDaemon(true);
        return t;
    });

    private TaskRunner() {
    }

    /**
     * @param work      runs on a worker thread; must not touch JavaFX nodes
     * @param onSuccess runs on the FX thread with the result
     * @param onError   runs on the FX thread with the failure
     */
    public static <T> void run(Callable<T> work, Consumer<T> onSuccess, Consumer<Throwable> onError) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return work.call();
            }
        };
        task.setOnSucceeded(e -> onSuccess.accept(task.getValue()));
        task.setOnFailed(e -> onError.accept(task.getException()));
        POOL.execute(task);
    }

    /** Runs a job on the FX thread from any thread. Used for notifications from the scheduler. */
    public static void onFx(Runnable action) {
        Platform.runLater(action);
    }

    public static void shutdown() {
        POOL.shutdownNow();
    }
}
