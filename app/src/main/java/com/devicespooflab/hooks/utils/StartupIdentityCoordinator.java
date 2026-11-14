package com.devicespooflab.hooks.utils;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Complete local identity before application code can cache its first reader values. */
public final class StartupIdentityCoordinator {
    private final BooleanSupplier allowed;
    private final BooleanSupplier prepareLocalSnapshot;
    private final Runnable installHooks;
    private boolean attempted;
    private boolean ready;

    public StartupIdentityCoordinator(BooleanSupplier allowed, BooleanSupplier prepareLocalSnapshot, Runnable installHooks) {
        this.allowed = Objects.requireNonNull(allowed);
        this.prepareLocalSnapshot = Objects.requireNonNull(prepareLocalSnapshot);
        this.installHooks = Objects.requireNonNull(installHooks);
    }

    public synchronized boolean prepare() {
        if (!allowed.getAsBoolean()) return false;
        if (ready) return true;
        if (attempted) return false;
        attempted = true;
        if (!prepareLocalSnapshot.getAsBoolean() || !allowed.getAsBoolean()) return false;
        installHooks.run();
        ready = allowed.getAsBoolean();
        return ready;
    }
}
