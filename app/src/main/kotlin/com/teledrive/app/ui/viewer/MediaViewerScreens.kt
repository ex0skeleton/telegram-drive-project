package com.teledrive.app.ui.viewer

import android.net.Uri
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.teledrive.app.data.DriveRepository
import com.teledrive.app.data.model.DriveNode
import com.teledrive.app.media.TdlibVideoDataSource
import java.io.File

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoViewerDialog(
  node: DriveNode,
  repository: DriveRepository,
  onDismiss: () -> Unit,
  onShare: (DriveNode) -> Unit,
) {
  var previewFile by remember(node.id) { mutableStateOf<File?>(null) }
  var errorMsg by remember(node.id) { mutableStateOf<String?>(null) }
  var scale by remember { mutableFloatStateOf(1f) }
  var offset by remember { mutableStateOf(Offset.Zero) }

  LaunchedEffect(node.id) {
    runCatching { repository.preparePreviewFile(node) }
      .onSuccess { previewFile = it }
      .onFailure { errorMsg = it.message ?: "Failed to load image" }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Scaffold(
      containerColor = Color.Black,
      topBar = {
        TopAppBar(
          colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Black.copy(alpha = 0.72f),
            titleContentColor = Color.White,
            navigationIconContentColor = Color.White,
            actionIconContentColor = Color.White,
          ),
          title = {
            Column {
              Text(node.name, maxLines = 1, style = MaterialTheme.typography.titleMedium)
              if (node.isEncrypted) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.padding(end = 2.dp))
                  Text("Decrypted locally • AES-256-GCM", style = MaterialTheme.typography.labelSmall)
                }
              }
            }
          },
          navigationIcon = {
            IconButton(onClick = onDismiss) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close")
            }
          },
          actions = {
            IconButton(onClick = { onShare(node) }) {
              Icon(Icons.Rounded.Share, contentDescription = "Share")
            }
          },
        )
      },
    ) { padding ->
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .padding(padding)
            .background(Color.Black),
        contentAlignment = Alignment.Center,
      ) {
        when {
          errorMsg != null -> {
            Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
          }
          previewFile == null -> {
            CircularProgressIndicator(color = Color.White)
          }
          else -> {
            AsyncImage(
              model = previewFile,
              contentDescription = node.name,
              contentScale = ContentScale.Fit,
              modifier =
                Modifier
                  .fillMaxSize()
                  .pointerInput(Unit) {
                    detectTapGestures(
                      onDoubleTap = {
                        if (scale > 1.2f) {
                          scale = 1f
                          offset = Offset.Zero
                        } else {
                          scale = 2.5f
                        }
                      },
                    )
                  }
                  .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                      val newScale = (scale * zoom).coerceIn(1f, 5f)
                      scale = newScale
                      offset = if (newScale > 1f) offset + pan else Offset.Zero
                    }
                  }
                  .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                  ),
            )
          }
        }
      }
    }
  }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPlayerDialog(
  node: DriveNode,
  repository: DriveRepository,
  onDismiss: () -> Unit,
  onShare: (DriveNode) -> Unit,
) {
  val context = LocalContext.current
  val player =
    remember(node.id) {
      val loadControl =
        DefaultLoadControl.Builder()
          .setBufferDurationsMs(
            /* minBufferMs = */ 1500,
            /* maxBufferMs = */ 15000,
            /* bufferForPlaybackMs = */ 400,
            /* bufferForPlaybackAfterRebufferMs = */ 800,
          )
          .build()

      val factory =
        TdlibVideoDataSource.Factory(
          node = node,
          gateway = repository.activeGateway,
          vaultMasterKey = repository.vault.getActiveVaultKey(),
        )
      val mediaSource =
        ProgressiveMediaSource.Factory(factory)
          .createMediaSource(MediaItem.fromUri(Uri.parse("teledrive://stream/${node.id}")))

      ExoPlayer.Builder(context)
        .setLoadControl(loadControl)
        .build()
        .apply {
          setMediaSource(mediaSource)
          prepare()
          playWhenReady = true
        }
    }

  DisposableEffect(player) {
    onDispose {
      player.release()
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Scaffold(
      containerColor = Color.Black,
      topBar = {
        TopAppBar(
          colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Black.copy(alpha = 0.8f),
            titleContentColor = Color.White,
            navigationIconContentColor = Color.White,
            actionIconContentColor = Color.White,
          ),
          title = {
            Column {
              Text(node.name, maxLines = 1, style = MaterialTheme.typography.titleMedium)
              Text(
                text =
                  if (node.isEncrypted) "Instant Encrypted Stream • 1 MiB AES-GCM"
                  else "Instant TDLib Stream • Priority 32",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF38BDF8),
              )
            }
          },
          navigationIcon = {
            IconButton(onClick = onDismiss) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close")
            }
          },
          actions = {
            IconButton(onClick = { onShare(node) }) {
              Icon(Icons.Rounded.Share, contentDescription = "Share")
            }
          },
        )
      },
    ) { padding ->
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .padding(padding)
            .background(Color.Black),
        contentAlignment = Alignment.Center,
      ) {
        AndroidView(
          modifier = Modifier.fillMaxSize(),
          factory = { ctx ->
            PlayerView(ctx).apply {
              layoutParams =
                ViewGroup.LayoutParams(
                  ViewGroup.LayoutParams.MATCH_PARENT,
                  ViewGroup.LayoutParams.MATCH_PARENT,
                )
              useController = true
              this.player = player
            }
          },
          update = { view ->
            if (view.player !== player) view.player = player
          },
        )
      }
    }
  }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextViewerDialog(
  node: DriveNode,
  repository: DriveRepository,
  onDismiss: () -> Unit,
) {
  var content by remember(node.id) { mutableStateOf<String?>(null) }
  var error by remember(node.id) { mutableStateOf<String?>(null) }

  LaunchedEffect(node.id) {
    runCatching {
      val file = repository.preparePreviewFile(node)
      file.readText(Charsets.UTF_8)
    }.onSuccess { content = it }.onFailure { error = it.message }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Scaffold(
      topBar = {
        TopAppBar(
          title = { Text(node.name, maxLines = 1) },
          navigationIcon = {
            IconButton(onClick = onDismiss) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close")
            }
          },
        )
      },
    ) { padding ->
      Surface(modifier = Modifier.fillMaxSize().padding(padding)) {
        when {
          error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(error!!) }
          content == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
          else ->
            Text(
              text = content!!,
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            )
        }
      }
    }
  }
}
