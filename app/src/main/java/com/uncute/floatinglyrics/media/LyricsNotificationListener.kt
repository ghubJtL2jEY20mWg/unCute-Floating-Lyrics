package com.uncute.floatinglyrics.media

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.uncute.floatinglyrics.lyrics.DetectedNotificationSource
import com.uncute.floatinglyrics.lyrics.IcyRadioMonitor
import com.uncute.floatinglyrics.lyrics.MetadataExtractor
import com.uncute.floatinglyrics.lyrics.PlaybackTimelineController
import java.util.concurrent.ConcurrentHashMap

data class MediaControlCapabilities(
  val canRemoteSeek: Boolean = false,
  val canPlayPause: Boolean = false,
  val canSkipPrevious: Boolean = false,
  val canSkipNext: Boolean = false,
  val prefersStop: Boolean = false
)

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
    controllersByPkg.clear()
    teardownMediaSessionMonitoring()
  }

  override fun onDestroy() {
    super.onDestroy()
    isConnected = false
    if (instance === this) instance = null
    controllersByPkg.clear()
    teardownMediaSessionMonitoring()
  }

  override fun onNotificationPosted(sbn: StatusBarNotification?) {
    if (sbn?.packageName == packageName) return
    refreshAllSources()
  }

  override fun onNotificationRemoved(sbn: StatusBarNotification?) {
    if (sbn?.packageName == packageName) return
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

    data class SessionSnapshot(
      val sessionTitle: String,
      val sessionArtist: String,
      val sessionAlbum: String,
      val durationMs: Long,
      val positionMs: Long,
      val isPlaying: Boolean,
      val speed: Float,
      val updateTime: Long,
      val actions: Long,
      val controller: MediaController
    )

    data class NotifSnapshot(
      val appLabel: String,
      val nTitle: String,
      val nText: String,
      val nSub: String,
      val hasMediaSessionExtra: Boolean
    )

    val sessionsByPkg = linkedMapOf<String, SessionSnapshot>()
    val notifsByPkg = linkedMapOf<String, NotifSnapshot>()

    // 1. Collect active MediaSessions (duration + exact playback position + metadata)
    val component = ComponentName(this, LyricsNotificationListener::class.java)
    val controllers = runCatching {
      mediaSessionManager?.getActiveSessions(component).orEmpty()
    }.getOrDefault(emptyList())

    controllers.forEach { controller ->
      val pkg = controller.packageName ?: return@forEach
      if (pkg == packageName) return@forEach
      val meta = controller.metadata
      val pb = controller.playbackState

      val sessionTitle = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
        ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        ?: ""
      val sessionArtist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
        ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
        ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        ?: ""
      val sessionAlbum = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
      val durationMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L

      val state = pb?.state ?: PlaybackState.STATE_NONE
      val isPlaying = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
      val positionMs = pb?.position?.takeIf { it >= 0L } ?: -1L
      val speed = pb?.playbackSpeed?.takeIf { it > 0f } ?: 1f
      val updateTime = pb?.lastPositionUpdateTime?.takeIf { it > 0L } ?: SystemClock.elapsedRealtime()
      val actions = pb?.actions ?: 0L

      val existing = sessionsByPkg[pkg]
      if (existing == null || (isPlaying && !existing.isPlaying) ||
        (sessionTitle.isNotBlank() && existing.sessionTitle.isBlank())
      ) {
        sessionsByPkg[pkg] = SessionSnapshot(
          sessionTitle = sessionTitle.trim(),
          sessionArtist = sessionArtist.trim(),
          sessionAlbum = sessionAlbum.trim(),
          durationMs = durationMs,
          positionMs = positionMs,
          isPlaying = isPlaying,
          speed = speed,
          updateTime = updateTime,
          actions = actions,
          controller = controller
        )
      }
    }

    controllersByPkg.clear()
    sessionsByPkg.forEach { (pkg, snapshot) ->
      controllersByPkg[pkg] = snapshot.controller
    }

    // 2. Collect media-output notifications only (must carry a real MediaSession.Token
    //    or belong to an active MediaSession — excludes utility apps like KeePassDX that
    //    only use MediaStyle without a MediaSession for compact notification buttons)
    val notifications = runCatching { activeNotifications.orEmpty() }.getOrDefault(emptyArray())
    notifications.forEach { sbn ->
      val pkg = sbn.packageName ?: return@forEach
      if (pkg == packageName) return@forEach
      val notification = sbn.notification ?: return@forEach
      val extras = notification.extras ?: return@forEach

      val sessionToken = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
        } else {
          @Suppress("DEPRECATION")
          extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
        }
      }.getOrNull()
      val hasValidSessionToken = sessionToken != null
      val isMediaOutputNotification = hasValidSessionToken || sessionsByPkg.containsKey(pkg)
      if (!isMediaOutputNotification) return@forEach

      val nTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
      val rawExtraText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
      val rawBigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
      val nText = when {
        rawBigText.isNotBlank() && rawExtraText.isBlank() -> rawBigText
        rawBigText.length > rawExtraText.length &&
          rawBigText.startsWith(rawExtraText, ignoreCase = true) -> rawBigText
        else -> rawExtraText
      }
      val nSub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
      val appLabel = resolveAppLabel(pkg, notification)

      val existing = notifsByPkg[pkg]
      val shouldReplace = existing == null ||
        (hasValidSessionToken && !existing.hasMediaSessionExtra) ||
        (hasValidSessionToken == existing.hasMediaSessionExtra && (
          (nTitle.isNotBlank() && existing.nTitle.isBlank()) ||
            (nText.length > existing.nText.length && (existing.nText.isBlank() || nText.startsWith(existing.nText, ignoreCase = true)))
          ))
      if (shouldReplace) {
        notifsByPkg[pkg] = NotifSnapshot(
          appLabel = appLabel,
          nTitle = nTitle,
          nText = nText,
          nSub = nSub,
          hasMediaSessionExtra = hasValidSessionToken
        )
      }
    }

    // 3. Merge per package and apply Section 3.A pre-cleaning capture logic
    val allPkgs = linkedSetOf<String>().apply {
      addAll(sessionsByPkg.keys)
      addAll(notifsByPkg.keys)
    }

    val sourcesByPkg = linkedMapOf<String, DetectedNotificationSource>()
    allPkgs.forEach { pkg ->
      val sess = sessionsByPkg[pkg]
      val notif = notifsByPkg[pkg]
      val durationMs = sess?.durationMs ?: 0L
      val resolved = MetadataExtractor.resolvePreferredCaptureFields(
        notifTitle = notif?.nTitle.orEmpty(),
        notifText = notif?.nText.orEmpty(),
        notifSubText = notif?.nSub.orEmpty(),
        sessionTitle = sess?.sessionTitle.orEmpty(),
        sessionArtist = sess?.sessionArtist.orEmpty(),
        sessionAlbum = sess?.sessionAlbum.orEmpty(),
        durationMs = durationMs
      )

      if (resolved.rawTitle.isBlank() && resolved.rawText.isBlank() && sess == null) return@forEach

      val parsedPair = normalizeTitleAndArtist(resolved.rawTitle, resolved.rawText)
      val appLabel = notif?.appLabel?.takeIf { it.isNotBlank() && it != pkg }
        ?: resolveAppLabel(pkg, null)

      val caps = resolveMediaCapabilities(
        actions = sess?.actions ?: 0L,
        durationMs = durationMs,
        hasSession = sess != null
      )

      sourcesByPkg[pkg] = DetectedNotificationSource(
        id = pkg,
        packageName = pkg,
        appLabel = appLabel,
        rawTitle = resolved.rawTitle,
        rawArtist = resolved.rawText,
        rawSubText = resolved.rawSubText,
        title = parsedPair.first,
        artist = parsedPair.second,
        album = resolved.rawSubText,
        durationMs = durationMs,
        positionMs = sess?.positionMs ?: -1L,
        isPlaying = sess?.isPlaying ?: true,
        playbackSpeed = sess?.speed ?: 1f,
        positionUpdateTimeMs = sess?.updateTime ?: SystemClock.elapsedRealtime(),
        hasMediaSession = sess != null || (notif?.hasMediaSessionExtra == true),
        canRemoteSeek = caps.canRemoteSeek,
        canPlayPause = caps.canPlayPause,
        canSkipPrevious = caps.canSkipPrevious,
        canSkipNext = caps.canSkipNext,
        prefersStop = caps.prefersStop
      )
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
    private val controllersByPkg = ConcurrentHashMap<String, MediaController>()

    fun resolveMediaCapabilities(
      actions: Long,
      durationMs: Long,
      hasSession: Boolean
    ): MediaControlCapabilities {
      if (!hasSession) return MediaControlCapabilities()
      val canRemoteSeek = durationMs > 0L && (actions and PlaybackState.ACTION_SEEK_TO) != 0L
      val canSkipPrevious = actions == 0L || (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L
      val canSkipNext = actions == 0L || (actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L
      val prefersStop = (actions and PlaybackState.ACTION_STOP) != 0L &&
        (actions and (PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE)) == 0L
      return MediaControlCapabilities(
        canRemoteSeek = canRemoteSeek,
        canPlayPause = true,
        canSkipPrevious = canSkipPrevious,
        canSkipNext = canSkipNext,
        prefersStop = prefersStop
      )
    }

    private fun resolveController(packageName: String?): MediaController? {
      if (!packageName.isNullOrBlank()) {
        return controllersByPkg[packageName]
      }
      return controllersByPkg.values.firstOrNull { ctrl ->
        val st = ctrl.playbackState?.state
        st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
      } ?: controllersByPkg.values.firstOrNull()
    }

    fun seekTo(packageName: String?, positionMs: Long): Boolean {
      val controller = resolveController(packageName) ?: return false
      val durationMs = controller.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L
      val actions = controller.playbackState?.actions ?: 0L
      if (durationMs <= 0L || (actions and PlaybackState.ACTION_SEEK_TO) == 0L) return false
      return runCatching {
        controller.transportControls.seekTo(positionMs.coerceIn(0L, durationMs))
        true
      }.getOrDefault(false)
    }

    fun togglePlayPause(packageName: String?, fallbackIsPlaying: Boolean): Boolean {
      val controller = resolveController(packageName) ?: return false
      val pb = controller.playbackState
      val actions = pb?.actions ?: 0L
      val isPlayingNow = when (pb?.state) {
        PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING -> true
        PlaybackState.STATE_PAUSED, PlaybackState.STATE_STOPPED -> false
        else -> fallbackIsPlaying
      }
      return runCatching {
        if (isPlayingNow) {
          val prefersStop = (actions and PlaybackState.ACTION_STOP) != 0L &&
            (actions and (PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE)) == 0L
          if (prefersStop) {
            controller.transportControls.stop()
          } else {
            controller.transportControls.pause()
          }
        } else {
          controller.transportControls.play()
        }
        true
      }.getOrDefault(false)
    }

    fun skipToPrevious(packageName: String?): Boolean {
      val controller = resolveController(packageName) ?: return false
      return runCatching {
        controller.transportControls.skipToPrevious()
        true
      }.getOrDefault(false)
    }

    fun skipToNext(packageName: String?): Boolean {
      val controller = resolveController(packageName) ?: return false
      return runCatching {
        controller.transportControls.skipToNext()
        true
      }.getOrDefault(false)
    }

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

    fun requestDisconnect() {
      val listener = instance ?: return
      listener.isConnected = false
      controllersByPkg.clear()
      listener.teardownMediaSessionMonitoring()
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        runCatching { listener.requestUnbind() }
      }
      instance = null
    }

    fun requestRebindIfNeeded(context: Context) {
      if (instance != null) return
      if (!isEnabled(context)) return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        val component = ComponentName(context.applicationContext, LyricsNotificationListener::class.java)
        runCatching { requestRebind(component) }
      }
    }
  }
}
