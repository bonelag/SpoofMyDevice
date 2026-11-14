package com.devicespooflab.hooks.utils;

import java.util.LinkedHashMap;
import java.util.Map;

/** Application caches cannot survive a change of effective device identity. */
public final class ApplicationIdentityEpoch {
    private Map<String, String> applied;
    public boolean accept(Map<String, String> next) {
        boolean changed = applied != null && !applied.equals(next);
        applied = new LinkedHashMap<>(next);
        return changed;
    }
}
