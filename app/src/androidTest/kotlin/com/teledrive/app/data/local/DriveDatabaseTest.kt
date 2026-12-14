package com.teledrive.app.data.local

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.teledrive.app.data.model.DriveNode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DriveDatabaseTest {
  private lateinit var db: DriveDatabase

  @Before
  fun setup() {
    db = DriveDatabase(ApplicationProvider.getApplicationContext())
    db.clearAll()
  }

  @After
  fun tearDown() {
    db.clearAll()
    db.close()
  }

  @Test
  fun parentChildBreadcrumbsMoveCycleGuardAndTrash() {
    val parent = DriveNode(id = "f1", parentId = null, name = "Work", isFolder = true)
    val child = DriveNode(id = "f2", parentId = "f1", name = "2026", isFolder = true)
    val file = DriveNode(id = "n1", parentId = "f2", name = "report.pdf", isFolder = false, sizeBytes = 4096)

    db.upsert(parent)
    db.upsert(child)
    db.upsert(file)

    val crumbs = db.getBreadcrumbs("f2")
    assertEquals(listOf("My Drive", "Work", "2026"), crumbs.map { it.name })

    // Prevent moving parent into its own descendant
    assertFalse(db.canMove("f1", "f2"))
    assertFalse(db.move("f1", "f2"))

    // Moving file to root succeeds
    assertTrue(db.move("n1", null))
    assertEquals(2, db.getChildren(null).size)

    // Search works across nested folders
    assertEquals(listOf("report.pdf"), db.search("report").map { it.name })

    // Soft-trashing parent trashes subtree, restoring brings it back
    db.setTrashed("f1", true)
    assertTrue(db.getChildren("f1").isEmpty())
    db.setTrashed("f1", false)
    assertEquals(1, db.getChildren("f1").size)
  }
}
