# Preserve generic signatures and annotations for Hilt, Room, and Serialization
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Kotlinx Serialization (AppNavKey routes, DomSelectorConfig, DomSafetyProbe, ExtractedRepostDto)
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault
-dontwarn kotlinx.serialization.json.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class * {
    public static kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.repostzap.app.navigation.AppNavKey$**$$serializer { *; }
-keep,includedescriptorclasses class com.repostzap.core.session.selectors.DomSelectorConfig$$serializer { *; }
-keep,includedescriptorclasses class com.repostzap.core.session.captcha.DomSafetyProbe$$serializer { *; }
-keep,includedescriptorclasses class com.repostzap.core.session.engine.TikTokWebViewSessionEngine$ExtractedRepostDto$$serializer { *; }
-keep class com.repostzap.app.navigation.AppNavKey** { *; }
-keep class com.repostzap.core.session.selectors.DomSelectorConfig { *; }
-keep class com.repostzap.core.session.captcha.DomSafetyProbe { *; }
-keep class com.repostzap.core.session.engine.TikTokWebViewSessionEngine$ExtractedRepostDto { *; }

# Room database & generated implementations
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Hilt / Dagger generated factories
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }

# Coroutines stacktrace trimming in release
-assumenosideeffects class kotlinx.coroutines.DebugKt {
    boolean getASSERTIONS_ENABLED() return false;
    boolean getDEBUG() return false;
    boolean getRECOVER_STACK_TRACES() return false;
}
