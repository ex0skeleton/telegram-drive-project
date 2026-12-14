package com.teledrive.app.provider

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import com.teledrive.app.R
import com.teledrive.app.TeleDriveApp
import com.teledrive.app.data.model.DriveNode
import kotlinx.coroutines.runBlocking
import java.io.FileNotFoundException

/**
 * Exposes TeleDrive's folder hierarchy inside Android's native system Files picker
 * (Storage Access Framework) without requiring dangerous storage permissions.
 */
class TeleDriveDocumentsProvider : DocumentsProvider() {

  private val defaultRootProjection =
    arrayOf(
      Root.COLUMN_ROOT_ID,
      Root.COLUMN_MIME_TYPES,
      Root.COLUMN_FLAGS,
      Root.COLUMN_ICON,
      Root.COLUMN_TITLE,
      Root.COLUMN_SUMMARY,
      Root.COLUMN_DOCUMENT_ID,
    )

  private val defaultDocumentProjection =
    arrayOf(
      Document.COLUMN_DOCUMENT_ID,
      Document.COLUMN_MIME_TYPE,
      Document.COLUMN_DISPLAY_NAME,
      Document.COLUMN_LAST_MODIFIED,
      Document.COLUMN_FLAGS,
      Document.COLUMN_SIZE,
    )

  override fun onCreate(): Boolean = true

  override fun queryRoots(projection: Array<out String>?): Cursor {
    val result = MatrixCursor(projection ?: defaultRootProjection)
    result.newRow().apply {
      add(Root.COLUMN_ROOT_ID, ROOT_ID)
      add(Root.COLUMN_SUMMARY, "Telegram Cloud Vault")
      add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_SEARCH or Root.FLAG_SUPPORTS_IS_CHILD)
      add(Root.COLUMN_TITLE, context?.getString(R.string.app_name) ?: "TeleDrive")
      add(Root.COLUMN_DOCUMENT_ID, DriveNode.ROOT_ID)
      add(Root.COLUMN_MIME_TYPES, "*/*")
      add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
    }
    return result
  }

  override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
    val result = MatrixCursor(projection ?: defaultDocumentProjection)
    val repo = (context?.applicationContext as? TeleDriveApp)?.repository ?: return result
    if (documentId == DriveNode.ROOT_ID) {
      result.newRow().apply {
        add(Document.COLUMN_DOCUMENT_ID, DriveNode.ROOT_ID)
        add(Document.COLUMN_MIME_TYPE, Document.MIME_TYPE_DIR)
        add(Document.COLUMN_DISPLAY_NAME, "My Drive")
        add(Document.COLUMN_LAST_MODIFIED, System.currentTimeMillis())
        add(Document.COLUMN_FLAGS, 0)
        add(Document.COLUMN_SIZE, 0L)
      }
      return result
    }
    val node = repo.db.getNode(documentId) ?: throw FileNotFoundException("Document $documentId not found")
    includeNode(result, node)
    return result
  }

  override fun queryChildDocuments(
    parentDocumentId: String,
    projection: Array<out String>?,
    sortOrder: String?,
  ): Cursor {
    val result = MatrixCursor(projection ?: defaultDocumentProjection)
    val repo = (context?.applicationContext as? TeleDriveApp)?.repository ?: return result
    val parentId = if (parentDocumentId == DriveNode.ROOT_ID) null else parentDocumentId
    for (child in repo.db.getChildren(parentId)) {
      includeNode(result, child)
    }
    return result
  }

  override fun querySearchDocuments(
    rootId: String,
    query: String,
    projection: Array<out String>?,
  ): Cursor {
    val result = MatrixCursor(projection ?: defaultDocumentProjection)
    val repo = (context?.applicationContext as? TeleDriveApp)?.repository ?: return result
    for (match in repo.db.search(query)) {
      includeNode(result, match)
    }
    return result
  }

  override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
    val repo = (context?.applicationContext as? TeleDriveApp)?.repository ?: return false
    var cursor = repo.db.getNode(documentId)?.parentId
    while (cursor != null) {
      if (cursor == parentDocumentId) return true
      cursor = repo.db.getNode(cursor)?.parentId
    }
    return parentDocumentId == DriveNode.ROOT_ID
  }

  override fun openDocument(
    documentId: String,
    mode: String,
    signal: CancellationSignal?,
  ): ParcelFileDescriptor {
    val repo = (context?.applicationContext as? TeleDriveApp)?.repository
      ?: throw FileNotFoundException("Repository unavailable")
    val node = repo.db.getNode(documentId) ?: throw FileNotFoundException("Not found: $documentId")
    val localFile = runBlocking { repo.preparePreviewFile(node) }
    return ParcelFileDescriptor.open(localFile, ParcelFileDescriptor.parseMode(mode))
  }

  private fun includeNode(cursor: MatrixCursor, node: DriveNode) {
    cursor.newRow().apply {
      add(Document.COLUMN_DOCUMENT_ID, node.id)
      add(
        Document.COLUMN_MIME_TYPE,
        if (node.isFolder) Document.MIME_TYPE_DIR else node.mimeType,
      )
      add(Document.COLUMN_DISPLAY_NAME, node.name)
      add(Document.COLUMN_LAST_MODIFIED, node.updatedAt)
      add(Document.COLUMN_FLAGS, if (node.isImage) Document.FLAG_SUPPORTS_THUMBNAIL else 0)
      add(Document.COLUMN_SIZE, node.sizeBytes)
    }
  }

  companion object {
    private const val ROOT_ID = "teledrive_root"
  }
}
