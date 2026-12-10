# SpoofMyDevice Project Memory

Compact technical reference consolidated on 2026-12-11 (baseline: `main` at `c8560a8`, release `v2.1.2`). Historical Nov-2026 investigations remain archived in `docs/` and ignored `build/` directories.

## Working Rules & Conventions

- **Language**: Write `MEMORY.md` and session-compaction summaries strictly in English; reply to the user in Vietnamese.
- **Maintenance**: Keep only durable technical facts, architecture, invariants, build/test recipes, and current verification state. Merge superseded entries instead of appending duplicate logs.
- **User Shorthand `"up"`**: Bump version (`versionCode` + `versionName` in `app/build.gradle.kts` & `README.md`) -> run Gradle unit tests, lint & release build -> 16KB-align & sign APK with `~/.android/debug.keystore` -> update `MEMORY.md` -> commit & push `origin/main` -> tag `v<versionName>` -> publish GitHub Release with APK + `.sha256`.
- **Device Safety**: Never reboot a connected device, restart Zygote/system services, or wipe/modify user profiles, LSPosed scopes, or app data without fresh explicit authorization. Separate host tests from live device evidence.

## Current Project Baseline

| Item | Value |
| --- | --- |
| Repo / Remote | `F:/Code/SpoofMyDevice` / `https://github.com/bonelag/SpoofMyDevice` |
| Branch / Tag | `main` at `c8560a8` (`v2.1.2`, matching `origin/main`) |
| Package / Namespace | `com.spoofmydevice` / `com.devicespooflab.hooks` |
| Version / Android | `2.1.2` (`versionCode = 17`), minSdk 26, target/compileSdk 37, Java 17 |
| Build Toolchain | Gradle 9.5.0, AGP 9.3.0, Kotlin Compose 2.3.21, NDK 27.0.12077973, CMake 3.22.1 |
| Key Libraries | Material 3 Expressive, Miuix 0.9.4, MaterialKolor, ShadowHook 2.0.1, compile-only Xposed `api-82.jar` (Xposed min API 93) |
| Locales (5) | `values` (en), `values-vi`, `values-ja`, `values-ko`, `values-zh-rCN` |

## Architecture & Critical Invariants

### 1. LSPosed Bootstrap & Boot Safety (Never Break)
- **Entry Isolation (`ModuleEntry`)**: `assets/xposed_init` selects `ModuleEntry` (`IXposedHookLoadPackage`). Must have zero `<clinit>` and zero direct references to deferred runtime, identity, or UI classes (enforced by `ModuleEntryBoundaryTest`). Skips hooking `ContextImpl.createAppContext` and `Instrumentation.newApplication` for `com.spoofmydevice`.
- **Boot & Process Gates (`HookSafetyPolicy`)**: Hooks run only for eligible third-party primary processes (matching package & UID; excluding `FLAG_SYSTEM | FLAG_PERSISTENT | FLAG_UPDATED_SYSTEM_APP`, `android`/`system_server`, `com.android.systemui.*`, zygotes, WebView/Trichrome providers, OEM core services/launchers/IMEs, and root/LSPosed managers). Boot readiness checks 6 original boot/shutdown properties via `XposedBridge.invokeOriginalMethod` (`service.bootanim.exit` is intentionally omitted to avoid SELinux AVC denials). Direct Boot / missing `dataDir` returns passively; `sys.boot_*`, `init.svc.*`, `sys.user.*`, `vold.*`, and `ctl.*` are never spoofed.
- **LSPosed 2.2.1 Obfuscation Compatibility**: `SharedProfileLocation` must receive bytecode-remapped `XSharedPreferences.class` (never string `Class.forName("de.robv.android.xposed.XSharedPreferences")`), scanning static `(String, String) -> File` resolvers with `getFile()` fallback. `directoryForStartup()` avoids synchronous main-thread `new XSharedPreferences(...)`.
- **Startup & Live Transport**: `ContextImpl.createAppContext` (fallback `Instrumentation.newApplication`) loads local JSON via `ConfigManager.loadStartupCache()` before app construction; post-`Application.onCreate` worker handles live `ConfigProvider` / `XSharedPreferences` reloads and `ACTION_CONFIG_CHANGED` / `ACTION_RESTART_APP` broadcasts. Explicit per-app assignment overrides optional default profile; unassigned apps keep real values and restore captured `Build` fields.

### 2. SDK, Caller & Native Compatibility
- **Physical SDK Cap & Leases**: `RuntimeApiLevelPolicy` caps active spoofed SDK at physical runtime API; Safe Mode additionally preserves real Android version metadata per app. `RuntimeSdkScope` uses short ref-counted leases to expose physical SDK during Chromium/WebView and ShadowHook/ByteHook initialization.
- **LSPlant Caller Policy (`IdentityPropertyPolicy`)**: 3-arg `preservePlatformCaller(key, stack, hookedMethodName)` skips `dalvik.system.VMStack`, `LSPHooker_`, obfuscated Xposed frames, and synthetic LSPlant hookers (`lineNumber <= 0`) after `com.devicespooflab.hooks.*` while preserving genuine platform/driver callers.
- **Native Conflict Detection (`NativeRuntimeConflictPolicy`)**: Probes host `ShadowHook` (`libshadowhook.so` / metadata, e.g. Shopee) and Google Play PairIP (`com.pairip.*`, `libpairipcore.so`, e.g. DevCheck) without running host static initializers, automatically skipping `libsmdidentity.so` ShadowHook installation and falling back to Java + Shell spoofing.
- **Native Layer (`app/src/main/cpp/identity.cpp`, `identity_paths.h`)**: Active on eligible ARM64/ARMv7 processes (x86/x86_64 stubs). Enforces recursion guards and `getpid() == owner_pid` fork guard; keeps real bionic `prop_info` handles/serials (never fabricates handles or hooks serials); hooks file/stat/statfs/statvfs/uname/opendir/property/EGL/GL/Vulkan readers plus `libmediandk.so` `AMediaDrm_getPropertyByteArray` (`deviceUniqueId`, backed by process-lifetime `permanent_strings`).

### 3. Identity Engine, Profiles, Presets & UI
- **Unified Identity (`HardwareIdentity`, `ScopedHardwareRuntime`, `IdentityFileCache` v4)**: Shares SoC/CPU topology/frequencies/MIDR, RAM/DDR, proportional `StatFs`/`statfs` storage scaling, SoC-consistent `/sys/class/thermal` virtualization, kernel (`uname`/Java props/`/proc`), sensors, OEM leak masks (Vivo/MediaTek/attenuation aliases), MACs, and Boot ID (`/proc/sys/kernel/random/boot_id`) across Java, Native, and Shell (`RewritingProcess`, `InteractiveShellProcess`, `ShellIdentityScript`).
- **Identifiers (17 fields in Identifiers tab; Firebase explicitly excluded)**:
  - Device/Boot: `ANDROID_ID`, `SERIAL_NUMBER`, `BOOT_ID` (`/proc/sys/kernel/random/boot_id` + `Settings.Global.boot_count`).
  - Telephony/SIM: `IMEI` (multi-vendor realistic TAC pool + Luhn), `MEID`, `IMSI`, `ICCID`, `PHONE_NUMBER`.
  - Ads/Cloud/DRM: `GAID` (`AdvertisingIdHooks`: constructor + `getId` + `isLimitAdTrackingEnabled` + GMS Binder proxies), `OAID` (`OaidHooks`: Vivo `IdProvider`, HMS, Xiaomi `IdProviderImpl`, Samsung `IDeviceIdService`, HeyTap `IOpenID`, MSA `MdidSdkHelper`), `GSF_ID` (Gservices `CursorWrapper`), `MEDIA_DRM_ID` (`deviceUniqueId` Java+Native + deterministic `provisioningUniqueId` Java; `systemId` untouched), `APP_SET_ID`.
  - Network/Bluetooth: `WIFI_MAC`, `WIFI_BSSID`, `WIFI_SSID` (`WifiSsid.fromBytes` on API 33+), `BLUETOOTH_MAC` + `device_name`/`bluetooth_name`/`bluetooth_address` in `SettingsHooks`.
  - **Key-Prefix Rule**: User-editable extra identifier keys MUST use `device.*` prefix (never `network.*`, which `ConfigFileManager.isHardwareProperty` routes into the hardware JSON blob).
- **Storage & Auto-Cleanup**: `AppProfileStore` persists `app_profiles.json` privately and publishes atomically (`AtomicProfileStateWriter`) beside LSPosed `MODE_WORLD_READABLE` prefs (with bounded `LockedProfileStateFile` fallback). `PackageRemovedReceiver` + `PackageManager` reconciliation automatically removes assignments and safe-mode entries for uninstalled packages (ignoring `EXTRA_REPLACING`).
- **Cache-First Presets**: `DevicePresetCatalog` loads local + cached `remote_device_presets.json` instantaneously (with synchronized in-memory cache), triggers non-blocking remote fetch on first run only when cache is empty, and exposes manual Update controls in Settings and Preset Picker.
- **UI & Settings**: Dual Material 3 & MIUIX (`MiuixScreens.kt`, `MiuixSubScreens.kt`, `ProfileEditorScreen.kt`) sharing `SpoofAppState`/`ProfileEditorState`. Includes quick Force-Stop & Launch button on assignment screen (`su` + `ACTION_RESTART_APP`), opt-in `auto_randomize_identifiers` toggle (default `false`; regenerates all 17 identifier fields on new profile creation and every preset switch), and custom emerald-teal adaptive + monochrome launcher icon. Note: MIUIX `CircularProgressIndicator` requires explicit `size` and `strokeWidth` params (not `Modifier.size`).

## Build, Signing & Device Workflows

- **Gradle on Windows (AF_UNIX Workaround Required)**:
  ```powershell
  $jar = 'F:\Code\SpoofMyDevice\build\shopee-startup-2026-11-14\gradle-tcp-selector.jar'
  $jdk = 'D:\Code\REMOTE_DESKTOP\android\jdk21\jdk-21.0.10+7'
  if (-not (Test-Path $jdk)) { $jdk = 'F:\Reserve_Engineer\jdk-21' }
  $env:JAVA_HOME = $jdk; $env:PATH = "$jdk\bin;$env:PATH"
  $env:JAVA_TOOL_OPTIONS = "--add-exports=java.base/sun.nio.ch=ALL-UNNAMED -Xbootclasspath/a:$jar -javaagent:$jar"
  .\gradlew.bat :app:testDebugUnitTest :app:assembleRelease :app:lintDebug --no-daemon
  ```
- **Release APK Alignment & Signing**:
  - Read `sdk.dir` from `local.properties` to locate latest `build-tools` (`zipalign.exe`, `apksigner.bat`, `aapt2.exe`).
  - Align: `zipalign -f -P 16 4` and verify `zipalign -c -P 16 4` (16KB page alignment).
  - Sign v2+v3 (`--v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true`) with `~/.android/debug.keystore` (`androiddebugkey` / `android`, cert SHA-256 `6fd52f5e1da33a135198423d0c8582c787d53ede6da499a3c4841f2b91f216cf`) to support seamless in-place upgrades without losing profiles or LSPosed scope.
- **Host C++ Tests**: `identity_paths_test.cpp` and `native_hook_guard_test.cpp` (MSVC `/std:c++17 /W4`).
- **Live Test Device**: Vivo V2507A (`10AF8601XK003S1`, Android 15 API 35, KernelSU, LSPosed 2.2.1), ADB at `C:\DEV\adb\adb.exe`. KernelSU `su` inserts CR before LF on binary stdout (base64-encode binary transfers). Optional recovery module: `ksu_module/smd_boot_guard`.

## Release History & Verification Summary

| Version | Commit | Highlights | Verification & Artifact |
| --- | --- | --- | --- |
| `v2.0.6` (14) | `5529f0e` | Bootstrap isolation (`ModuleEntry`), Shopee host-ShadowHook compat, locale separation, perf optimization, 43 presets, boot-safety audit, new adaptive/monochrome icon | 125 tests / 0 lint errors |
| `v2.1.0` (15) | `0b7cab4` | LSPosed 2.2.1 obfuscated XSP crash fix, LSPlant `Platform` caller leak fix, `/sys/class/thermal` virtualization, PairIP (`DevCheck`) compat, fresh-install blank-screen fix, Material 3 & MIUIX overhaul, quick Force-Stop & Launch button + centered spinner | 131 tests / 0 lint errors; live-verified on `10AF8601XK003S1` (`Device Info HW` + `DevCheck`, zero crashes) |
| `v2.1.1` (16) | `b53bdbb` | Automatic uninstalled-app profile cleanup (`PackageRemovedReceiver` + PM reconciliation), cache-first offline preset loading + manual Update UI | 136 tests / 0 lint errors |
| `v2.1.2` (17) | `c8560a8` | Opt-in auto-randomize identifiers on new profile/preset switch; OAID, Boot ID/`boot_count`, device/BT name & address, Wi-Fi MAC/BSSID/SSID, BT MAC, Serial in Identifiers tab; hardened GAID & MediaDRM (Java+Native); multi-TAC Luhn IMEI | **141/141 tests**, **0 lint errors**, 4 native ABIs; `release/SpoofMyDevice-2.1.2-release.apk` (`19,221,552` bytes, SHA-256 `99a95609af1f754ef30278b48405ce1a0a521f46881d4edf73bb0d17a8fc9a33`); installed on `10AF8601XK003S1` |

## Known Boundaries

- Raw inline syscalls, hardware-backed Keystore/Play Integrity attestation, and server-side checks are outside module coverage.
- Firebase FID / Analytics spoofing is intentionally excluded per user direction.
- Processes started before `sys.boot_completed=1` require a normal app relaunch to apply spoofing; keep `android`/System UI/launchers/IMEs/persistent apps out of LSPosed scope.
- Host verification does not replace an on-device soft-reboot trial for post-v2.0.6 changes.
