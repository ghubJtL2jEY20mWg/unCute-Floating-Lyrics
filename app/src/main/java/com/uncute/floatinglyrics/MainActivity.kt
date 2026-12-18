package com.uncute.floatinglyrics

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.uncute.floatinglyrics.media.LyricsNotificationListener
import com.uncute.floatinglyrics.ui.MainScreen
import com.uncute.floatinglyrics.ui.MainViewModel
import com.uncute.floatinglyrics.ui.theme.FloatingLyricsTheme

class MainActivity : ComponentActivity() {

  private val viewModel: MainViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    handleIncomingIntent(intent)

    setContent {
      FloatingLyricsTheme {
        MainScreen(viewModel = viewModel)
      }
    }
  }

  override fun onResume() {
    super.onResume()
    LyricsNotificationListener.requestRebindIfNeeded(this)
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIncomingIntent(intent)
  }

  private fun handleIncomingIntent(intent: Intent?) {
    if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
      val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
      if (!sharedText.isNullOrBlank()) {
        viewModel.handleSharedText(sharedText)
      }
    }
  }
}
