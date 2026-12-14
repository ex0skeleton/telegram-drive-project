package com.teledrive.app.data.local

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.teledrive.app.data.model.BreadcrumbItem
import com.teledrive.app.data.model.DriveManifest
import com.teledrive.app.data.model.DriveNode
import com.teledrive.app.data.model.SortDirection
import com.teledrive.app.data.model.SortField
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/**
 * Relational parent-child drive tree store backed by SQLite with reactive Flow updates.
 */
class DriveDatabase(context: Context) :
  SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

  private val changeCounter = MutableStateFlow(0L)
  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

  override fun onCreate(db: SQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE $TABLE_NODES (
        id TEXT PRIMARY KEY,
        parent_id TEXT,
        name TEXT NOT NULL,
        is_folder INTEGER NOT NULL,
        mime_type TEXT NOT NULL,
        size_bytes INTEGER NOT NULL,
        created_at INTEGER NOT NULL,
        updated_at INTEGER NOT NULL,
        is_starred INTEGER NOT NULL DEFAULT 0,
        is_trashed INTEGER NOT NULL DEFAULT 0,
        trashed_at INTEGER,
        is_encrypted INTEGER NOT NULL DEFAULT 0,
        encrypted_file_id_hex TEXT,
        encrypted_chunk_size INTEGER NOT NULL DEFAULT 1048576,
        tg_chat_id INTEGER,
        tg_message_id INTEGER,
        tg_file_id INTEGER,
        tg_remote_file_id TEXT,
        tg_thumb_file_id INTEGER,
        private_link TEXT,
        public_link TEXT,
        public_chat_id INTEGER,
        public_message_id INTEGER,
        local_cached_path TEXT,
        part_message_ids TEXT NOT NULL DEFAULT '[]'
      )
      """.trimIndent(),
    )
    db.execSQL("CREATE INDEX idx_nodes_parent ON $TABLE_NODES(parent_id, is_trashed)")
    db.execSQL("CREATE INDEX idx_nodes_name ON $TABLE_NODES(name)")
    db.execSQL("CREATE INDEX idx_nodes_starred ON $TABLE_NODES(is_starred, is_trashed)")
  }

  override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    // Future schema migrations go here.
  }

  private fun notifyChanged() {
    changeCounter.value += 1L
  }

  fun observeChildren(
    parentId: String?,
    sortField: SortField = SortField.NAME,
    sortDirection: SortDirection = SortDirection.ASC,
  ): Flow<List<DriveNode>> =
    changeCounter.map { getChildren(parentId, sortField, sortDirection) }

  fun observeStarred(): Flow<List<DriveNode>> =
    changeCounter.map { queryNodes("is_starred = 1 AND is_trashed = 0", emptyArray(), SortField.DATE, SortDirection.DESC) }

  fun observeTrashed(): Flow<List<DriveNode>> =
    changeCounter.map { queryNodes("is_trashed = 1", emptyArray(), SortField.DATE, SortDirection.DESC) }

  fun observeMedia(): Flow<List<DriveNode>> =
    changeCounter.map {
      queryNodes(
        "is_folder = 0 AND is_trashed = 0 AND (mime_type LIKE 'image/%' OR mime_type LIKE 'video/%')",
        emptyArray(),
        SortField.DATE,
        SortDirection.DESC,
      )
    }

  fun observeAllActive(): Flow<List<DriveNode>> =
    changeCounter.map { queryNodes("is_trashed = 0", emptyArray(), SortField.NAME, SortDirection.ASC) }

  fun getChildren(
    parentId: String?,
    sortField: SortField = SortField.NAME,
    sortDirection: SortDirection = SortDirection.ASC,
  ): List<DriveNode> {
    val where =
      if (parentId == null) "parent_id IS NULL AND is_trashed = 0"
      else "parent_id = ? AND is_trashed = 0"
    val args = if (parentId == null) emptyArray() else arrayOf(parentId)
    return queryNodes(where, args, sortField, sortDirection)
  }

  fun getAllFolders(excludeNodeIds: Set<String> = emptySet()): List<DriveNode> =
    queryNodes("is_folder = 1 AND is_trashed = 0", emptyArray(), SortField.NAME, SortDirection.ASC)
      .filter { it.id !in excludeNodeIds }

  fun getNode(id: String): DriveNode? {
    readableDatabase.rawQuery("SELECT * FROM $TABLE_NODES WHERE id = ? LIMIT 1", arrayOf(id)).use { cursor ->
      return if (cursor.moveToFirst()) cursor.toDriveNode() else null
    }
  }

  fun search(query: String): List<DriveNode> {
    val pattern = "%${query.trim()}%"
    if (query.isBlank()) return emptyList()
    return queryNodes(
      "is_trashed = 0 AND name LIKE ? COLLATE NOCASE",
      arrayOf(pattern),
      SortField.NAME,
      SortDirection.ASC,
    )
  }

  fun getBreadcrumbs(folderId: String?): List<BreadcrumbItem> {
    val chain = mutableListOf<BreadcrumbItem>()
    var currentId = folderId
    val visited = HashSet<String>()
    while (currentId != null && visited.add(currentId)) {
      val node = getNode(currentId) ?: break
      chain.add(BreadcrumbItem(node.id, node.name))
      currentId = node.parentId
    }
    chain.add(BreadcrumbItem(null, "My Drive"))
    return chain.reversed()
  }

  fun canMove(nodeId: String, targetParentId: String?): Boolean {
    if (targetParentId == null) return true
    if (nodeId == targetParentId) return false
    var cursorId: String? = targetParentId
    val visited = HashSet<String>()
    while (cursorId != null && visited.add(cursorId)) {
      if (cursorId == nodeId) return false
      cursorId = getNode(cursorId)?.parentId
    }
    return true
  }

  fun upsert(node: DriveNode) {
    writableDatabase.insertWithOnConflict(
      TABLE_NODES,
      null,
      node.toContentValues(),
      SQLiteDatabase.CONFLICT_REPLACE,
    )
    notifyChanged()
  }

  fun replaceAllFromManifest(manifest: DriveManifest) {
    val db = writableDatabase
    db.beginTransaction()
    try {
      db.delete(TABLE_NODES, null, null)
      for (node in manifest.nodes) {
        db.insertWithOnConflict(TABLE_NODES, null, node.toContentValues(), SQLiteDatabase.CONFLICT_REPLACE)
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
    notifyChanged()
  }

  fun exportManifest(): DriveManifest {
    val all = queryNodes("1 = 1", emptyArray(), SortField.DATE, SortDirection.ASC)
    return DriveManifest(version = 1, updatedAt = System.currentTimeMillis(), nodes = all)
  }

  fun rename(id: String, newName: String) {
    val trimmed = newName.trim()
    if (trimmed.isEmpty()) return
    val cv = ContentValues().apply {
      put("name", trimmed)
      put("updated_at", System.currentTimeMillis())
    }
    writableDatabase.update(TABLE_NODES, cv, "id = ?", arrayOf(id))
    notifyChanged()
  }

  fun move(id: String, newParentId: String?): Boolean {
    if (!canMove(id, newParentId)) return false
    val cv = ContentValues().apply {
      if (newParentId == null) putNull("parent_id") else put("parent_id", newParentId)
      put("updated_at", System.currentTimeMillis())
    }
    writableDatabase.update(TABLE_NODES, cv, "id = ?", arrayOf(id))
    notifyChanged()
    return true
  }

  fun setStarred(id: String, starred: Boolean) {
    val cv = ContentValues().apply {
      put("is_starred", if (starred) 1 else 0)
      put("updated_at", System.currentTimeMillis())
    }
    writableDatabase.update(TABLE_NODES, cv, "id = ?", arrayOf(id))
    notifyChanged()
  }

  fun setTrashed(id: String, trashed: Boolean) {
    val now = System.currentTimeMillis()
    val ids = collectSubtreeIds(id)
    val db = writableDatabase
    db.beginTransaction()
    try {
      for (targetId in ids) {
        val cv = ContentValues().apply {
          put("is_trashed", if (trashed) 1 else 0)
          if (trashed) put("trashed_at", now) else putNull("trashed_at")
          put("updated_at", now)
        }
        db.update(TABLE_NODES, cv, "id = ?", arrayOf(targetId))
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
    notifyChanged()
  }

  fun deleteForever(id: String): List<DriveNode> {
    val ids = collectSubtreeIds(id)
    val deletedNodes = ids.mapNotNull { getNode(it) }
    val db = writableDatabase
    db.beginTransaction()
    try {
      for (targetId in ids) {
        db.delete(TABLE_NODES, "id = ?", arrayOf(targetId))
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
    notifyChanged()
    return deletedNodes
  }

  fun collectSubtreeIds(rootId: String): List<String> {
    val result = mutableListOf<String>()
    val queue = ArrayDeque<String>()
    val visited = HashSet<String>()
    queue.add(rootId)
    while (queue.isNotEmpty()) {
      val current = queue.removeFirst()
      if (!visited.add(current)) continue
      result.add(current)
      readableDatabase.rawQuery(
        "SELECT id FROM $TABLE_NODES WHERE parent_id = ?",
        arrayOf(current),
      ).use { cursor ->
        while (cursor.moveToNext()) {
          queue.add(cursor.getString(0))
        }
      }
    }
    return result
  }

  fun getFolderStats(folderId: String?): Pair<Int, Long> {
    val children = getChildren(folderId)
    var count = 0
    var bytes = 0L
    for (child in children) {
      if (child.isFolder) {
        val (subCount, subBytes) = getFolderStats(child.id)
        count += 1 + subCount
        bytes += subBytes
      } else {
        count += 1
        bytes += child.sizeBytes
      }
    }
    return count to bytes
  }

  fun getTotalUsedBytes(): Long {
    readableDatabase.rawQuery(
      "SELECT COALESCE(SUM(size_bytes), 0) FROM $TABLE_NODES WHERE is_folder = 0 AND is_trashed = 0",
      null,
    ).use { cursor ->
      return if (cursor.moveToFirst()) cursor.getLong(0) else 0L
    }
  }

  fun countAllNodes(): Int {
    readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE_NODES", null).use { cursor ->
      return if (cursor.moveToFirst()) cursor.getInt(0) else 0
    }
  }

  fun clearAll() {
    writableDatabase.delete(TABLE_NODES, null, null)
    notifyChanged()
  }

  private fun queryNodes(
    where: String,
    args: Array<String>,
    sortField: SortField,
    sortDirection: SortDirection,
  ): List<DriveNode> {
    val dir = if (sortDirection == SortDirection.ASC) "ASC" else "DESC"
    val orderColumn =
      when (sortField) {
        SortField.NAME -> "is_folder DESC, name COLLATE NOCASE $dir"
        SortField.DATE -> "is_folder DESC, updated_at $dir"
        SortField.SIZE -> "is_folder DESC, size_bytes $dir"
        SortField.TYPE -> "is_folder DESC, mime_type $dir, name COLLATE NOCASE ASC"
      }
    val list = mutableListOf<DriveNode>()
    readableDatabase.rawQuery(
      "SELECT * FROM $TABLE_NODES WHERE $where ORDER BY $orderColumn",
      args,
    ).use { cursor ->
      while (cursor.moveToNext()) {
        list.add(cursor.toDriveNode())
      }
    }
    return list
  }

  private fun DriveNode.toContentValues(): ContentValues =
    ContentValues().apply {
      put("id", id)
      if (parentId == null) putNull("parent_id") else put("parent_id", parentId)
      put("name", name)
      put("is_folder", if (isFolder) 1 else 0)
      put("mime_type", mimeType)
      put("size_bytes", sizeBytes)
      put("created_at", createdAt)
      put("updated_at", updatedAt)
      put("is_starred", if (isStarred) 1 else 0)
      put("is_trashed", if (isTrashed) 1 else 0)
      if (trashedAt == null) putNull("trashed_at") else put("trashed_at", trashedAt)
      put("is_encrypted", if (isEncrypted) 1 else 0)
      if (encryptedFileIdHex == null) putNull("encrypted_file_id_hex") else put("encrypted_file_id_hex", encryptedFileIdHex)
      put("encrypted_chunk_size", encryptedChunkSize)
      if (telegramChatId == null) putNull("tg_chat_id") else put("tg_chat_id", telegramChatId)
      if (telegramMessageId == null) putNull("tg_message_id") else put("tg_message_id", telegramMessageId)
      if (telegramFileId == null) putNull("tg_file_id") else put("tg_file_id", telegramFileId)
      if (telegramRemoteFileId == null) putNull("tg_remote_file_id") else put("tg_remote_file_id", telegramRemoteFileId)
      if (telegramThumbnailFileId == null) putNull("tg_thumb_file_id") else put("tg_thumb_file_id", telegramThumbnailFileId)
      if (privateLink == null) putNull("private_link") else put("private_link", privateLink)
      if (publicLink == null) putNull("public_link") else put("public_link", publicLink)
      if (publicChatId == null) putNull("public_chat_id") else put("public_chat_id", publicChatId)
      if (publicMessageId == null) putNull("public_message_id") else put("public_message_id", publicMessageId)
      if (localCachedPath == null) putNull("local_cached_path") else put("local_cached_path", localCachedPath)
      put("part_message_ids", json.encodeToString(partMessageIds))
    }

  private fun Cursor.toDriveNode(): DriveNode {
    fun optLong(col: String): Long? {
      val idx = getColumnIndexOrThrow(col)
      return if (isNull(idx)) null else getLong(idx)
    }

    fun optInt(col: String): Int? {
      val idx = getColumnIndexOrThrow(col)
      return if (isNull(idx)) null else getInt(idx)
    }

    fun optStr(col: String): String? {
      val idx = getColumnIndexOrThrow(col)
      return if (isNull(idx)) null else getString(idx)
    }

    val partsRaw = optStr("part_message_ids") ?: "[]"
    val parts = runCatching { json.decodeFromString<List<Long>>(partsRaw) }.getOrDefault(emptyList())

    return DriveNode(
      id = getString(getColumnIndexOrThrow("id")),
      parentId = optStr("parent_id"),
      name = getString(getColumnIndexOrThrow("name")),
      isFolder = getInt(getColumnIndexOrThrow("is_folder")) == 1,
      mimeType = getString(getColumnIndexOrThrow("mime_type")),
      sizeBytes = getLong(getColumnIndexOrThrow("size_bytes")),
      createdAt = getLong(getColumnIndexOrThrow("created_at")),
      updatedAt = getLong(getColumnIndexOrThrow("updated_at")),
      isStarred = getInt(getColumnIndexOrThrow("is_starred")) == 1,
      isTrashed = getInt(getColumnIndexOrThrow("is_trashed")) == 1,
      trashedAt = optLong("trashed_at"),
      isEncrypted = getInt(getColumnIndexOrThrow("is_encrypted")) == 1,
      encryptedFileIdHex = optStr("encrypted_file_id_hex"),
      encryptedChunkSize = getInt(getColumnIndexOrThrow("encrypted_chunk_size")),
      telegramChatId = optLong("tg_chat_id"),
      telegramMessageId = optLong("tg_message_id"),
      telegramFileId = optInt("tg_file_id"),
      telegramRemoteFileId = optStr("tg_remote_file_id"),
      telegramThumbnailFileId = optInt("tg_thumb_file_id"),
      privateLink = optStr("private_link"),
      publicLink = optStr("public_link"),
      publicChatId = optLong("public_chat_id"),
      publicMessageId = optLong("public_message_id"),
      localCachedPath = optStr("local_cached_path"),
      partMessageIds = parts,
    )
  }

  companion object {
    private const val DB_NAME = "teledrive.db"
    private const val DB_VERSION = 1
    private const val TABLE_NODES = "drive_nodes"
  }
}
