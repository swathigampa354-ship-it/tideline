# Room
-keep class app.tideline.cleaner.data.local.db.** { *; }
# Billing
-keep class com.android.billingclient.api.** { *; }
# Keep media models used by Coil/Media3 via reflection-free but safe
-keepclassmembers class app.tideline.cleaner.data.model.** { *; }
# Strip logging in release
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
    public static *** i(...);
}
