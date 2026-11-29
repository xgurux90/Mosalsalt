# R8 optimises the libraries (Compose in particular is much faster with it), while
# the app's own classes stay as they are: they are small and some are read by
# kotlinx.serialization and the manifest.
-keep class app.mosalsalat.** { *; }
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod

# YouTube player: the web page calls back into these through a JavaScript bridge.
-keep class com.pierfrancescosoffritti.androidyoutubeplayer.** { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Optional TLS providers OkHttp looks for at runtime.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
