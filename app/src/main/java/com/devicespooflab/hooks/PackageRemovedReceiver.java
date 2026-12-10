package com.devicespooflab.hooks;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;

import com.devicespooflab.hooks.data.AppProfileSession;
import com.devicespooflab.hooks.data.AppProfileStore;
import com.devicespooflab.hooks.data.ConfigFileManager;
import com.devicespooflab.hooks.ui.SpoofAppState;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Automatically clears per-app profile assignments (returning the app to unconfigured / no config)
 * when a configured package is uninstalled, while preserving assignments across app updates.
 */
public final class PackageRemovedReceiver extends BroadcastReceiver {

    private static final String TAG = "SpoofMyDevice-PkgRemove";
    private static final ExecutorService CLEANUP_EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "smd-pkg-cleanup");
        thread.setDaemon(true);
        return thread;
    });

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) {
            return;
        }
        String action = intent.getAction();
        if (!Intent.ACTION_PACKAGE_FULLY_REMOVED.equals(action)
            && !Intent.ACTION_PACKAGE_REMOVED.equals(action)) {
            return;
        }
        // App upgrades/reinstalls broadcast ACTION_PACKAGE_REMOVED with EXTRA_REPLACING=true; keep config.
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
            return;
        }
        Uri data = intent.getData();
        String packageName = data == null ? null : data.getSchemeSpecificPart();
        if (packageName == null || packageName.trim().isEmpty()
            || packageName.equals(context.getPackageName())) {
            return;
        }

        final Context appContext = context.getApplicationContext() != null
            ? context.getApplicationContext()
            : context;
        final String removedPackage = packageName.trim();
        final PendingResult pendingResult = goAsync();
        CLEANUP_EXECUTOR.execute(() -> {
            try {
                AppProfileStore store = new AppProfileStore(new ConfigFileManager());
                AppProfileStore.State updated = store.removePackageAssignment(appContext, removedPackage);
                if (updated != null) {
                    AppProfileSession.INSTANCE.update(updated);
                }
                SpoofAppState.invalidateInstalledAppsCache();
            } catch (Throwable error) {
                Log.w(TAG, "Failed to prune uninstalled package config for " + removedPackage, error);
            } finally {
                if (pendingResult != null) {
                    pendingResult.finish();
                }
            }
        });
    }
}
