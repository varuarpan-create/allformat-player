# XPlayer clone - ProGuard rules.
# Media3 ships its own consumer rules; nothing extra is required for it.

# Keep the playback service (referenced from the manifest and SessionToken).
-keep class com.allformat.player.playback.PlaybackService { *; }

# Kotlin coroutines
-dontwarn kotlinx.coroutines.**
