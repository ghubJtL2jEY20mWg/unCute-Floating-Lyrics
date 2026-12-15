package com.example.media

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.example.lyrics.DetectedNotificationSource
import com.example.lyrics.IcyRadioMonitor
import com.example.lyrics.PlaybackTimelineController

/**
 * Listens to active MediaSessions and ongoing media/radio notifications so the user can
 * follow either "Currently Playing" or any specific app notification, using real track
 * duration & playback position whenever available (and falling back to a track-change
 * timer when duration is missing, such as internet radio streams).
 */
class LyricsNotificationListener : NotificationListenerService() {

  private var mediaSessionManager: MediaSessionManager? = null
  private val activeCallbacks = mutableMapOf<MediaController, MediaController.Callback>()
  private var sessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
  private var isConnected = false

  override fun onListenerConnected() {
    super.onListenerConnected()
    isConnected = true
    instance = this
    setupMediaSessionMonitoring()
    refreshAllSources()
  }

  override fun onListenerDisconnected() {
    super.onListenerDisconnected()
    isConnected = false
    if (instance === this) instance = null
    teardownMediaSessionMonitoring()
  }

  override fun onDestroy() {
    super.onDestroy()
    isConnected = false
    if (instance === this) instance = null
    teardownMediaSessionMonitoring()
  }

  override fun onNotificationPosted(sbn: StatusBarNotification?) {
    refreshAllSources()
  }

  override fun onNotificationRemoved(sbn: StatusBarNotification?) {
    refreshAllSources()
  }

  private fun setupMediaSessionMonitoring() {
    val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
    mediaSessionManager = manager
    val component = ComponentName(this, LyricsNotificationListener::class.java)

    val listener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
      attachCallbacks(controllers.orEmpty())
      refreshAllSources()
    }
    sessionsListener = listener

    runCatching {
      manager.addOnActiveSessionsChangedListener(listener, component)
      val initial = manager.getActiveSessions(component)
      attachCallbacks(initial)
    }
  }

  private fun teardownMediaSessionMonitoring() {
    sessionsListener?.let { listener ->
      runCatching { mediaSessionManager?.removeOnActiveSessionsChangedListener(listener) }
    }
    sessionsListener = null
    detachAllCallbacks()
  }

  private fun attachCallbacks(controllers: List<MediaController>) {
    val currentSet = controllers.toSet()
    val toRemove = activeCallbacks.keys.filter { it !in currentSet }
    toRemove.forEach { controller ->
      activeCallbacks.remove(controller)?.let { cb ->
        runCatching { controller.unregisterCallback(cb) }
      }
    }

    controllers.forEach { controller ->
      if (controller.packageName == packageName) return@forEach
      if (activeCallbacks.containsKey(controller)) return@forEach

      val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
          refreshAllSources()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
          refreshAllSources()
        }

        override fun onSessionDestroyed() {
          activeCallbacks.remove(controller)
          refreshAllSources()
        }
      }
      runCatching {
        controller.registerCallback(callback)
        activeCallbacks[controller] = callback
      }
    }
  }

  private fun detachAllCallbacks() {
    activeCallbacks.forEach { (controller, cb) ->
      runCatching { controller.unregisterCallback(cb) }
    }
    activeCallbacks.clear()
  }

  fun refreshAllSources() {
    if (!isConnected) return
    val sourcesByPkg = linkedMapOf<String, DetectedNotificationSource>()

    // 1. Collect active MediaSessions first (richest metadata: duration + exact playback position)
    val component = ComponentName(this, LyricsNotificationListener::class.java)
    val controllers = runCatching {
      mediaSessionManager?.getActiveSessions(component).orEmpty()
    }.getOrDefault(emptyList())

    controllers.forEach { controller ->
      val pkg = controller.packageName ?: return@forEach
      if (pkg == packageName) return@forEach
      val meta = controller.metadata
      val pb = controller.playbackState

      val rawTitle = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
        ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        ?: ""
      val rawArtist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
        ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
        ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        ?: ""
      val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
      val durationMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L

      val parsedPair = normalizeTitleAndArtist(rawTitle, rawArtist)
      val state = pb?.state ?: PlaybackState.STATE_NONE
      val isPlaying = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
      val positionMs = pb?.position?.takeIf { it >= 0L } ?: -1L
      val speed = pb?.playbackSpeed?.takeIf { it > 0f } ?: 1f
      val updateTime = pb?.lastPositionUpdateTime?.takeIf { it > 0L } ?: SystemClock.elapsedRealtime()

      val existing = sourcesByPkg[pkg]
      val label = resolveAppLabel(pkg, null)
      if (existing == null || (isPlaying && !existing.isPlaying) || (parsedPair.first.isNotBlank() && existing.title.isBlank())) {
        sourcesByPkg[pkg] = DetectedNotificationSource(
          id = pkg,
          packageName = pkg,
          appLabel = label,
          rawTitle = rawTitle.trim(),
          rawArtist = rawArtist.trim(),
          title = parsedPair.first,
          artist = parsedPair.second,
          album = album,
          durationMs = durationMs,
          positionMs = positionMs,
          isPlaying = isPlaying,
          playbackSpeed = speed,
          positionUpdateTimeMs = updateTime,
          hasMediaSession = true
        )
      }
    }

    // 2. Collect media-output notifications only (EXTRA_MEDIA_SESSION or MediaStyle template)
    val notifications = runCatching { activeNotifications.orEmpty() }.getOrDefault(emptyArray())
    notifications.forEach { sbn ->
      val pkg = sbn.packageName ?: return@forEach
      if (pkg == packageName) return@forEach
      val notification = sbn.notification ?: return@forEach
      val extras = notification.extras ?: return@forEach

      val template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
      val isMediaOutputNotification = extras.containsKey(Notification.EXTRA_MEDIA_SESSION) ||
        template.contains("MediaStyle", ignoreCase = true)
      if (!isMediaOutputNotification) return@forEach

      val nTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
      val nText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
      val nSub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
      val appLabel = resolveAppLabel(pkg, notification)

      val existing = sourcesByPkg[pkg]
      val rawTextField = nText.ifBlank { nSub }
      if (existing != null) {
        val updatedLabel = if (existing.appLabel == pkg || existing.appLabel.isBlank()) appLabel else existing.appLabel
        if (existing.title.isBlank() && (nTitle.isNotBlank() || rawTextField.isNotBlank())) {
          val parsed = normalizeTitleAndArtist(nTitle, rawTextField)
          sourcesByPkg[pkg] = existing.copy(
            appLabel = updatedLabel,
            rawTitle = nTitle,
            rawArtist = rawTextField,
            title = parsed.first,
            artist = parsed.second
          )
        } else if (updatedLabel != existing.appLabel) {
          sourcesByPkg[pkg] = existing.copy(appLabel = updatedLabel)
        }
      } else if (nTitle.isNotBlank() || rawTextField.isNotBlank()) {
        val parsed = normalizeTitleAndArtist(nTitle, rawTextField)
        sourcesByPkg[pkg] = DetectedNotificationSource(
          id = pkg,
          packageName = pkg,
          appLabel = appLabel,
          rawTitle = nTitle,
          rawArtist = rawTextField,
          title = parsed.first,
          artist = parsed.second,
          album = nSub,
          durationMs = 0L,
          positionMs = -1L,
          isPlaying = true,
          playbackSpeed = 1f,
          positionUpdateTimeMs = SystemClock.elapsedRealtime(),
          hasMediaSession = extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        )
      }
    }

    val ordered = sourcesByPkg.values.sortedWith(
      compareByDescending<DetectedNotificationSource> { it.isPlaying }
        .thenByDescending { it.hasMediaSession }
        .thenBy { it.appLabel.lowercase() }
    )
    PlaybackTimelineController.onNotificationSourcesUpdated(ordered)
  }

  private fun normalizeTitleAndArtist(rawTitle: String, rawArtist: String): Pair<String, String> {
    val cleanTitle = rawTitle.trim()
    val cleanArtist = rawArtist.trim()
    if (cleanArtist.isNotBlank()) return cleanTitle to cleanArtist
    if (cleanTitle.isBlank()) return "" to ""
    val parsed = IcyRadioMonitor.parseArtistAndTitle(cleanTitle, "Media Output")
    return if (parsed != null) {
      parsed.title to parsed.artist
    } else {
      cleanTitle to ""
    }
  }

  private fun resolveAppLabel(pkg: String, notification: Notification?): String {
    // 1. Standard PackageManager lookup (enabled on Android 11+ via <queries> in AndroidManifest)
    val fromPm = resolveAppLabelForContext(this, pkg)
    if (fromPm != null) return fromPm

    // 2. Fallback: Android attaches sender ApplicationInfo inside Notification.extras["android.appInfo"]
    val fromNotif = notification?.extras?.let { extras ->
      runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          extras.getParcelable("android.appInfo", ApplicationInfo::class.java)
        } else {
          @Suppress("DEPRECATION")
          extras.getParcelable<ApplicationInfo>("android.appInfo")
        }
        info?.let { packageManager.getApplicationLabel(it).toString().trim() }
          ?.takeIf { it.isNotBlank() && it != pkg }
      }.getOrNull()
    }
    if (fromNotif != null) return fromNotif

    return formatPackageFallback(pkg)
  }

  companion object {
    @Volatile
    private var instance: LyricsNotificationListener? = null

    fun resolveAppLabelForContext(context: Context, pkg: String): String? {
      if (pkg.isBlank()) return null
      return runCatching {
        val pm = context.packageManager
        val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
        } else {
          @Suppress("DEPRECATION")
          pm.getApplicationInfo(pkg, 0)
        }
        pm.getApplicationLabel(appInfo).toString().trim().takeIf { it.isNotBlank() }
      }.getOrNull()
    }

    fun formatPackageFallback(pkg: String): String {
      return pkg.substringAfterLast('.')
        .replace('_', ' ')
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        .ifBlank { pkg }
    }

    fun isEnabled(context: Context): Boolean {
      return NotificationManagerCompat.getEnabledListenerPackages(context)
        .contains(context.packageName)
    }

    fun requestRefresh() {
      instance?.refreshAllSources()
    }
  }
}
