# SMD startup deferral, 2026-11-14

SpoofMyDevice 2.0.6 applied identity synchronously during application creation/attach. The direct-file cache had a 100 ms wait deadline, but the same callback could still register property/Build hooks, load native libraries and install broader hooks while application or class-loader locks were held. The final change removes that early execution path entirely.

## Final SMD behavior

- Package loading checks primary-application identity, actual UID, package/process protection, application flags and fresh original boot properties. A process loaded before `sys.boot_completed=1` and `init.svc.bootanim=stopped` retains real identity until a later process start.
- `Application.attach` only registers the validated main-thread Application instance and context. No configuration initialization, cache loading, wait or identity installation runs in this callback.
- A successful `Instrumentation.callApplicationOnCreate` completion must belong to that same primary Application and package. After both lifecycle events, `ApplicationHookCoordinator` queues the initial configuration request exactly once on the main handler. A missing/failed completion keeps identity inactive.
- ConfigManager class initialization, preferences/direct-file/provider transport and complete virtual-file preparation run on the worker after that request. Hook callbacks never wait for this worker. The pre-creation/pre-attach hooks and synchronous startup-cache wait are removed from MainHook.
- Once a complete snapshot is ready, all Build/property, broader Java and native identity installation runs through the main handler with fresh boot/process/thread checks. Native/platform setup uses the physical SDK, then assigned Build values are applied. Native startup inherits an existing SDK bypass and initial/worker publications share the installation monitor.
- Companion activation also resolves/hooks its UI classes only after its successful Application.onCreate. Host-ShadowHook compatibility, SDK cap, process protections, streaming subprocess behavior, valid-unassignment restoration and configuration coalescing remain intact.

This intentionally gives application startup real values until deferred installation. Values an app already cached in its constructor, Application.onCreate or early providers can remain physical. The profile schema, assignments, scope, presets, native C++ binaries and version 2.0.6 / code 14 are preserved.

## Host validation

Run `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug`. Six coordinator regressions cover loading only after successful creation, rejecting snapshots before creation, rejecting an unvalidated attach, coalescing repeated lifecycle events, cancelling queued work when boot readiness changes, and keeping physical SDK discovery/restoration on successful or failed native setup. Final results and APK identity are in [MEMORY.md](../MEMORY.md).

Final validation passed in 41 seconds: 93 tests / 20 suites, zero failures/errors/skips, lint zero errors / 121 warnings. `release/SpoofMyDevice-2.0.6-post-create-fix.apk` has SHA-256 `3b3d6146edd972336c245fa2a664eadd2e73fe6819def222df1b87b7da96f96c` and verified v2 signing. All twelve native-library hashes match the baseline. Compiled bytecode and packaged DEX corroborate removal of the pre-creation identity/cache-wait path.

## Device trial and evidence boundary

The first candidate retained early Build/property identity and moved complete installation only after attach. Its host checks passed (92 tests / 20 suites, lint zero errors / 121 warnings), but its single user-authorized soft reboot reproduced the prolonged logo/black screen. It must not be described as a successful device repair.

That failed trial installed SHA-256 `c04f375d74f2d574ba712295659129b0b2f5e764642af0f089fd12a3872f7d95`. KernelSU restarted userspace while retaining kernel boot ID `eb74461b-7967-4dc7-9c37-49252214b147`. After 75.5 seconds the observer saw ready boot properties and new Zygote/system_server/SurfaceFlinger/launcher PIDs `5668` / `6215` / `5666` / `6800`. Module, profiles and scope stayed unchanged. The user still observed a black screen with a working notification shade, and captured PNGs were black. Ready properties alone did not establish usable UI.

Bounded stack/window/map observations are retained for diagnosis, with no System UI or other module/configuration repair applied. REA process-list Evidence `ev_5a931ef9fb1ead36ce6c33cab5d14a396b123b2e706ddfabe3c6a34ea5829b67` records the current process inventory, with artifact identity unavailable. Ordinary debuggerd/ADB captures are separate evidence. The reported device-wide cause remains unproven.

The final source removes early Build/property execution as well as the complete early installer. A second, explicitly authorized root installation and soft reboot still reproduced the black UI after 76.5 seconds to boot-property/core-process readiness. The final installed APK hash, enabled SMD and profiles/scope were preserved. Both reboot grants have now been consumed.

The final APK's initial deployment attempt returned `INSTALL_FAILED_ABORTED: User rejected permissions` from Android's installer. The user then explicitly requested root installation, which succeeded after device-side hash verification. No installer setting or safeguard was changed.

Actual final-code hook order was verified in Device Info HW after the second trial: primary attach at 17:41:59.613 +07:00, successful Application.onCreate completion at .714, worker profile read at .740, native installation at .859 and property hooks at .936. The companion also logged the new lifecycle completion path. This validates the SMD deferral behavior, not a successful device-wide boot repair.

A comparison that temporarily disables only SMD for one reboot and restores its enabled state afterward is prepared, with exact APK/profile/scope checks and no automatic restart retry. It requires fresh user authorization; no module toggle or third reboot has been performed.

Ignored `build/boot-logo-followup-2026-11-14/` retains baseline profiles/scopes, read-only command/hash ledgers, logs, screenshots, one-shot trial marker and samples, ordinary native backtraces, REA evidence export, host reports and APK signature/packaging records. The earlier three successful reboot trials cover the older artifact documented in [the November 6 validation](boot-safety-validation-2026-11-06.md).

## Continued investigation, 18:07–18:14 +07:00

Fresh captures revalidated the exact final installed APK, enabled SMD, two profiles/two assignments and user-0 scope limited to Shopee and Device Info HW. Kernel boot ID and Zygote/system_server/SurfaceFlinger/System UI/launcher PIDs remain those from the second authorized trial. Both before/after capture sets passed six state-preservation checks, with no capture errors.

The initial new PNG was taken with the display asleep and is not evidence of a failed awake UI. Following ordinary screen wake, a second PNG shows a rendered status bar and an otherwise black screen while PowerManager reports Awake and WindowManager reports screen fully on. WindowManager's drawing-complete flags become true after `Keyguard drawn timeout`; they do not corroborate a rendered keyguard.

The awake System UI dump reports:

- `KeyguardViewMediator`: `mSystemReady=false`, `mBootCompleted=true`, `mShowing=true`, `mInputRestricted=true`.
- `KeyguardStateController`: `mShowing=false`.
- NotificationShade owns window focus while Device Info HW is the focused activity.

These are observed disagreements among display/keyguard states. They do not identify the cause or establish that SMD or another module caused the failed soft reboot. No settings, credentials, System UI code or other module was changed. Two ordinary screen wakes were the only device actions in this continuation.

The continued SMD source audit found no additional configuration/native execution before the validated primary Application completion in the current production entry paths. Fresh core/System UI/launcher mapping searches matched neither the installed SMD APK path nor SMD/native-backend names. Mapping searches are bounded and cannot exclude anonymous mappings or a framework/module-loader interaction. The available evidence does not justify another speculative production change or APK build.

| Question | Evidence boundary | Status |
| --- | --- | --- |
| Does the final SMD code defer identity installation? | Current source and the previously observed Device Info HW post-onCreate hook order | Verified for that path |
| Does an awake UI still fail? | Fresh PNG, power/window dumps and keyguard timeout log | Status bar renders; screen body remains black |
| Why are keyguard readiness/showing states inconsistent? | Dumped state only; no confirmed failing call path | Unresolved |
| Does removing SMD from a soft-reboot trial change the result? | Prepared comparison; no new reboot authorization yet | Pending |

The prepared SMD-only comparison now captures System UI PID/state, power/activity state and a screenshot after ordinary wake. It preserves shell-producer failure through the base64 transport, keeps graphical assessment explicitly pending, and records verification/errors during module restoration, including uncertain enable responses. Exclusive markers prevent a repeated reboot.

Ten offline workflow regressions passed with all device calls replaced by fakes. Renewed live read-only preflight passed ten checks, including module/APK/profile/scope preservation, absent execution markers, independent kernel-ID agreement and harmless transport checks. These do not constitute a third device trial. The requested new approval covers temporarily disabling only SMD for user 0, exactly one KernelSU soft reboot, capture, and restoration of the original enabled state.

Evidence remains under ignored `continued-readonly-1/`, `continued-awake-1/`, `comparison-workflow-tests-2/`, `comparison-workflow-test-2.log` and `smd-disabled-comparison-continued-preflight.json` in the existing investigation directory. The complete REA process observation is exported as `continued-readonly-1/rea-process-evidence.json`, Evidence `ev_9ab43f6612ee64476309ec891893ff24e5b80e6b66b4deb33fde2966f0641694`; artifact identity remains unavailable for that observation. No native analysis/debugger session was opened through REA.
