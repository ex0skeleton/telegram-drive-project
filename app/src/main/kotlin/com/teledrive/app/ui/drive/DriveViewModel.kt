package com.teledrive.app.ui.drive

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.teledrive.app.TeleDriveApp
import com.teledrive.app.data.DriveRepository
import com.teledrive.app.data.model.BreadcrumbItem
import com.teledrive.app.data.model.DriveNode
import com.teledrive.app.data.model.SortDirection
import com.teledrive.app.data.model.SortField
import com.teledrive.app.data.model.TransferTask
import com.teledrive.app.data.model.ViewMode
import com.teledrive.app.telegram.AuthState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class DriveTab {
  MY_DRIVE,
  MEDIA,
  STARRED,
  TRANSFERS,
  TRASH,
  SECURITY,
}

@OptIn(ExperimentalCoroutinesApi::class)
class DriveViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application as TeleDriveApp
  val repository: DriveRepository = app.repository
  val vault = app.vault

  val authState: StateFlow<AuthState> = repository.authState
  val transfers: StateFlow<List<TransferTask>> = repository.transfers

  private val _currentTab = MutableStateFlow(DriveTab.MY_DRIVE)
  val currentTab: StateFlow<DriveTab> = _currentTab.asStateFlow()

  private val _currentFolderId = MutableStateFlow<String?>(null)
  val currentFolderId: StateFlow<String?> = _currentFolderId.asStateFlow()

  private val _breadcrumbs = MutableStateFlow(listOf(BreadcrumbItem(null, "My Drive")))
  val breadcrumbs: StateFlow<List<BreadcrumbItem>> = _breadcrumbs.asStateFlow()

  private val _sortField = MutableStateFlow(SortField.NAME)
  val sortField: StateFlow<SortField> = _sortField.asStateFlow()

  private val _sortDirection = MutableStateFlow(SortDirection.ASC)
  val sortDirection: StateFlow<SortDirection> = _sortDirection.asStateFlow()

  private val _viewMode = MutableStateFlow(ViewMode.LIST)
  val viewMode: StateFlow<ViewMode> = _viewMode.asStateFlow()

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  private val _statusBanner = MutableStateFlow<String?>(null)
  val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

  private val _isAuthBusy = MutableStateFlow(false)
  val isAuthBusy: StateFlow<Boolean> = _isAuthBusy.asStateFlow()

  private val _encryptionDefault = MutableStateFlow(vault.encryptionByDefault)
  val encryptionDefault: StateFlow<Boolean> = _encryptionDefault.asStateFlow()

  private val _biometricLockEnabled = MutableStateFlow(vault.biometricLockEnabled)
  val biometricLockEnabled: StateFlow<Boolean> = _biometricLockEnabled.asStateFlow()

  private val _screenshotProtection = MutableStateFlow(vault.screenshotProtectionEnabled)
  val screenshotProtection: StateFlow<Boolean> = _screenshotProtection.asStateFlow()

  private val _publicShareChannel = MutableStateFlow(vault.publicShareChannelUsername)
  val publicShareChannel: StateFlow<String> = _publicShareChannel.asStateFlow()

  private val _hasCustomPassphrase = MutableStateFlow(vault.hasCustomPassphrase)
  val hasCustomPassphrase: StateFlow<Boolean> = _hasCustomPassphrase.asStateFlow()

  val currentFolderItems: StateFlow<List<DriveNode>> =
    combine(_currentFolderId, _sortField, _sortDirection, _searchQuery) { folderId, field, dir, query ->
      Quad(folderId, field, dir, query)
    }
      .flatMapLatest { (folderId, field, dir, query) ->
        if (query.isNotBlank()) {
          repository.observeChildren(folderId, field, dir).let { flow ->
            combine(flow, _searchQuery) { _, q -> repository.search(q) }
          }
        } else {
          repository.observeChildren(folderId, field, dir)
        }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val mediaItems: StateFlow<List<DriveNode>> =
    repository.observeMedia().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val starredItems: StateFlow<List<DriveNode>> =
    repository.observeStarred().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val trashedItems: StateFlow<List<DriveNode>> =
    repository.observeTrashed().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  fun selectTab(tab: DriveTab) {
    _currentTab.value = tab
  }

  fun openFolder(folderId: String?) {
    _searchQuery.value = ""
    _currentFolderId.value = folderId
    _breadcrumbs.value = repository.getBreadcrumbs(folderId)
  }

  fun navigateUp(): Boolean {
    val chain = _breadcrumbs.value
    if (chain.size <= 1) return false
    val parent = chain[chain.size - 2]
    openFolder(parent.id)
    return true
  }

  fun setSearchQuery(query: String) {
    _searchQuery.value = query
  }

  fun toggleViewMode() {
    _viewMode.value = if (_viewMode.value == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
  }

  fun setSort(field: SortField) {
    if (_sortField.value == field) {
      _sortDirection.value =
        if (_sortDirection.value == SortDirection.ASC) SortDirection.DESC else SortDirection.ASC
    } else {
      _sortField.value = field
      _sortDirection.value = SortDirection.ASC
    }
  }

  fun startTelegramLogin(apiId: Int, apiHash: String) {
    viewModelScope.launch {
      _statusBanner.value = null
      _isAuthBusy.value = true
      try {
        repository.startTelegramLogin(apiId, apiHash)
      } finally {
        _isAuthBusy.value = false
      }
    }
  }

  fun enterDemoMode() {
    viewModelScope.launch {
      _statusBanner.value = null
      repository.enterDemoMode()
      _breadcrumbs.value = repository.getBreadcrumbs(_currentFolderId.value)
    }
  }

  fun submitPhone(phone: String) {
    viewModelScope.launch {
      _statusBanner.value = null
      _isAuthBusy.value = true
      try {
        runCatching { repository.submitPhoneNumber(phone) }
          .onFailure { _statusBanner.value = it.message ?: "Failed to send code" }
      } finally {
        _isAuthBusy.value = false
      }
    }
  }

  fun submitCode(code: String) {
    viewModelScope.launch {
      _statusBanner.value = null
      _isAuthBusy.value = true
      try {
        runCatching { repository.submitAuthCode(code) }
          .onFailure { _statusBanner.value = it.message ?: "Invalid or expired code" }
      } finally {
        _isAuthBusy.value = false
      }
    }
  }

  fun submitPassword(password: String) {
    viewModelScope.launch {
      _statusBanner.value = null
      _isAuthBusy.value = true
      try {
        runCatching { repository.submitPassword(password) }
          .onFailure { _statusBanner.value = it.message ?: "Incorrect 2FA password" }
      } finally {
        _isAuthBusy.value = false
      }
    }
  }

  fun logOut() {
    viewModelScope.launch {
      repository.logOut()
      _currentFolderId.value = null
      _breadcrumbs.value = listOf(BreadcrumbItem(null, "My Drive"))
      _currentTab.value = DriveTab.MY_DRIVE
    }
  }

  fun createFolder(name: String) {
    viewModelScope.launch {
      repository.createFolder(_currentFolderId.value, name)
      _statusBanner.value = "Folder '$name' created"
    }
  }

  fun renameNode(node: DriveNode, newName: String) {
    viewModelScope.launch {
      repository.renameNode(node.id, newName)
      _statusBanner.value = "Renamed to '$newName'"
    }
  }

  fun moveNode(node: DriveNode, targetParentId: String?) {
    viewModelScope.launch {
      val ok = repository.moveNode(node.id, targetParentId)
      _statusBanner.value = if (ok) "Moved '${node.name}'" else "Cannot move folder inside itself"
    }
  }

  fun toggleStar(node: DriveNode) {
    viewModelScope.launch { repository.toggleStar(node) }
  }

  fun moveToTrash(node: DriveNode) {
    viewModelScope.launch {
      repository.moveToTrash(node)
      _statusBanner.value = "Moved '${node.name}' to Trash"
    }
  }

  fun restoreFromTrash(node: DriveNode) {
    viewModelScope.launch {
      repository.restoreFromTrash(node)
      _statusBanner.value = "Restored '${node.name}'"
    }
  }

  fun deleteForever(node: DriveNode) {
    viewModelScope.launch {
      repository.deleteForever(node)
      _statusBanner.value = "Permanently deleted '${node.name}'"
    }
  }

  fun uploadUris(uris: List<Uri>, encrypt: Boolean = _encryptionDefault.value) {
    val parentId = _currentFolderId.value
    viewModelScope.launch {
      for (uri in uris) {
        runCatching { repository.uploadContentUri(uri, parentId, encrypt) }
          .onSuccess { uploaded -> _statusBanner.value = "Uploaded '${uploaded.name}'" }
          .onFailure { err -> _statusBanner.value = "Upload failed: ${err.message}" }
      }
    }
  }

  fun exportNodeToUri(node: DriveNode, destinationUri: Uri) {
    viewModelScope.launch {
      runCatching {
        val temp = File(app.cacheDir, "export_${node.id}_${node.name}")
        repository.downloadNodeToFile(node, temp)
        app.contentResolver.openOutputStream(destinationUri)?.use { out ->
          temp.inputStream().use { inp -> inp.copyTo(out) }
        } ?: error("Cannot write to destination")
        temp.delete()
      }.onSuccess {
        _statusBanner.value = "Saved '${node.name}' to device"
      }.onFailure {
        _statusBanner.value = "Download failed: ${it.message}"
      }
    }
  }

  fun shareDecryptedFile(node: DriveNode, onIntentReady: (Intent) -> Unit) {
    viewModelScope.launch {
      runCatching {
        val sharedDir = File(app.cacheDir, "shared").apply { mkdirs() }
        val target = File(sharedDir, node.name)
        repository.downloadNodeToFile(node, target)
        val uri =
          FileProvider.getUriForFile(
            app,
            "${app.packageName}.fileprovider",
            target,
          )
        Intent(Intent.ACTION_SEND).apply {
          type = node.mimeType
          putExtra(Intent.EXTRA_STREAM, uri)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      }.onSuccess(onIntentReady)
        .onFailure { _statusBanner.value = "Share failed: ${it.message}" }
    }
  }

  fun generatePrivateLink(node: DriveNode, onResult: (String) -> Unit) {
    viewModelScope.launch {
      runCatching { repository.generatePrivateLink(node) }
        .onSuccess(onResult)
        .onFailure { _statusBanner.value = it.message ?: "Failed to create private link" }
    }
  }

  fun generatePublicLink(node: DriveNode, channelUsername: String, onResult: (String) -> Unit) {
    viewModelScope.launch {
      vault.publicShareChannelUsername = channelUsername.trim()
      _publicShareChannel.value = vault.publicShareChannelUsername
      runCatching { repository.generatePublicLink(node, channelUsername) }
        .onSuccess(onResult)
        .onFailure { _statusBanner.value = it.message ?: "Failed to create public link" }
    }
  }

  fun revokePublicLink(node: DriveNode, onDone: () -> Unit) {
    viewModelScope.launch {
      runCatching { repository.revokePublicLink(node) }
        .onSuccess {
          _statusBanner.value = "Public link revoked"
          onDone()
        }
        .onFailure { _statusBanner.value = it.message }
    }
  }

  fun syncFromCloud() {
    viewModelScope.launch {
      val synced = repository.pullManifestFromCloud()
      _breadcrumbs.value = repository.getBreadcrumbs(_currentFolderId.value)
      _statusBanner.value =
        if (synced) "Synced folder structure from Telegram Cloud"
        else "No cloud index found yet (uploads auto-sync)"
    }
  }

  fun setEncryptionDefault(enabled: Boolean) {
    vault.encryptionByDefault = enabled
    _encryptionDefault.value = enabled
  }

  fun setBiometricLock(enabled: Boolean) {
    vault.biometricLockEnabled = enabled
    _biometricLockEnabled.value = enabled
  }

  fun setScreenshotProtection(enabled: Boolean) {
    vault.screenshotProtectionEnabled = enabled
    _screenshotProtection.value = enabled
  }

  fun setPublicShareChannel(username: String) {
    val clean = username.trim()
    vault.publicShareChannelUsername = clean
    _publicShareChannel.value = clean
  }

  fun setCustomPassphrase(passphrase: String) {
    vault.setCustomPassphrase(passphrase)
    _hasCustomPassphrase.value = vault.hasCustomPassphrase
    _statusBanner.value = "Vault master passphrase updated"
  }

  fun clearCompletedTransfers() = repository.clearCompletedTransfers()

  fun dismissBanner() {
    _statusBanner.value = null
  }

  private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
