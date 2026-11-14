package com.devicespooflab.hooks.utils;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Configuration IPC and live identity reloads start after the primary Application.onCreate returns. */
public final class ApplicationHookCoordinator {
    private final BooleanSupplier allowed;
    private final Consumer<Runnable> post;
    private final Runnable loadConfig;
    private final Runnable runtimeHooks;
    private final AtomicBoolean loadStarted = new AtomicBoolean();
    private volatile boolean attached;
    private volatile boolean created;

    public ApplicationHookCoordinator(BooleanSupplier allowed, Consumer<Runnable> post,
                                      Runnable loadConfig, Runnable runtimeHooks) {
        this.allowed = Objects.requireNonNull(allowed);
        this.post = Objects.requireNonNull(post);
        this.loadConfig = Objects.requireNonNull(loadConfig);
        this.runtimeHooks = Objects.requireNonNull(runtimeHooks);
    }

    public void applicationAttached() {
        attached = true;
        queueConfigLoad();
    }

    public void applicationCreated() {
        created = true;
        queueConfigLoad();
    }

    private void queueConfigLoad() {
        if (!attached || !created || !loadStarted.compareAndSet(false, true)) return;
        post.accept(() -> {
            if (allowed.getAsBoolean()) loadConfig.run();
        });
    }

    public void snapshotReady() {
        post.accept(() -> {
            // Recheck boot/process/thread eligibility when the queued work actually runs.
            if (attached && created && allowed.getAsBoolean()) runtimeHooks.run();
        });
    }
}
