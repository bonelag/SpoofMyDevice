# Boot-safe identity coherence investigation

Date: 2026-11-14 (Asia/Saigon).

## Problem and required boundary

The user confirms that the bootstrap candidate now boots normally. Device Info HW nevertheless displays Samsung SM-S938B alongside the physical iQOO marketing name, MediaTek SoC classification, components and build description. Repair the scoped application's identity readers while preserving the bootstrap that keeps identity/configuration/native/UI runtime types out of LSPosed's early module-loading path.

No further device reboot, Zygote restart or system-service restart is authorized. Preserve the user's current profiles, assignments, LSPosed scopes, enabled modules, installed application data and unrelated changes. Validate changes with host regressions, exact artifact inspection and scoped app relaunches.

## Established observations

- The bootstrap trial used APK SHA-256 `6887ed074dff9f79c70409295693f3b7802fed252d8bcba9bdb620bdfcdd7f2d`, reached readiness in 32.6 seconds and passed all six preservation/runtime checks. Its saved PNG visibly renders keyguard, clock, wallpaper and a notification. The user independently confirms normal startup.
- A fresh read-only REA process observation has Evidence ID `ev_1f59c0d2accfb0426441aa1a97c2af2d9913b5b193bea8847637c9a16c56c304`. Device Info HW is running as PID 16296. Core process IDs differ from the recorded trial; historical state is not a live baseline.
- Current bootstrap loading, runtime configuration and full identity installation occupy separate main-queue/worker stages after successful primary Application creation.
- Existing ordinary JADX output shows DeviceInfoApplication.onCreate initializing identity caches and worker scans before returning. Its marketing-name reader caches vendor properties, and its platform detection seeds later SoC/component parsing. This is a timing hypothesis until bound to the current APK and observed runtime.

## Work in progress

Revalidate current profile switches and selected values, bind decompiled reader paths to the installed target APK, compare cache population with actual hook-installation timestamps, and implement the smallest scoped repair that preserves the successful bootstrap boundary. Keep static observations, runtime observations and inferences separate.
