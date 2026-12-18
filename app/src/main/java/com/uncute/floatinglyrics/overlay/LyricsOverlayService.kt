package com.uncute.floatinglyrics.overlay

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.uncute.floatinglyrics.MainActivity
import com.uncute.floatinglyrics.R
import com.uncute.floatinglyrics.data.OverlaySettings
import com.uncute.floatinglyrics.data.OverlayTextAlign
import com.uncute.floatinglyrics.data.SettingsRepository
import com.uncute.floatinglyrics.lyrics.LyricsSessionState
import com.uncute.floatinglyrics.lyrics.PlaybackTimelineController
import com.uncute.floatinglyrics.lyrics.TrackMetadata
import com.uncute.floatinglyrics.media.LyricsNotificationListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.system.exitProcess

/**
 * Single-process foreground service hosting the lightweight native Android View floating lyrics bar.
 */
class LyricsOverlayService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private lateinit var windowManager: WindowManager
  private lateinit var settingsRepository: SettingsRepository

  private var rootContainer: FrameLayout? = null
  private var contentRow: LinearLayout? = null
  private var textColumn: LinearLayout? = null
  private val lineViews = mutableListOf<OutlinedTextView>()
  private var closeButton: ImageButton? = null

  private var layoutParams: WindowManager.LayoutParams? = null
  private var currentSettings: OverlaySettings = OverlaySettings()
  private var currentSession: LyricsSessionState = PlaybackTimelineController.state.value
  private var isDragging = false

  private val mediaBroadcastReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
      if (intent == null) return
      // When NotificationListenerService is active and either a specific app is pinned or
      // it is already tracking an active MediaSession/notification, ignore legacy broadcasts
      // so stripped AVRCP/scrobble extras don't overwrite full notification text.
      if (LyricsNotificationListener.isEnabled(applicationContext) &&
        (currentSettings.selectedNotificationPackage.isNotBlank() ||
          PlaybackTimelineController.state.value.activeNotificationPackage != null)
      ) {
        return
      }

      val action = intent.action ?: return

      val isPlayingExtra = when {
        intent.hasExtra("playing") -> intent.getBooleanExtra("playing", true)
        intent.hasExtra("playstate") -> intent.getBooleanExtra("playstate", true)
        intent.hasExtra("isPlaying") -> intent.getBooleanExtra("isPlaying", true)
        else -> null
      }

      val track = intent.getStringExtra("track")
        ?: intent.getStringExtra("track_name")
        ?: intent.getStringExtra("title")
      val artist = intent.getStringExtra("artist")
        ?: intent.getStringExtra("artist_name")
        ?: ""
      val album = intent.getStringExtra("album") ?: ""
      val durationMs = when {
        intent.hasExtra("length") -> intent.getLongExtra("length", 0L)
        intent.hasExtra("duration") -> intent.getLongExtra("duration", 0L)
        else -> 0L
      }
      val positionMs = when {
        intent.hasExtra("position") -> intent.getLongExtra("position", -1L)
        intent.hasExtra("playbackPosition") -> intent.getLongExtra("playbackPosition", -1L)
        else -> -1L
      }

      if (!track.isNullOrBlank()) {
        PlaybackTimelineController.onSongChanged(
          track = TrackMetadata(
            title = track.trim(),
            artist = artist.trim(),
            album = album.trim(),
            durationMs = durationMs,
            detectedFrom = "Player Broadcast"
          ),
          autoPlay = isPlayingExtra ?: true,
          initialPositionMs = positionMs
        )
      } else if (isPlayingExtra != null && (action.contains("playstate", ignoreCase = true) ||
          action.contains("playbackstate", ignoreCase = true))
      ) {
        PlaybackTimelineController.onExternalPlaybackStateChanged(isPlayingExtra)
      }
    }
  }

  private var receiverRegistered = false

  override fun onCreate() {
    super.onCreate()
    windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    settingsRepository = SettingsRepository(applicationContext)
    createNotificationChannel()
    registerMediaBroadcasts()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        stopSelf()
        return START_NOT_STICKY
      }

      ACTION_EXIT_APP -> {
        unregisterMediaBroadcasts()
        removeOverlayView()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
          stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
          @Suppress("DEPRECATION")
          stopForeground(true)
        }
        stopSelf()
        exitApp(applicationContext)
        return START_NOT_STICKY
      }

      ACTION_TOGGLE_CLICK_THROUGH -> {
        serviceScope.launch {
          settingsRepository.updateClickThrough(!currentSettings.clickThrough)
        }
        return START_STICKY
      }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
      stopSelf()
      return START_NOT_STICKY
    }

    startAsForeground(buildNotification(currentSession))
    PlaybackTimelineController.setOverlayRunning(true)
    LyricsNotificationListener.requestRebindIfNeeded(applicationContext)
    LyricsNotificationListener.requestRefresh()

    if (rootContainer == null) {
      attachOverlayView()
      observeState()
    }

    return START_STICKY
  }

  override fun onDestroy() {
    super.onDestroy()
    PlaybackTimelineController.setOverlayRunning(false)
    unregisterMediaBroadcasts()
    removeOverlayView()
    serviceScope.cancel()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun startAsForeground(notification: Notification) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        CHANNEL_ID,
        getString(R.string.overlay_channel_name),
        NotificationManager.IMPORTANCE_LOW
      ).apply {
        description = getString(R.string.overlay_channel_desc)
        setShowBadge(false)
      }
      val nm = getSystemService(NotificationManager::class.java)
      nm.createNotificationChannel(channel)
    }
  }

  private fun buildNotification(session: LyricsSessionState): Notification {
    val openIntent = PendingIntent.getActivity(
      this,
      0,
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
      },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val stopIntent = PendingIntent.getService(
      this,
      1,
      Intent(this, LyricsOverlayService::class.java).apply { action = ACTION_STOP },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val clickThroughIntent = PendingIntent.getService(
      this,
      2,
      Intent(this, LyricsOverlayService::class.java).apply { action = ACTION_TOGGLE_CLICK_THROUGH },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val exitAppIntent = PendingIntent.getService(
      this,
      3,
      Intent(this, LyricsOverlayService::class.java).apply { action = ACTION_EXIT_APP },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val subtitle = session.currentTrack?.displayHeader ?: getString(R.string.overlay_notif_idle)

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_lyrics_note)
      .setContentTitle(getString(R.string.overlay_notif_title))
      .setContentText(subtitle)
      .setContentIntent(openIntent)
      .setOngoing(true)
      .setSilent(true)
      .addAction(0, getString(R.string.overlay_action_toggle_click_through), clickThroughIntent)
      .addAction(0, getString(R.string.overlay_action_stop), stopIntent)
      .addAction(0, getString(R.string.overlay_action_exit_app), exitAppIntent)
      .build()
  }

  private fun updateNotification(session: LyricsSessionState) {
    val nm = getSystemService(NotificationManager::class.java)
    nm.notify(NOTIFICATION_ID, buildNotification(session))
  }

  private fun registerMediaBroadcasts() {
    if (receiverRegistered) return
    val filter = IntentFilter().apply {
      addAction("com.android.music.metachanged")
      addAction("com.android.music.playstatechanged")
      addAction("com.spotify.music.metadatachanged")
      addAction("com.spotify.music.playbackstatechanged")
      addAction("com.htc.music.metachanged")
      addAction("fm.last.android.metachanged")
      addAction("com.amazon.mp3.metachanged")
      addAction("com.miui.player.metachanged")
      addAction("com.sonyericsson.music.metachanged")
      addAction("com.samsung.sec.android.MusicPlayer.metachanged")
      addAction("com.andrew.apollo.metachanged")
      addAction("com.maxmpz.audioplayer.TRACK_CHANGED")
      addAction("com.apple.android.music.metachanged")
    }
    ContextCompat.registerReceiver(
      this,
      mediaBroadcastReceiver,
      filter,
      ContextCompat.RECEIVER_EXPORTED
    )
    receiverRegistered = true
  }

  private fun unregisterMediaBroadcasts() {
    if (!receiverRegistered) return
    runCatching { unregisterReceiver(mediaBroadcastReceiver) }
    receiverRegistered = false
  }

  @SuppressLint("ClickableViewAccessibility")
  private fun attachOverlayView() {
    val display = DisplayMetricsHelper.getDisplayBounds(this)
    val clamped = currentSettings.clamped(display.widthDp)
    val widthPx = DisplayMetricsHelper.dpToPx(this, clamped.widthDp.toFloat())
    val heightPx = DisplayMetricsHelper.dpToPx(this, clamped.heightDp.toFloat())

    val initialX = if (clamped.isHorizontallyCentered) {
      ((display.widthPx - widthPx) / 2).coerceAtLeast(0)
    } else {
      clamped.positionX.coerceIn(0, (display.widthPx - widthPx).coerceAtLeast(0))
    }
    val initialY = clamped.positionY.coerceIn(0, (display.heightPx - heightPx).coerceAtLeast(0))

    val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
      @Suppress("DEPRECATION")
      WindowManager.LayoutParams.TYPE_PHONE
    }

    val params = WindowManager.LayoutParams(
      widthPx,
      heightPx,
      windowType,
      computeWindowFlags(clamped.clickThrough),
      PixelFormat.TRANSLUCENT
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      x = initialX
      y = initialY
      alpha = 1.0f
    }
    layoutParams = params

    val root = FrameLayout(this).apply {
      clipChildren = true
      clipToPadding = true
      isHapticFeedbackEnabled = true
    }

    val row = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.TOP
      clipChildren = true
      clipToPadding = true
      layoutParams = FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT
      )
    }

    val col = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.TOP
      clipChildren = true
      clipToPadding = true
      layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
    }

    lineViews.clear()
    repeat(OverlaySettings.MAX_LINES + 1) {
      val tv = OutlinedTextView(this)
      col.addView(
        tv,
        LinearLayout.LayoutParams(
          LinearLayout.LayoutParams.MATCH_PARENT,
          LinearLayout.LayoutParams.WRAP_CONTENT
        )
      )
      lineViews.add(tv)
    }

    row.addView(col)

    val closeBtn = ImageButton(this).apply {
      setImageResource(R.drawable.ic_overlay_close)
      scaleType = ImageView.ScaleType.CENTER_INSIDE
      background = null
      contentDescription = getString(R.string.overlay_close_cd)
      setOnClickListener { stopSelf() }
    }

    root.addView(row)
    root.addView(closeBtn)

    rootContainer = root
    contentRow = row
    textColumn = col
    closeButton = closeBtn

    setupDragAndTap(root)
    applyVisualsAndLayout(clamped, currentSession, updateWindow = false)

    windowManager.addView(root, params)
    updateCloseButtonTouchDelegate()
  }

  private fun removeOverlayView() {
    rootContainer?.let { view ->
      runCatching { windowManager.removeView(view) }
    }
    rootContainer = null
    contentRow = null
    textColumn = null
    lineViews.clear()
    closeButton = null
    layoutParams = null
  }

  private fun observeState() {
    var lastNotifHeader: String? = null
    serviceScope.launch {
      combine(
        settingsRepository.settingsFlow,
        PlaybackTimelineController.state
      ) { settings, session -> settings to session }
        .collect { (settings, session) ->
          currentSettings = settings
          currentSession = session
          PlaybackTimelineController.applySettings(settings)

          if (!isDragging) {
            applyVisualsAndLayout(settings, session, updateWindow = true)
          } else {
            applyTextOnly(settings, session)
          }

          val header = session.currentTrack?.displayHeader
          if (header != lastNotifHeader) {
            lastNotifHeader = header
            updateNotification(session)
          }
        }
    }
  }

  private fun computeWindowFlags(clickThrough: Boolean): Int {
    var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
      WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
    if (clickThrough) {
      flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    }
    return flags
  }

  private fun applyVisualsAndLayout(
    rawSettings: OverlaySettings,
    session: LyricsSessionState,
    updateWindow: Boolean
  ) {
    val root = rootContainer ?: return
    val row = contentRow ?: return
    val col = textColumn ?: return
    val closeBtn = closeButton ?: return
    val params = layoutParams ?: return

    val display = DisplayMetricsHelper.getDisplayBounds(this)
    val settings = rawSettings.clamped(display.widthDp)
    val isCompact = settings.heightDp < OverlaySettings.COMPACT_HEIGHT_THRESHOLD_DP
    val removeLineGap = settings.heightDp < OverlaySettings.NO_GAP_HEIGHT_THRESHOLD_DP

    // Top-align multi-line rows so shorter heights clip cleanly at the bottom instead of clipping the top line
    row.gravity = if (isCompact) Gravity.CENTER_VERTICAL else Gravity.TOP
    col.gravity = if (isCompact) Gravity.CENTER_VERTICAL else Gravity.TOP
    col.layoutParams = LinearLayout.LayoutParams(
      0,
      if (isCompact) LinearLayout.LayoutParams.WRAP_CONTENT else LinearLayout.LayoutParams.MATCH_PARENT,
      1f
    )

    // 1. Background: pure black (#000000) with configurable opacity (5%..100%) + corner roundness (0..28dp), no border
    val opacityFraction = settings.opacityPercent / 100f
    val bgAlpha = (opacityFraction * 255f).roundToInt().coerceIn(13, 255)
    val bgDrawable = GradientDrawable().apply {
      shape = GradientDrawable.RECTANGLE
      setColor(Color.argb(bgAlpha, 0, 0, 0))
      cornerRadius = DisplayMetricsHelper.dpToPxFloat(
        this@LyricsOverlayService,
        settings.cornerRadiusDp.toFloat()
      )
    }
    root.background = bgDrawable

    // 2. Minimal padding so text fills the overlay cleanly without borders hiding text
    val verticalPadDp = if (isCompact) 0f else 2f
    val leftPadDp = 3f
    val rightPadDp = if (settings.clickThrough) 3f else 20f

    row.setPadding(
      DisplayMetricsHelper.dpToPx(this, leftPadDp),
      DisplayMetricsHelper.dpToPx(this, verticalPadDp),
      DisplayMetricsHelper.dpToPx(this, rightPadDp),
      DisplayMetricsHelper.dpToPx(this, verticalPadDp)
    )

    // 3. Close button: 26dp top-right normal, 22x18dp vertically centered in compact, hidden in click-through
    if (settings.clickThrough) {
      closeBtn.visibility = View.GONE
    } else {
      closeBtn.visibility = View.VISIBLE
      val btnW = DisplayMetricsHelper.dpToPx(this, if (isCompact) 22f else 26f)
      val btnH = DisplayMetricsHelper.dpToPx(this, if (isCompact) 18f else 26f)
      val marginTopPx = if (isCompact) 0 else DisplayMetricsHelper.dpToPx(this, 2f)
      val marginEndPx = DisplayMetricsHelper.dpToPx(this, 2f)
      closeBtn.layoutParams = FrameLayout.LayoutParams(btnW, btnH).apply {
        gravity = if (isCompact) (Gravity.CENTER_VERTICAL or Gravity.END) else (Gravity.TOP or Gravity.END)
        topMargin = marginTopPx
        marginEnd = marginEndPx
      }
      val iconPad = DisplayMetricsHelper.dpToPx(this, if (isCompact) 2f else 5f)
      closeBtn.setPadding(iconPad, iconPad, iconPad, iconPad)
    }

    // 4. Text lines & alignment & gap
    applyTextOnly(settings, session, isCompact = isCompact, removeLineGap = removeLineGap)

    // 5. WindowManager dimensions, flags, and horizontal-center preservation
    val targetWidthPx = DisplayMetricsHelper.dpToPx(this, settings.widthDp.toFloat())
      .coerceAtMost(display.widthPx)
    val targetHeightPx = DisplayMetricsHelper.dpToPx(this, settings.heightDp.toFloat())
      .coerceAtMost(display.heightPx)

    params.width = targetWidthPx
    params.height = targetHeightPx
    params.flags = computeWindowFlags(settings.clickThrough)
    params.alpha = 1.0f

    val maxX = (display.widthPx - targetWidthPx).coerceAtLeast(0)
    val maxY = (display.heightPx - targetHeightPx).coerceAtLeast(0)
    params.x = if (settings.isHorizontallyCentered) {
      maxX / 2
    } else {
      settings.positionX.coerceIn(0, maxX)
    }
    params.y = settings.positionY.coerceIn(0, maxY)

    if (updateWindow && root.isAttachedToWindow) {
      runCatching { windowManager.updateViewLayout(root, params) }
      updateCloseButtonTouchDelegate()
    }
  }

  private fun applyTextOnly(
    rawSettings: OverlaySettings,
    session: LyricsSessionState,
    isCompact: Boolean = rawSettings.heightDp < OverlaySettings.COMPACT_HEIGHT_THRESHOLD_DP,
    removeLineGap: Boolean = rawSettings.heightDp < OverlaySettings.NO_GAP_HEIGHT_THRESHOLD_DP
  ) {
    val verticalGravity = if (isCompact) Gravity.CENTER_VERTICAL else Gravity.TOP
    val gravity = when (rawSettings.textAlign) {
      OverlayTextAlign.LEFT -> Gravity.START or verticalGravity
      OverlayTextAlign.CENTER -> Gravity.CENTER_HORIZONTAL or verticalGravity
      OverlayTextAlign.RIGHT -> Gravity.END or verticalGravity
    }
    val textAlignment = when (rawSettings.textAlign) {
      OverlayTextAlign.LEFT -> View.TEXT_ALIGNMENT_VIEW_START
      OverlayTextAlign.CENTER -> View.TEXT_ALIGNMENT_CENTER
      OverlayTextAlign.RIGHT -> View.TEXT_ALIGNMENT_VIEW_END
    }

    val track = session.currentTrack
    val titleArtistHeader = if (rawSettings.showTitleArtistFirstLine && track != null) {
      if (track.artist.isNotBlank()) "${track.title} - ${track.artist}" else track.title
    } else {
      ""
    }
    val showHeaderLine = titleArtistHeader.isNotBlank()

    val baseLines = session.displayLines
    val lyricLines = if (showHeaderLine &&
      session.activeLineIndex < 0 &&
      track != null &&
      baseLines.firstOrNull()?.equals(track.title, ignoreCase = true) == true
    ) {
      baseLines.drop(1)
    } else {
      baseLines
    }

    val lines = if (showHeaderLine) listOf(titleArtistHeader) + lyricLines else lyricLines
    val activeRowIdx = if (showHeaderLine) {
      val shifted = if (session.activeLineIndex < 0) 0 else session.activeRowIndex + 1
      shifted.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
    } else {
      session.activeRowIndex.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
    }
    val activeText = lines.getOrNull(activeRowIdx).orEmpty().ifBlank { "unCute Floating Lyrics" }
    val nextText = lines.getOrNull(activeRowIdx + 1).orEmpty()

    if (isCompact) {
      val primaryView = lineViews.firstOrNull() ?: return
      primaryView.visibility = View.VISIBLE
      primaryView.gravity = gravity
      primaryView.textAlignment = textAlignment
      primaryView.setTextSize(TypedValue.COMPLEX_UNIT_SP, rawSettings.titleSizeSp)

      if (showHeaderLine) {
        val lyricSnippet = if (session.activeLineIndex >= 0) activeText else nextText
        if (lyricSnippet.isNotBlank() && lyricSnippet != titleArtistHeader) {
          val combined = SpannableStringBuilder().apply {
            append(titleArtistHeader)
            append(" — ")
            append(lyricSnippet)
          }
          primaryView.text = combined
        } else {
          primaryView.text = titleArtistHeader
        }
      } else if (rawSettings.lineCount >= 2 && nextText.isNotBlank()) {
        val combined = SpannableStringBuilder().apply {
          append(activeText)
          append(" — ")
          append(nextText)
        }
        primaryView.text = combined
      } else {
        primaryView.text = activeText
      }

      for (i in 1 until lineViews.size) {
        lineViews[i].visibility = View.GONE
      }
    } else {
      val requestedLines = if (showHeaderLine) rawSettings.lineCount + 1 else rawSettings.lineCount
      val visibleCount = requestedLines.coerceIn(1, lineViews.size)
      val gapPx = if (removeLineGap || visibleCount > 2) {
        0
      } else {
        DisplayMetricsHelper.dpToPx(this, 2f)
      }

      for (i in lineViews.indices) {
        val tv = lineViews[i]
        val lineText = lines.getOrNull(i).orEmpty()
        val isHeaderRow = showHeaderLine && i == 0
        val isLeadingPlaceholder = !isHeaderRow && i < activeRowIdx && lineText.isBlank()
        val shouldShow = i < visibleCount && (isHeaderRow || i == activeRowIdx || lineText.isNotBlank() || isLeadingPlaceholder)
        if (shouldShow) {
          tv.visibility = View.VISIBLE
          tv.gravity = gravity
          tv.textAlignment = textAlignment
          // All lyric lines use the same even font size
          tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, rawSettings.titleSizeSp)
          tv.text = when {
            isLeadingPlaceholder -> " "
            i == activeRowIdx && lineText.isBlank() -> activeText
            else -> lineText
          }
          val lp = (tv.layoutParams as? LinearLayout.LayoutParams)
            ?: LinearLayout.LayoutParams(
              LinearLayout.LayoutParams.MATCH_PARENT,
              LinearLayout.LayoutParams.WRAP_CONTENT
            )
          lp.topMargin = if (i == 0) 0 else gapPx
          tv.layoutParams = lp
        } else {
          tv.visibility = View.GONE
        }
      }
    }
  }

  private fun updateCloseButtonTouchDelegate() {
    val root = rootContainer ?: return
    val closeBtn = closeButton ?: return
    root.post {
      if (closeBtn.visibility != View.VISIBLE) {
        root.touchDelegate = null
        return@post
      }
      val hitRect = Rect()
      closeBtn.getHitRect(hitRect)
      val extraPx = DisplayMetricsHelper.dpToPx(this, 10f)
      hitRect.top -= extraPx
      hitRect.bottom += extraPx
      hitRect.left -= extraPx
      hitRect.right += extraPx
      root.touchDelegate = TouchDelegate(hitRect, closeBtn)
    }
  }

  @SuppressLint("ClickableViewAccessibility")
  private fun setupDragAndTap(root: FrameLayout) {
    val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
    val snapThresholdPx = DisplayMetricsHelper.dpToPx(this, 18f)

    var downRawX = 0f
    var downRawY = 0f
    var startX = 0
    var startY = 0
    var movedBeyondSlop = false
    var snappedHoriz = false
    var snappedVert = false

    root.setOnTouchListener { view, event ->
      val params = layoutParams ?: return@setOnTouchListener false
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          downRawX = event.rawX
          downRawY = event.rawY
          startX = params.x
          startY = params.y
          movedBeyondSlop = false
          isDragging = false
          val display = DisplayMetricsHelper.getDisplayBounds(this)
          val centerX = (display.widthPx - params.width) / 2
          val centerY = (display.heightPx - params.height) / 2
          snappedHoriz = abs(params.x - centerX) <= snapThresholdPx
          snappedVert = abs(params.y - centerY) <= snapThresholdPx
          true
        }

        MotionEvent.ACTION_MOVE -> {
          val dx = (event.rawX - downRawX).roundToInt()
          val dy = (event.rawY - downRawY).roundToInt()
          if (!movedBeyondSlop && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
            movedBeyondSlop = true
            isDragging = true
          }

          if (movedBeyondSlop) {
            val display = DisplayMetricsHelper.getDisplayBounds(this)
            val maxX = (display.widthPx - params.width).coerceAtLeast(0)
            val maxY = (display.heightPx - params.height).coerceAtLeast(0)
            var nextX = (startX + dx).coerceIn(0, maxX)
            var nextY = (startY + dy).coerceIn(0, maxY)

            val centerX = maxX / 2
            val centerY = maxY / 2

            val nearCenterX = abs(nextX - centerX) <= snapThresholdPx
            if (nearCenterX) {
              nextX = centerX
              if (!snappedHoriz) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
              }
            }
            snappedHoriz = nearCenterX

            val nearCenterY = abs(nextY - centerY) <= snapThresholdPx
            if (nearCenterY) {
              nextY = centerY
              if (!snappedVert) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
              }
            }
            snappedVert = nearCenterY

            params.x = nextX
            params.y = nextY
            runCatching { windowManager.updateViewLayout(root, params) }
          }
          true
        }

        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
          if (movedBeyondSlop) {
            isDragging = false
            val finalX = params.x
            val finalY = params.y
            val centeredHoriz = snappedHoriz
            serviceScope.launch {
              settingsRepository.updatePosition(finalX, finalY, centeredHoriz)
            }
          } else if (event.actionMasked == MotionEvent.ACTION_UP) {
            openMainActivity()
          }
          true
        }

        else -> false
      }
    }
  }

  private fun openMainActivity() {
    val launch = Intent(this, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
    startActivity(launch)
  }

  companion object {
    private const val CHANNEL_ID = "floating_lyrics_overlay_channel"
    private const val NOTIFICATION_ID = 4107

    const val ACTION_START = "com.uncute.floatinglyrics.action.OVERLAY_START"
    const val ACTION_STOP = "com.uncute.floatinglyrics.action.OVERLAY_STOP"
    const val ACTION_EXIT_APP = "com.uncute.floatinglyrics.action.EXIT_APP"
    const val ACTION_TOGGLE_CLICK_THROUGH = "com.uncute.floatinglyrics.action.OVERLAY_TOGGLE_CLICK_THROUGH"

    fun start(context: Context) {
      val intent = Intent(context, LyricsOverlayService::class.java).apply {
        action = ACTION_START
      }
      ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, LyricsOverlayService::class.java))
    }

    fun exitApp(context: Context) {
      val appCtx = context.applicationContext
      PlaybackTimelineController.shutdown()
      LyricsNotificationListener.requestDisconnect()
      runCatching { appCtx.stopService(Intent(appCtx, LyricsOverlayService::class.java)) }
      runCatching {
        val nm = appCtx.getSystemService(NotificationManager::class.java)
        nm?.cancel(NOTIFICATION_ID)
      }
      runCatching {
        val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.appTasks?.forEach { task ->
          runCatching { task.finishAndRemoveTask() }
        }
      }
      Handler(Looper.getMainLooper()).postDelayed({
        Process.killProcess(Process.myPid())
        exitProcess(0)
      }, 120L)
    }
  }
}
