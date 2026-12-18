# R8 / ProGuard rules for Floating Lyrics (minified buildType)

-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn kotlin.annotations.**

# Keep custom Android Views and services
-keep class com.uncute.floatinglyrics.overlay.OutlinedTextView { *; }
-keep class com.uncute.floatinglyrics.overlay.LyricsOverlayService { *; }
-keep class com.uncute.floatinglyrics.media.LyricsNotificationListener { *; }
