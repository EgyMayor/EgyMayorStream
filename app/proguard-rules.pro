-keep class org.videolan.** { *; }
-keep class com.egymayor.tv.** { *; }
-dontwarn org.videolan.**
-dontwarn com.google.android.exoplayer2.**
-keep class com.google.android.exoplayer2.ext.** { *; }
-keep class com.google.android.exoplayer2.audio.** { *; }
-keep class com.google.android.exoplayer2.decoder.** { *; }
-keep class dev.jdtech.mpv.** { *; }
-keepclassmembers class * { native <methods>; }
-dontwarn kotlin.**

# The Media3 FFmpeg extension is loaded by name at runtime: DefaultRenderersFactory reflects on
# androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer. R8 renamed the extension classes to a/b/c in the release APK,
# so the lookup found nothing, the extension renderer was never built, and AC3/DTS fell through to the platform
# decoder that cannot decode them - which is why a film could play with picture and no sound. The whole extension
# package and its JNI entry points stay exactly as published.
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-keep class org.jellyfin.media3.decoder.ffmpeg.** { *; }
-keep class org.jellyfin.media3.** { *; }
-keepclassmembers class androidx.media3.decoder.ffmpeg.** { native <methods>; }
-dontwarn androidx.media3.decoder.ffmpeg.**
-dontwarn org.jellyfin.**
