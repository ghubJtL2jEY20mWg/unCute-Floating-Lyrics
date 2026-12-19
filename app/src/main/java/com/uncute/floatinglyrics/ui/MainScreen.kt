package com.uncute.floatinglyrics.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.uncute.floatinglyrics.R
import com.uncute.floatinglyrics.media.LyricsNotificationListener
import com.uncute.floatinglyrics.overlay.DisplayMetricsHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MainScreen(viewModel: MainViewModel) {
  val context = LocalContext.current
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val session by viewModel.session.collectAsStateWithLifecycle()
  val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
  val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
  val searchMessage by viewModel.searchMessage.collectAsStateWithLifecycle()
  val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  var selectedTab by rememberSaveable { mutableIntStateOf(0) }

  var hasOverlayPermission by remember {
    mutableStateOf(
      Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
    )
  }
  var hasNotificationPermission by remember {
    mutableStateOf(
      Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    )
  }
  var hasNotificationListenerPermission by remember {
    mutableStateOf(LyricsNotificationListener.isEnabled(context))
  }
  var maxDisplayWidthDp by remember {
    mutableIntStateOf(DisplayMetricsHelper.getDisplayBounds(context).widthDp)
  }

  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    hasOverlayPermission =
      Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
    hasNotificationPermission =
      Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    hasNotificationListenerPermission = LyricsNotificationListener.isEnabled(context)
    maxDisplayWidthDp = DisplayMetricsHelper.getDisplayBounds(context).widthDp
    if (hasNotificationListenerPermission) {
      viewModel.refreshNotificationSources()
    }
  }

  val notifPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) { granted ->
    hasNotificationPermission = granted
  }

  val overlayPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.StartActivityForResult()
  ) {
    hasOverlayPermission =
      Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
  }

  val listenerPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.StartActivityForResult()
  ) {
    hasNotificationListenerPermission = LyricsNotificationListener.isEnabled(context)
    if (hasNotificationListenerPermission) {
      viewModel.refreshNotificationSources()
    }
  }

  val exportJsonLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/json")
  ) { uri ->
    if (uri != null) viewModel.exportSettingsToUri(uri)
  }

  val importJsonLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) viewModel.importSettingsFromUri(uri)
  }

  LaunchedEffect(snackbarMessage) {
    val msg = snackbarMessage ?: return@LaunchedEffect
    snackbarHostState.currentSnackbarData?.dismiss()
    val dismissJob = launch {
      delay(1_000L)
      snackbarHostState.currentSnackbarData?.dismiss()
    }
    snackbarHostState.showSnackbar(
      message = msg,
      duration = SnackbarDuration.Indefinite
    )
    dismissJob.cancel()
    viewModel.clearSnackbar()
  }

  BackHandler(enabled = selectedTab != 0) {
    selectedTab = 0
  }

  val tabItems = listOf(
    Triple(stringResource(R.string.tab_now_playing), R.drawable.ic_lyrics_note, "tab_player"),
    Triple(stringResource(R.string.tab_overlay), R.drawable.ic_tune, "tab_overlay"),
    Triple(stringResource(R.string.tab_search), R.drawable.ic_search, "tab_search")
  )

  BoxWithConstraints(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
  ) {
    val useNavRail = maxWidth >= 600.dp

    Scaffold(
      modifier = Modifier.fillMaxSize(),
      containerColor = MaterialTheme.colorScheme.background,
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      bottomBar = {
        if (!useNavRail) {
          CompactBottomNavBar(
            items = tabItems,
            selectedIndex = selectedTab,
            onSelect = { selectedTab = it }
          )
        }
      }
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding)
      ) {
        if (useNavRail) {
          NavigationRail(
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxHeight()
          ) {
            tabItems.forEachIndexed { idx, (label, iconRes, tag) ->
              NavigationRailItem(
                selected = selectedTab == idx,
                onClick = { selectedTab = idx },
                modifier = Modifier.testTag(tag),
                icon = {
                  Icon(
                    painter = painterResource(iconRes),
                    contentDescription = label,
                    modifier = Modifier.size(20.dp)
                  )
                },
                label = { Text(text = label, style = MaterialTheme.typography.labelMedium) }
              )
            }
          }
        }

        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight(),
          contentAlignment = Alignment.TopCenter
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .widthIn(max = 620.dp)
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            val onToggleOverlayAction: () -> Unit = {
              if (session.overlayRunning) {
                viewModel.stopOverlay()
              } else if (hasOverlayPermission) {
                viewModel.startOverlay()
              } else {
                val intent = Intent(
                  Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                  Uri.parse("package:${context.packageName}")
                )
                overlayPermissionLauncher.launch(intent)
              }
            }

            // Compact Header with Hide/Show Overlay + Exit App actions
            OverlayHeaderBar(
              overlayRunning = session.overlayRunning,
              hasOverlayPermission = hasOverlayPermission,
              onToggleOverlay = onToggleOverlayAction,
              onExitApp = viewModel::exitApp
            )

            // Compact Permission Banners (only shown when missing)
            if (!hasOverlayPermission) {
              PermissionCard(
                title = stringResource(R.string.permission_overlay_title),
                description = stringResource(R.string.permission_overlay_desc),
                actionLabel = stringResource(R.string.permission_overlay_grant),
                testTag = "grant_overlay_permission_button",
                onGrant = {
                  val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                  )
                  overlayPermissionLauncher.launch(intent)
                }
              )
            }

            if (!hasNotificationListenerPermission) {
              PermissionCard(
                title = stringResource(R.string.permission_listener_title),
                description = stringResource(R.string.permission_listener_desc),
                actionLabel = stringResource(R.string.permission_listener_grant),
                testTag = "grant_listener_permission_button",
                onGrant = {
                  listenerPermissionLauncher.launch(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                  )
                }
              )
            }

            if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              PermissionCard(
                title = stringResource(R.string.permission_notif_title),
                description = stringResource(R.string.permission_notif_desc),
                actionLabel = stringResource(R.string.permission_notif_grant),
                testTag = "grant_notif_permission_button",
                onGrant = {
                  notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
              )
            }

            when (selectedTab) {
              0 -> PlayerSection(
                session = session,
                settings = settings,
                hasNotificationListenerPermission = hasNotificationListenerPermission,
                onSelectNotificationPackage = viewModel::selectNotificationSource,
                onRefreshNotifications = viewModel::refreshNotificationSources,
                onSeekPreview = viewModel::seekPreview,
                onSeekCommit = viewModel::seekCommit,
                onNudgePlaybackPosition = viewModel::nudgePlaybackPosition,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipPrevious = viewModel::skipToPrevious,
                onSkipNext = viewModel::skipToNext,
                onGlobalOffsetChanged = viewModel::updateGlobalOffset,
                onNudgeGlobalOffset = viewModel::nudgeGlobalOffset,
                onSyncGlobalOffsetWithLinesChanged = viewModel::updateSyncGlobalOffsetWithLines,
                onSyncedLinesHalfWindowChanged = viewModel::updateSyncedLinesHalfWindow,
                onShowArtistTitleFirstLineInSyncedLinesChanged = viewModel::updateShowArtistTitleFirstLineInSyncedLines,
                onSyncedLineTapped = viewModel::onSyncedLineTapped,
                onToggleProvider = viewModel::toggleProvider,
                onMoveProvider = viewModel::moveProvider,
                onUpdateExtractionConfig = viewModel::updateExtractionConfig,
                onSaveExtractionRule = viewModel::saveExtractionRule,
                onApplyExtractionRule = viewModel::applyExtractionRule,
                onDeleteExtractionRule = viewModel::deleteExtractionRule,
                onOpenSearchTab = { selectedTab = 2 }
              )

              1 -> OverlayConfigCard(
                settings = settings,
                maxDisplayWidthDp = maxDisplayWidthDp,
                onClickThroughChanged = viewModel::updateClickThrough,
                onShowTitleArtistFirstLineChanged = viewModel::updateShowTitleArtistFirstLine,
                onLineCountChanged = viewModel::updateLineCount,
                onActiveLineRowChanged = viewModel::updateActiveLineRow,
                onFontSizeChanged = viewModel::updateTitleSize,
                onWidthChanged = { width -> viewModel.updateWidth(width, maxDisplayWidthDp) },
                onHeightChanged = viewModel::updateHeight,
                onOpacityChanged = viewModel::updateOpacity,
                onCornerRadiusChanged = viewModel::updateCornerRadius,
                onTextAlignChanged = viewModel::updateTextAlign,
                onSaveSettings = {
                  val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                  exportJsonLauncher.launch("uncute_floating_lyrics_settings_$timestamp.json")
                },
                onRestoreSettings = {
                  importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                }
              )

              2 -> SearchSection(
                currentTrack = session.currentTrack,
                searchResults = searchResults,
                isSearching = isSearching,
                searchMessage = searchMessage,
                onSearch = viewModel::searchTracks,
                onSelectResult = { result ->
                  viewModel.selectSearchResult(result)
                  selectedTab = 0
                }
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CompactBottomNavBar(
  items: List<Triple<String, Int, String>>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit
) {
  Surface(
    color = MaterialTheme.colorScheme.surface,
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      HorizontalDivider(color = MaterialTheme.colorScheme.outline)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .windowInsetsPadding(WindowInsets.navigationBars)
          .padding(horizontal = 8.dp)
          .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        items.forEachIndexed { idx, (label, iconRes, tag) ->
          val selected = selectedIndex == idx
          Box(
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(9.dp))
              .selectable(
                selected = selected,
                onClick = { onSelect(idx) },
                role = Role.Tab
              )
              .testTag(tag),
            contentAlignment = Alignment.Center
          ) {
            Surface(
              shape = RoundedCornerShape(9.dp),
              color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
              modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Icon(
                  painter = painterResource(iconRes),
                  contentDescription = null,
                  tint = if (selected) {
                    MaterialTheme.colorScheme.primary
                  } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  },
                  modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                  text = label,
                  style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                  ),
                  color = if (selected) {
                    MaterialTheme.colorScheme.primary
                  } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  },
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun OverlayHeaderBar(
  overlayRunning: Boolean,
  hasOverlayPermission: Boolean,
  onToggleOverlay: () -> Unit,
  onExitApp: () -> Unit
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(
      width = 1.dp,
      color = if (overlayRunning) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline
    )
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
      ) {
        Box(
          modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(
              if (overlayRunning) MaterialTheme.colorScheme.tertiary
              else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        )
        Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.headlineMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Button(
          onClick = onToggleOverlay,
          modifier = Modifier
            .weight(1f)
            .height(32.dp)
            .testTag("toggle_overlay_button"),
          shape = RoundedCornerShape(9.dp),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
          colors = if (overlayRunning) {
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.secondaryContainer,
              contentColor = MaterialTheme.colorScheme.secondary
            )
          } else {
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary
            )
          }
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_layers),
            contentDescription = stringResource(R.string.cd_overlay_icon),
            modifier = Modifier.size(15.dp)
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = when {
              overlayRunning -> stringResource(R.string.header_hide_overlay)
              hasOverlayPermission -> stringResource(R.string.header_show_overlay)
              else -> "Grant Overlay"
            },
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }

        Button(
          onClick = onExitApp,
          modifier = Modifier
            .weight(1f)
            .height(32.dp)
            .testTag("exit_app_button"),
          shape = RoundedCornerShape(9.dp),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.error
          )
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_power_off),
            contentDescription = stringResource(R.string.cd_exit_app),
            modifier = Modifier.size(15.dp)
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = stringResource(R.string.header_exit_app),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }
    }
  }
}

@Composable
private fun PermissionCard(
  title: String,
  description: String,
  actionLabel: String,
  testTag: String,
  onGrant: () -> Unit
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f))
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Icon(
        painter = painterResource(R.drawable.ic_warning),
        contentDescription = title,
        modifier = Modifier.size(18.dp),
        tint = MaterialTheme.colorScheme.secondary
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text = description,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis
        )
      }
      Button(
        onClick = onGrant,
        modifier = Modifier
          .height(36.dp)
          .testTag(testTag),
        shape = RoundedCornerShape(9.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.secondary,
          contentColor = MaterialTheme.colorScheme.onSecondary
        )
      ) {
        Text(text = actionLabel, style = MaterialTheme.typography.labelLarge)
      }
    }
  }
}
