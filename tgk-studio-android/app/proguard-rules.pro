# Keep Kotlinx Serialization route objects used by Navigation Compose
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class * {
    public static kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.tgk.studio.core.ui.navigation.TgkRoute** { *; }
-keep,includedescriptorclasses class com.tgk.studio.domain.model.** { *; }

# Keep AppAuth PKCE redirect handling and Tink Android Keystore crypto providers
-keep class net.openid.appauth.** { *; }
-keep class com.google.crypto.tink.** { *; }

# Strip debug/verbose Log calls in signed release builds (SecureStructuredLogger still scrubs all messages)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}

# Shizuku "strong clean" calls a private method by reflection
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
