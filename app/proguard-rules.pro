# R8 / ProGuard rules for Floating Lyrics (minified buildType)

-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn kotlin.annotations.**

# Keep custom Android Views and services
-keep class com.example.overlay.OutlinedTextView { *; }
-keep class com.example.overlay.LyricsOverlayService { *; }
-keep class com.example.media.LyricsNotificationListener { *; }
