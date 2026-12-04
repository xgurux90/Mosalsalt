# R8 shrinks and optimises the app's own code too (smaller download, faster code). Crash
# reports stay readable: the "Read a crash report" workflow decodes them with the mapping
# file of each release. The app uses no reflection of its own; manifest entries (activity,
# widget, workers, screensaver) are kept by the build itself.
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod, SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization: the generated serializers are reached through each class's
# companion (the library ships the same rules; kept here as well to be safe).
-keepclassmembers @kotlinx.serialization.Serializable class app.mosalsalat.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class app.mosalsalat.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class app.mosalsalat.**
-keepclassmembers class <1>$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}

# YouTube player: the web page calls back into these through a JavaScript bridge.
-keep class com.pierfrancescosoffritti.androidyoutubeplayer.** { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Optional TLS providers OkHttp looks for at runtime.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# WorkManager opens its Room database by reflection (WorkDatabase_Impl's empty constructor).
# Since the Android Gradle Plugin 9, R8 removes that constructor unless told to keep it, and the
# shrunk app then crashes at start.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
