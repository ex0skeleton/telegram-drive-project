package com.teledrive.app.ui.drive

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.teledrive.app.data.model.BreadcrumbItem
import com.teledrive.app.data.model.DriveNode
import com.teledrive.app.data.model.SortField
import com.teledrive.app.data.model.TransferDirection
import com.teledrive.app.data.model.TransferStatus
import com.teledrive.app.data.model.TransferTask
import com.teledrive.app.data.model.ViewMode
import com.teledrive.app.telegram.AuthState
import com.teledrive.app.ui.viewer.PhotoViewerDialog
import com.teledrive.app.ui.viewer.TextViewerDialog
import com.teledrive.app.ui.viewer.VideoPlayerDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriveScreen(
  viewModel: DriveViewModel,
  onPickFiles: () -> Unit,
  onPickMedia: () -> Unit,
  onExportFile: (DriveNode) -> Unit,
  onLaunchShareIntent: (Intent) -> Unit,
) {
  val context = LocalContext.current
  val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
  val items by viewModel.currentFolderItems.collectAsStateWithLifecycle()
  val mediaItems by viewModel.mediaItems.collectAsStateWithLifecycle()
  val starredItems by viewModel.starredItems.collectAsStateWithLifecycle()
  val trashedItems by viewModel.trashedItems.collectAsStateWithLifecycle()
  val transfers by viewModel.transfers.collectAsStateWithLifecycle()
  val breadcrumbs by viewModel.breadcrumbs.collectAsStateWithLifecycle()
  val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
  val sortField by viewModel.sortField.collectAsStateWithLifecycle()
  val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
  val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
  val authState by viewModel.authState.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  LaunchedEffect(statusBanner) {
    statusBanner?.let {
      snackbarHostState.showSnackbar(it)
      viewModel.dismissBanner()
    }
  }

  var showFabMenu by remember { mutableStateOf(false) }
  var showNewFolderDialog by remember { mutableStateOf(false) }
  var showSearchBar by remember { mutableStateOf(false) }
  var showSortMenu by remember { mutableStateOf(false) }

  var renameTarget by remember { mutableStateOf<DriveNode?>(null) }
  var moveTarget by remember { mutableStateOf<DriveNode?>(null) }
  var shareTarget by remember { mutableStateOf<DriveNode?>(null) }
  var detailsTarget by remember { mutableStateOf<DriveNode?>(null) }

  var activePhotoNode by remember { mutableStateOf<DriveNode?>(null) }
  var activeVideoNode by remember { mutableStateOf<DriveNode?>(null) }
  var activeTextNode by remember { mutableStateOf<DriveNode?>(null) }

  BackHandler(enabled = currentTab == DriveTab.MY_DRIVE && breadcrumbs.size > 1) {
    viewModel.navigateUp()
  }

  val onOpenNode: (DriveNode) -> Unit = { node ->
    when {
      node.isFolder -> {
        viewModel.selectTab(DriveTab.MY_DRIVE)
        viewModel.openFolder(node.id)
      }
      node.isImage -> activePhotoNode = node
      node.isVideo || node.isAudio -> activeVideoNode = node
      node.mimeType.startsWith("text/") || node.mimeType == "application/json" -> activeTextNode = node
      else -> onExportFile(node)
    }
  }

  Scaffold(
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          if (showSearchBar && currentTab == DriveTab.MY_DRIVE) {
            OutlinedTextField(
              value = searchQuery,
              onValueChange = viewModel::setSearchQuery,
              placeholder = { Text("Search all folders...") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("search_input"),
              trailingIcon = {
                IconButton(onClick = {
                  viewModel.setSearchQuery("")
                  showSearchBar = false
                }) {
                  Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                }
              },
            )
          } else {
            Column {
              Text(
                text =
                  when (currentTab) {
                    DriveTab.MY_DRIVE -> breadcrumbs.lastOrNull()?.name ?: "My Drive"
                    DriveTab.MEDIA -> "Media Gallery"
                    DriveTab.STARRED -> "Starred"
                    DriveTab.TRANSFERS -> "Transfers"
                    DriveTab.TRASH -> "Trash"
                    DriveTab.SECURITY -> "Security & Vault"
                  },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              val subtitle =
                when (authState) {
                  is AuthState.Ready -> "Telegram Cloud • Unlimited • No Speed Cap"
                  AuthState.DemoMode -> "Local Vault Preview • AES-256-GCM Ready"
                  else -> "TeleDrive"
                }
              Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        },
        navigationIcon = {
          if (currentTab == DriveTab.MY_DRIVE && breadcrumbs.size > 1 && !showSearchBar) {
            IconButton(onClick = { viewModel.navigateUp() }) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up")
            }
          }
        },
        actions = {
          if (currentTab == DriveTab.MY_DRIVE && !showSearchBar) {
            IconButton(onClick = { showSearchBar = true }) {
              Icon(Icons.Rounded.Search, contentDescription = "Search")
            }
            IconButton(onClick = viewModel::toggleViewMode) {
              Icon(
                if (viewMode == ViewMode.LIST) Icons.Rounded.GridView else Icons.AutoMirrored.Rounded.ViewList,
                contentDescription = "Toggle View",
              )
            }
            Box {
              IconButton(onClick = { showSortMenu = true }) {
                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort")
              }
              DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                SortField.entries.forEach { field ->
                  DropdownMenuItem(
                    text = {
                      val active = if (sortField == field) " ✓" else ""
                      Text("${field.name.lowercase().replaceFirstChar { it.uppercase() }}$active")
                    },
                    onClick = {
                      viewModel.setSort(field)
                      showSortMenu = false
                    },
                  )
                }
              }
            }
            IconButton(onClick = viewModel::syncFromCloud) {
              Icon(Icons.Rounded.Sync, contentDescription = "Sync Cloud Index")
            }
          }
        },
      )
    },
    bottomBar = {
      NavigationBar {
        NavigationBarItem(
          selected = currentTab == DriveTab.MY_DRIVE,
          onClick = { viewModel.selectTab(DriveTab.MY_DRIVE) },
          icon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
          label = { Text("Drive") },
        )
        NavigationBarItem(
          selected = currentTab == DriveTab.MEDIA,
          onClick = { viewModel.selectTab(DriveTab.MEDIA) },
          icon = { Icon(Icons.Rounded.PermMedia, contentDescription = null) },
          label = { Text("Media") },
        )
        NavigationBarItem(
          selected = currentTab == DriveTab.STARRED,
          onClick = { viewModel.selectTab(DriveTab.STARRED) },
          icon = { Icon(Icons.Rounded.Star, contentDescription = null) },
          label = { Text("Starred") },
        )
        NavigationBarItem(
          selected = currentTab == DriveTab.TRANSFERS,
          onClick = { viewModel.selectTab(DriveTab.TRANSFERS) },
          icon = { Icon(Icons.Rounded.SwapVert, contentDescription = null) },
          label = { Text("Speed") },
        )
        NavigationBarItem(
          selected = currentTab == DriveTab.TRASH,
          onClick = { viewModel.selectTab(DriveTab.TRASH) },
          icon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
          label = { Text("Trash") },
        )
        NavigationBarItem(
          selected = currentTab == DriveTab.SECURITY,
          onClick = { viewModel.selectTab(DriveTab.SECURITY) },
          icon = { Icon(Icons.Rounded.Security, contentDescription = null) },
          label = { Text("Vault") },
        )
      }
    },
    floatingActionButton = {
      if (currentTab == DriveTab.MY_DRIVE) {
        Column(
          horizontalAlignment = Alignment.End,
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (showFabMenu) {
            SmallFloatingActionButton(
              onClick = {
                showFabMenu = false
                showNewFolderDialog = true
              },
              modifier = Modifier.testTag("fab_new_folder"),
            ) {
              Row(modifier = Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CreateNewFolder, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("New Folder")
              }
            }
            SmallFloatingActionButton(
              onClick = {
                showFabMenu = false
                onPickMedia()
              },
            ) {
              Row(modifier = Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PermMedia, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Upload Photos/Videos")
              }
            }
            SmallFloatingActionButton(
              onClick = {
                showFabMenu = false
                onPickFiles()
              },
            ) {
              Row(modifier = Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Upload Files")
              }
            }
          }
          FloatingActionButton(
            onClick = { showFabMenu = !showFabMenu },
            modifier = Modifier.testTag("fab_main"),
          ) {
            Icon(if (showFabMenu) Icons.Rounded.Close else Icons.Rounded.Add, contentDescription = "Add")
          }
        }
      }
    },
  ) { padding ->
    Box(modifier = Modifier.fillMaxSize().padding(padding)) {
      when (currentTab) {
        DriveTab.MY_DRIVE -> {
          Column(modifier = Modifier.fillMaxSize()) {
            BreadcrumbBar(
              breadcrumbs = breadcrumbs,
              onSelect = { viewModel.openFolder(it.id) },
            )
            HorizontalDivider()
            if (items.isEmpty()) {
              EmptyDriveState(
                title = if (searchQuery.isNotBlank()) "No matching files" else "This folder is empty",
                subtitle = "Create a subfolder or upload encrypted files at max speed.",
                onNewFolder = { showNewFolderDialog = true },
                onUpload = onPickFiles,
              )
            } else if (viewMode == ViewMode.LIST) {
              LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                items(items, key = { it.id }) { node ->
                  DriveListItemCard(
                    node = node,
                    isTrashMode = false,
                    onOpen = { onOpenNode(node) },
                    onToggleStar = { viewModel.toggleStar(node) },
                    onShare = { shareTarget = node },
                    onDownload = { onExportFile(node) },
                    onRename = { renameTarget = node },
                    onMove = { moveTarget = node },
                    onDetails = { detailsTarget = node },
                    onTrash = { viewModel.moveToTrash(node) },
                    onRestore = {},
                    onDeleteForever = {},
                  )
                }
              }
            } else {
              LazyVerticalGrid(
                columns = GridCells.Adaptive(156.dp),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                items(items, key = { it.id }) { node ->
                  DriveGridItemCard(
                    node = node,
                    onOpen = { onOpenNode(node) },
                    onShare = { shareTarget = node },
                    onMove = { moveTarget = node },
                    onTrash = { viewModel.moveToTrash(node) },
                  )
                }
              }
            }
          }
        }

        DriveTab.MEDIA -> {
          if (mediaItems.isEmpty()) {
            EmptyDriveState(
              title = "No photos or videos yet",
              subtitle = "Upload media to stream instantly with zero buffering.",
              onNewFolder = onPickMedia,
              onUpload = onPickMedia,
              primaryLabel = "Upload Media",
            )
          } else {
            LazyVerticalGrid(
              columns = GridCells.Adaptive(160.dp),
              contentPadding = PaddingValues(12.dp),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              items(mediaItems, key = { it.id }) { node ->
                MediaTileCard(
                  node = node,
                  onClick = { onOpenNode(node) },
                  onShare = { shareTarget = node },
                )
              }
            }
          }
        }

        DriveTab.STARRED -> {
          if (starredItems.isEmpty()) {
            EmptyDriveState(
              title = "No starred items",
              subtitle = "Star important folders or files for instant access.",
              onNewFolder = { viewModel.selectTab(DriveTab.MY_DRIVE) },
              onUpload = onPickFiles,
              primaryLabel = "Browse My Drive",
            )
          } else {
            LazyColumn(
              contentPadding = PaddingValues(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              items(starredItems, key = { it.id }) { node ->
                DriveListItemCard(
                  node = node,
                  isTrashMode = false,
                  onOpen = { onOpenNode(node) },
                  onToggleStar = { viewModel.toggleStar(node) },
                  onShare = { shareTarget = node },
                  onDownload = { onExportFile(node) },
                  onRename = { renameTarget = node },
                  onMove = { moveTarget = node },
                  onDetails = { detailsTarget = node },
                  onTrash = { viewModel.moveToTrash(node) },
                  onRestore = {},
                  onDeleteForever = {},
                )
              }
            }
          }
        }

        DriveTab.TRANSFERS -> {
          TransfersTabContent(
            transfers = transfers,
            onClearCompleted = viewModel::clearCompletedTransfers,
          )
        }

        DriveTab.TRASH -> {
          if (trashedItems.isEmpty()) {
            EmptyDriveState(
              title = "Trash is empty",
              subtitle = "Deleted files and folders stay here until permanently purged.",
              onNewFolder = { viewModel.selectTab(DriveTab.MY_DRIVE) },
              onUpload = onPickFiles,
              primaryLabel = "Back to Drive",
            )
          } else {
            LazyColumn(
              contentPadding = PaddingValues(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              items(trashedItems, key = { it.id }) { node ->
                DriveListItemCard(
                  node = node,
                  isTrashMode = true,
                  onOpen = {},
                  onToggleStar = {},
                  onShare = {},
                  onDownload = {},
                  onRename = {},
                  onMove = {},
                  onDetails = { detailsTarget = node },
                  onTrash = {},
                  onRestore = { viewModel.restoreFromTrash(node) },
                  onDeleteForever = { viewModel.deleteForever(node) },
                )
              }
            }
          }
        }

        DriveTab.SECURITY -> {
          SecuritySettingsContent(
            viewModel = viewModel,
            usedBytes = viewModel.repository.getTotalUsedBytes(),
            authState = authState,
          )
        }
      }
    }
  }

  if (showNewFolderDialog) {
    TextInputDialog(
      title = "Create Folder",
      label = "Folder name",
      initialValue = "",
      confirmLabel = "Create",
      onDismiss = { showNewFolderDialog = false },
      onConfirm = {
        viewModel.createFolder(it)
        showNewFolderDialog = false
      },
    )
  }

  renameTarget?.let { target ->
    TextInputDialog(
      title = "Rename",
      label = "New name",
      initialValue = target.name,
      confirmLabel = "Rename",
      onDismiss = { renameTarget = null },
      onConfirm = {
        viewModel.renameNode(target, it)
        renameTarget = null
      },
    )
  }

  moveTarget?.let { target ->
    val availableFolders = remember(target.id) { viewModel.repository.getAllFolders(target.id) }
    MoveFolderDialog(
      node = target,
      folders = availableFolders,
      onDismiss = { moveTarget = null },
      onMove = { newParentId ->
        viewModel.moveNode(target, newParentId)
        moveTarget = null
      },
    )
  }

  shareTarget?.let { target ->
    val defaultChannel by viewModel.publicShareChannel.collectAsStateWithLifecycle()
    ShareNodeDialog(
      node = target,
      defaultPublicChannel = defaultChannel,
      passkeyToken = remember(target.id) { viewModel.repository.buildPerFileSharePasskey(target) },
      onCopyText = { label, text ->
        copyToClipboard(context, label, text)
      },
      onGeneratePrivate = { onDone ->
        viewModel.generatePrivateLink(target, onDone)
      },
      onGeneratePublic = { channel, onDone ->
        viewModel.generatePublicLink(target, channel, onDone)
      },
      onRevokePublic = { onDone ->
        viewModel.revokePublicLink(target, onDone)
      },
      onShareDecryptedFile = {
        viewModel.shareDecryptedFile(target) { intent ->
          onLaunchShareIntent(intent)
        }
      },
      onDismiss = { shareTarget = null },
    )
  }

  detailsTarget?.let { target ->
    NodeDetailsDialog(
      node = target,
      onDismiss = { detailsTarget = null },
    )
  }

  activePhotoNode?.let { photo ->
    PhotoViewerDialog(
      node = photo,
      repository = viewModel.repository,
      onDismiss = { activePhotoNode = null },
      onShare = { shareTarget = it },
    )
  }

  activeVideoNode?.let { video ->
    VideoPlayerDialog(
      node = video,
      repository = viewModel.repository,
      onDismiss = { activeVideoNode = null },
      onShare = { shareTarget = it },
    )
  }

  activeTextNode?.let { doc ->
    TextViewerDialog(
      node = doc,
      repository = viewModel.repository,
      onDismiss = { activeTextNode = null },
    )
  }
}

@Composable
private fun BreadcrumbBar(
  breadcrumbs: List<BreadcrumbItem>,
  onSelect: (BreadcrumbItem) -> Unit,
) {
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    breadcrumbs.forEachIndexed { idx, crumb ->
      val isLast = idx == breadcrumbs.lastIndex
      Surface(
        shape = MaterialTheme.shapes.small,
        color =
          if (isLast) MaterialTheme.colorScheme.primaryContainer
          else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.clickable { onSelect(crumb) },
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          if (idx == 0) {
            Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(16.dp))
          }
          Text(
            text = crumb.name,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
          )
        }
      }
      if (!isLast) {
        Icon(
          Icons.AutoMirrored.Rounded.KeyboardArrowRight,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 2.dp).size(18.dp),
        )
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DriveListItemCard(
  node: DriveNode,
  isTrashMode: Boolean,
  onOpen: () -> Unit,
  onToggleStar: () -> Unit,
  onShare: () -> Unit,
  onDownload: () -> Unit,
  onRename: () -> Unit,
  onMove: () -> Unit,
  onDetails: () -> Unit,
  onTrash: () -> Unit,
  onRestore: () -> Unit,
  onDeleteForever: () -> Unit,
) {
  var menuExpanded by remember { mutableStateOf(false) }

  Card(
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(enabled = !isTrashMode, onClick = onOpen),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        imageVector = iconForNode(node),
        contentDescription = null,
        tint = if (node.isFolder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
        modifier = Modifier.size(34.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = node.name,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text =
              if (node.isFolder) "Folder • ${Formatters.formatDate(node.updatedAt)}"
              else "${Formatters.formatBytes(node.sizeBytes)} • ${Formatters.formatDate(node.updatedAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (node.isEncrypted && !node.isFolder) {
            Icon(
              Icons.Rounded.Lock,
              contentDescription = "AES-256-GCM Encrypted",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(14.dp),
            )
          }
          if (node.publicLink != null) {
            Icon(
              Icons.Rounded.Public,
              contentDescription = "Public link active",
              tint = MaterialTheme.colorScheme.tertiary,
              modifier = Modifier.size(14.dp),
            )
          }
        }
      }

      if (!isTrashMode) {
        IconButton(onClick = onToggleStar) {
          Icon(
            imageVector = if (node.isStarred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
            contentDescription = "Star",
            tint = if (node.isStarred) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Box {
        IconButton(onClick = { menuExpanded = true }) {
          Icon(Icons.Rounded.MoreVert, contentDescription = "Actions")
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
          if (isTrashMode) {
            DropdownMenuItem(
              text = { Text("Restore") },
              leadingIcon = { Icon(Icons.Rounded.RestoreFromTrash, null) },
              onClick = { menuExpanded = false; onRestore() },
            )
            DropdownMenuItem(
              text = { Text("Delete Forever") },
              leadingIcon = { Icon(Icons.Rounded.DeleteForever, null) },
              onClick = { menuExpanded = false; onDeleteForever() },
            )
          } else {
            if (!node.isFolder) {
              DropdownMenuItem(
                text = { Text("Share (Public / Private Link)") },
                leadingIcon = { Icon(Icons.Rounded.Share, null) },
                onClick = { menuExpanded = false; onShare() },
              )
              DropdownMenuItem(
                text = { Text("Download to Device") },
                leadingIcon = { Icon(Icons.Rounded.Download, null) },
                onClick = { menuExpanded = false; onDownload() },
              )
            }
            DropdownMenuItem(
              text = { Text("Move to Folder") },
              leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null) },
              onClick = { menuExpanded = false; onMove() },
            )
            DropdownMenuItem(
              text = { Text("Rename") },
              leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
              onClick = { menuExpanded = false; onRename() },
            )
            DropdownMenuItem(
              text = { Text("Details") },
              leadingIcon = { Icon(Icons.Rounded.Info, null) },
              onClick = { menuExpanded = false; onDetails() },
            )
            DropdownMenuItem(
              text = { Text("Move to Trash") },
              leadingIcon = { Icon(Icons.Rounded.Delete, null) },
              onClick = { menuExpanded = false; onTrash() },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun DriveGridItemCard(
  node: DriveNode,
  onOpen: () -> Unit,
  onShare: () -> Unit,
  onMove: () -> Unit,
  onTrash: () -> Unit,
) {
  var menu by remember { mutableStateOf(false) }
  Card(
    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = iconForNode(node),
          contentDescription = null,
          tint = if (node.isFolder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
          modifier = Modifier.size(32.dp),
        )
        Box {
          IconButton(onClick = { menu = true }, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "Options")
          }
          DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (!node.isFolder) {
              DropdownMenuItem(text = { Text("Share") }, onClick = { menu = false; onShare() })
            }
            DropdownMenuItem(text = { Text("Move") }, onClick = { menu = false; onMove() })
            DropdownMenuItem(text = { Text("Trash") }, onClick = { menu = false; onTrash() })
          }
        }
      }
      Text(node.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (node.isEncrypted && !node.isFolder) {
          Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(13.dp))
        }
        Text(
          text = if (node.isFolder) "Folder" else Formatters.formatBytes(node.sizeBytes),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun MediaTileCard(
  node: DriveNode,
  onClick: () -> Unit,
  onShare: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth().aspectRatio(1f).clickable(onClick = onClick),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
  ) {
    Box(modifier = Modifier.fillMaxSize().padding(12.dp)) {
      Icon(
        imageVector = if (node.isVideo) Icons.Rounded.PlayCircle else Icons.Rounded.Image,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(48.dp).align(Alignment.Center),
      )
      Row(
        modifier = Modifier.align(Alignment.TopEnd),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        if (node.isEncrypted) {
          Icon(Icons.Rounded.Lock, contentDescription = "Encrypted", modifier = Modifier.size(16.dp))
        }
        IconButton(onClick = onShare, modifier = Modifier.size(24.dp)) {
          Icon(Icons.Rounded.Share, contentDescription = "Share", modifier = Modifier.size(16.dp))
        }
      }
      Column(modifier = Modifier.align(Alignment.BottomStart)) {
        Text(node.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        Text(
          text = if (node.isVideo) "Stream • ${Formatters.formatBytes(node.sizeBytes)}" else Formatters.formatBytes(node.sizeBytes),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun TransfersTabContent(
  transfers: List<TransferTask>,
  onClearCompleted: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        Column(modifier = Modifier.weight(1f)) {
          Text("Maximum Speed Engine Active", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
          Text(
            "Priority 32 TDLib transfers • 4 MiB streaming read-ahead • Zero client throttling",
            style = MaterialTheme.typography.bodySmall,
          )
        }
        TextButton(onClick = onClearCompleted) { Text("Clear") }
      }
    }

    if (transfers.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("No active or recent transfers", color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    } else {
      LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(transfers, key = { it.id }) { task ->
          Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                  if (task.direction == TransferDirection.UPLOAD) Icons.Rounded.CloudUpload else Icons.Rounded.Download,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                )
                Text(task.fileName, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                Text(
                  text =
                    when (task.status) {
                      TransferStatus.RUNNING -> Formatters.formatSpeed(task.speedBytesPerSec)
                      TransferStatus.COMPLETED -> "Done"
                      TransferStatus.FAILED -> "Failed"
                      else -> task.status.name
                    },
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              LinearProgressIndicator(
                progress = { if (task.status == TransferStatus.COMPLETED) 1f else task.progressFraction },
                modifier = Modifier.fillMaxWidth(),
              )
              Text(
                text = "${Formatters.formatBytes(task.transferredBytes)} / ${Formatters.formatBytes(task.totalBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              task.errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SecuritySettingsContent(
  viewModel: DriveViewModel,
  usedBytes: Long,
  authState: AuthState,
) {
  val encryptionDefault by viewModel.encryptionDefault.collectAsStateWithLifecycle()
  val biometricLock by viewModel.biometricLockEnabled.collectAsStateWithLifecycle()
  val screenshotProtect by viewModel.screenshotProtection.collectAsStateWithLifecycle()
  val publicChannel by viewModel.publicShareChannel.collectAsStateWithLifecycle()
  val hasPassphrase by viewModel.hasCustomPassphrase.collectAsStateWithLifecycle()

  var channelInput by remember(publicChannel) { mutableStateOf(publicChannel) }
  var showPassphraseDialog by remember { mutableStateOf(false) }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
      Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Rounded.Shield, contentDescription = null)
          Text("Vault & Account Status", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Text(
          text =
            when (authState) {
              is AuthState.Ready -> "Signed in: ${authState.displayName} (${if (authState.isPremium) "Premium 4 GB/file" else "Standard 2 GB/file + auto-split"})"
              AuthState.DemoMode -> "Local Vault Preview (Unlimited offline test storage)"
              else -> "Disconnected"
            },
          style = MaterialTheme.typography.bodySmall,
        )
        Text("Indexed Vault Usage: ${Formatters.formatBytes(usedBytes)} / Unlimited", style = MaterialTheme.typography.labelLarge)
      }
    }

    SecuritySwitchRow(
      icon = Icons.Rounded.Lock,
      title = "Encrypt Uploads by Default",
      subtitle = "Seekable Chunked AES-256-GCM with 1 MiB random-IV chunks",
      checked = encryptionDefault,
      onCheckedChange = viewModel::setEncryptionDefault,
    )

    SecuritySwitchRow(
      icon = Icons.Rounded.Fingerprint,
      title = "Biometric & Device PIN Lock",
      subtitle = "Require fingerprint, face, or PIN to unlock TeleDrive",
      checked = biometricLock,
      onCheckedChange = viewModel::setBiometricLock,
    )

    SecuritySwitchRow(
      icon = Icons.Rounded.Security,
      title = "Screenshot & Screen Recording Shield",
      subtitle = "Enables Android FLAG_SECURE across previews and file lists",
      checked = screenshotProtect,
      onCheckedChange = viewModel::setScreenshotProtection,
    )

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
      Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Master Vault Passphrase", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
          if (hasPassphrase) "Custom PBKDF2-HMAC-SHA256 passphrase active (210,000 rounds)."
          else "Currently using hardware AndroidKeyStore automatic 256-bit vault key.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = { showPassphraseDialog = true }) {
          Text(if (hasPassphrase) "Change Vault Passphrase" else "Set Custom Vault Passphrase")
        }
      }
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
      Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Public Share Channel (@username)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
          "Used when creating Public Share Links. Private links stay inside your private Drive channel.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = channelInput,
          onValueChange = { channelInput = it },
          label = { Text("@your_public_channel") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = { viewModel.setPublicShareChannel(channelInput) }) {
          Text("Save Public Channel")
        }
      }
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
      Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
          Text("Play Protect & Hardening Checklist", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
        }
        Text("• Minimal permissions (no MANAGE_EXTERNAL_STORAGE, no SMS/Install/Accessibility)", style = MaterialTheme.typography.bodySmall)
        Text("• TLS 1.2+ strict network security config (cleartext disabled)", style = MaterialTheme.typography.bodySmall)
        Text("• Hardware AndroidKeyStore wrapping + backup/ADB extraction disabled", style = MaterialTheme.typography.bodySmall)
        Text("• Release-signed PKCS12 APK (v1/v2/v3) with R8 optimization", style = MaterialTheme.typography.bodySmall)
      }
    }

    OutlinedButton(
      onClick = viewModel::logOut,
      colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
      Spacer(Modifier.width(8.dp))
      Text("Log Out / Switch Telegram Account")
    }
  }

  if (showPassphraseDialog) {
    var pass by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showPassphraseDialog = false },
      title = { Text("Set Vault Passphrase") },
      text = {
        OutlinedTextField(
          value = pass,
          onValueChange = { pass = it },
          label = { Text("Passphrase (min 8 chars)") },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            if (pass.length >= 8) {
              viewModel.setCustomPassphrase(pass)
              showPassphraseDialog = false
            }
          },
          enabled = pass.length >= 8,
        ) { Text("Save") }
      },
      dismissButton = {
        TextButton(onClick = { showPassphraseDialog = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun SecuritySwitchRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
      Column(modifier = Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
  }
}

@Composable
private fun EmptyDriveState(
  title: String,
  subtitle: String,
  onNewFolder: () -> Unit,
  onUpload: () -> Unit,
  primaryLabel: String = "New Folder",
) {
  Column(
    modifier = Modifier.fillMaxSize().padding(32.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      OutlinedButton(onClick = onNewFolder) { Text(primaryLabel) }
      Button(onClick = onUpload) { Text("Upload") }
    }
  }
}

@Composable
private fun TextInputDialog(
  title: String,
  label: String,
  initialValue: String,
  confirmLabel: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var value by remember { mutableStateOf(initialValue) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      OutlinedTextField(
        value = value,
        onValueChange = { value = it },
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("dialog_text_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = { if (value.isNotBlank()) onConfirm(value.trim()) },
        enabled = value.isNotBlank(),
        modifier = Modifier.testTag("dialog_confirm_btn"),
      ) { Text(confirmLabel) }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
private fun MoveFolderDialog(
  node: DriveNode,
  folders: List<DriveNode>,
  onDismiss: () -> Unit,
  onMove: (String?) -> Unit,
) {
  var selectedId by remember { mutableStateOf<String?>(null) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Move '${node.name}'") },
    text = {
      LazyColumn(modifier = Modifier.height(260.dp)) {
        item {
          Row(
            modifier = Modifier.fillMaxWidth().clickable { selectedId = null }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RadioButton(selected = selectedId == null, onClick = { selectedId = null })
            Icon(Icons.Rounded.Home, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("My Drive (Root)", fontWeight = FontWeight.SemiBold)
          }
        }
        items(folders, key = { it.id }) { folder ->
          Row(
            modifier = Modifier.fillMaxWidth().clickable { selectedId = folder.id }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RadioButton(selected = selectedId == folder.id, onClick = { selectedId = folder.id })
            Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(folder.name)
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = { onMove(selectedId) }) { Text("Move Here") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
private fun ShareNodeDialog(
  node: DriveNode,
  defaultPublicChannel: String,
  passkeyToken: String?,
  onCopyText: (String, String) -> Unit,
  onGeneratePrivate: ((String) -> Unit) -> Unit,
  onGeneratePublic: (String, (String) -> Unit) -> Unit,
  onRevokePublic: (() -> Unit) -> Unit,
  onShareDecryptedFile: () -> Unit,
  onDismiss: () -> Unit,
) {
  var privateLink by remember { mutableStateOf(node.privateLink) }
  var publicLink by remember { mutableStateOf(node.publicLink) }
  var publicChannel by remember { mutableStateOf(defaultPublicChannel) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Share '${node.name}'") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text("Private Telegram Link (Authorized Members Only)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        if (privateLink != null) {
          AssistChip(
            onClick = { onCopyText("Private Link", privateLink!!) },
            label = { Text(privateLink!!, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
          )
        } else {
          OutlinedButton(onClick = { onGeneratePrivate { privateLink = it } }) {
            Icon(Icons.Rounded.Link, null)
            Spacer(Modifier.width(6.dp))
            Text("Generate Private Link")
          }
        }

        HorizontalDivider()

        Text("Public Telegram Link", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        if (publicLink != null) {
          AssistChip(
            onClick = { onCopyText("Public Link", publicLink!!) },
            label = { Text(publicLink!!, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Rounded.Public, null) },
          )
          TextButton(onClick = { onRevokePublic { publicLink = null } }) {
            Text("Revoke Public Link", color = MaterialTheme.colorScheme.error)
          }
        } else {
          OutlinedTextField(
            value = publicChannel,
            onValueChange = { publicChannel = it },
            label = { Text("Public channel @username") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Button(onClick = { onGeneratePublic(publicChannel) { publicLink = it } }) {
            Icon(Icons.Rounded.Public, null)
            Spacer(Modifier.width(6.dp))
            Text("Create Public Link")
          }
        }

        if (node.isEncrypted && passkeyToken != null) {
          HorizontalDivider()
          Text("Per-File Encryption Share Key", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
          Text(
            "Share this derived file key separately—never exposes your master passphrase.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedButton(onClick = { onCopyText("TeleDrive File Key", "teledrive://key/$passkeyToken") }) {
            Icon(Icons.Rounded.Lock, null)
            Spacer(Modifier.width(6.dp))
            Text("Copy Encrypted File Key")
          }
        }

        HorizontalDivider()
        OutlinedButton(onClick = onShareDecryptedFile, modifier = Modifier.fillMaxWidth()) {
          Icon(Icons.Rounded.Share, null)
          Spacer(Modifier.width(6.dp))
          Text("Share Decrypted File via Android")
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    },
  )
}

@Composable
private fun NodeDetailsDialog(node: DriveNode, onDismiss: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(node.name) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Type: ${if (node.isFolder) "Folder" else node.mimeType}")
        if (!node.isFolder) Text("Size: ${Formatters.formatBytes(node.sizeBytes)}")
        Text("Encryption: ${if (node.isEncrypted) "AES-256-GCM (1 MiB seekable chunks)" else "Standard Telegram Cloud"}")
        Text("Modified: ${Formatters.formatDate(node.updatedAt)}")
        node.telegramChatId?.let { Text("Telegram Chat ID: $it") }
        node.telegramMessageId?.let { Text("Telegram Msg ID: $it") }
        if (node.partMessageIds.size > 1) {
          Text("Split Parts: ${node.partMessageIds.size} Telegram parts")
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    },
  )
}

private fun iconForNode(node: DriveNode): ImageVector =
  when {
    node.isFolder -> Icons.Rounded.Folder
    node.isImage -> Icons.Rounded.Image
    node.isVideo -> Icons.Rounded.VideoFile
    node.isAudio -> Icons.Rounded.AudioFile
    node.mimeType.startsWith("text/") || node.mimeType.contains("pdf") -> Icons.Rounded.Description
    else -> Icons.AutoMirrored.Rounded.InsertDriveFile
  }

private fun copyToClipboard(context: Context, label: String, text: String) {
  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
  cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
