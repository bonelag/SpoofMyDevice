# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in /sdk/tools/proguard/proguard-android.txt

# Keep the bootstrap boundary and reflected runtime entry
-keep class com.devicespooflab.hooks.ModuleEntry { *; }
-keep class com.devicespooflab.hooks.ModuleEntry$* { *; }
-keep class com.devicespooflab.hooks.MainHook { *; }

# Keep all hook classes
-keep class com.devicespooflab.hooks.hooks.** { *; }

# Keep utility classes
-keep class com.devicespooflab.hooks.utils.** { *; }
