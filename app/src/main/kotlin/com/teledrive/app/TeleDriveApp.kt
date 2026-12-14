package com.teledrive.app

import android.app.Application
import com.teledrive.app.data.DriveRepository
import com.teledrive.app.data.local.DriveDatabase
import com.teledrive.app.security.KeystoreVault

class TeleDriveApp : Application() {
  lateinit var vault: KeystoreVault
    private set
  lateinit var database: DriveDatabase
    private set
  lateinit var repository: DriveRepository
    private set

  override fun onCreate() {
    super.onCreate()
    vault = KeystoreVault(this)
    database = DriveDatabase(this)
    repository = DriveRepository(this, vault, database)
  }
}
