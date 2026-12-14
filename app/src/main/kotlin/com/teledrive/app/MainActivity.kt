package com.teledrive.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.teledrive.app.data.model.DriveNode
import com.teledrive.app.security.AppLockManager
import com.teledrive.app.telegram.AuthState
import com.teledrive.app.ui.auth.OnboardingAuthScreen
import com.teledrive.app.ui.drive.DriveScreen
import com.teledrive.app.ui.drive.DriveViewModel
import com.teledrive.app.ui.theme.TeleDriveTheme

class MainActivity : FragmentActivity() {
  private val viewModel: DriveViewModel by viewModels()
  private var pendingExportNode: DriveNode? = null
  private var isVaultUnlocked by mutableStateOf(true)
  private var lockError by mutableStateOf<String?>(null)

  private val pickFilesLauncher =
    registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
      if (uris.isNotEmpty()) {
        viewModel.uploadUris(uris)
      }
    }

  private val pickMediaLauncher =
    registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
      if (uris.isNotEmpty()) {
        viewModel.uploadUris(uris)
      }
    }

  private val createDocumentLauncher =
    registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
      val node = pendingExportNode
      pendingExportNode = null
      if (uri != null && node != null) {
        viewModel.exportNodeToUri(node, uri)
      }
    }

  private val notificationPermissionLauncher =
    registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    if (viewModel.vault.biometricLockEnabled && AppLockManager.canAuthenticate(this)) {
      isVaultUnlocked = false
      triggerBiometricUnlock()
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }

    setContent {
      val authState by viewModel.authState.collectAsStateWithLifecycle()
      val screenshotProtect by viewModel.screenshotProtection.collectAsStateWithLifecycle()
      val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
      val isAuthBusy by viewModel.isAuthBusy.collectAsStateWithLifecycle()

      LaunchedEffect(screenshotProtect) {
        if (screenshotProtect) {
          window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        } else {
          window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
      }

      TeleDriveTheme {
        Surface(
          modifier = Modifier.fillMaxSize(),
          color = MaterialTheme.colorScheme.background,
        ) {
          if (!isVaultUnlocked) {
            Column(
              modifier = Modifier.fillMaxSize().padding(32.dp),
              verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Icon(
                Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(64.dp),
              )
              Text("TeleDrive Vault Locked", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
              lockError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
              }
              Button(onClick = { triggerBiometricUnlock() }) {
                Text("Unlock Vault")
              }
            }
          } else {
            when (authState) {
              is AuthState.Ready, AuthState.DemoMode -> {
                DriveScreen(
                  viewModel = viewModel,
                  onPickFiles = { pickFilesLauncher.launch(arrayOf("*/*")) },
                  onPickMedia = {
                    pickMediaLauncher.launch(
                      PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                    )
                  },
                  onExportFile = { node ->
                    pendingExportNode = node
                    createDocumentLauncher.launch(node.name)
                  },
                  onLaunchShareIntent = { intent ->
                    startActivity(Intent.createChooser(intent, "Share decrypted file"))
                  },
                )
              }
              else -> {
                OnboardingAuthScreen(
                  authState = authState,
                  initialApiId = viewModel.vault.apiId,
                  initialApiHash = viewModel.vault.apiHash,
                  errorMessage = statusBanner,
                  isBusy = isAuthBusy,
                  onStartTelegram = viewModel::startTelegramLogin,
                  onSubmitPhone = viewModel::submitPhone,
                  onSubmitCode = viewModel::submitCode,
                  onSubmitPassword = viewModel::submitPassword,
                  onEnterDemoMode = viewModel::enterDemoMode,
                )
              }
            }
          }
        }
      }
    }
  }

  private fun triggerBiometricUnlock() {
    AppLockManager.authenticate(
      activity = this,
      onSuccess = {
        lockError = null
        isVaultUnlocked = true
      },
      onFailure = { msg -> lockError = msg },
    )
  }
}
