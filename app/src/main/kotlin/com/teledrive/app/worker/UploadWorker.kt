package com.teledrive.app.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.teledrive.app.R
import com.teledrive.app.TeleDriveApp

/**
 * Foreground-capable WorkManager worker so large max-speed uploads continue reliably
 * even when the user switches apps or locks the screen.
 */
class UploadWorker(
  appContext: Context,
  params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

  override suspend fun doWork(): Result {
    val uriString = inputData.getString(KEY_URI) ?: return Result.failure()
    val parentId = inputData.getString(KEY_PARENT_ID)
    val encrypt = inputData.getBoolean(KEY_ENCRYPT, true)
    val repo = (applicationContext as TeleDriveApp).repository

    setForeground(createForegroundInfo("Uploading to TeleDrive at max speed..."))
    return try {
      repo.uploadContentUri(Uri.parse(uriString), parentId, encrypt)
      Result.success()
    } catch (t: Throwable) {
      Result.failure(Data.Builder().putString(KEY_ERROR, t.message ?: "Upload failed").build())
    }
  }

  private fun createForegroundInfo(text: String): ForegroundInfo {
    val mgr = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          "TeleDrive Transfers",
          NotificationManager.IMPORTANCE_LOW,
        )
      mgr.createNotificationChannel(channel)
    }
    val notification =
      NotificationCompat.Builder(applicationContext, CHANNEL_ID)
        .setContentTitle(applicationContext.getString(R.string.app_name))
        .setContentText(text)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setOngoing(true)
        .build()

    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else {
      ForegroundInfo(NOTIFICATION_ID, notification)
    }
  }

  companion object {
    const val KEY_URI = "uri"
    const val KEY_PARENT_ID = "parent_id"
    const val KEY_ENCRYPT = "encrypt"
    const val KEY_ERROR = "error"
    private const val CHANNEL_ID = "teledrive_transfers"
    private const val NOTIFICATION_ID = 7001

    fun enqueue(context: Context, uri: Uri, parentId: String?, encrypt: Boolean) {
      val data =
        Data.Builder()
          .putString(KEY_URI, uri.toString())
          .apply { if (parentId != null) putString(KEY_PARENT_ID, parentId) }
          .putBoolean(KEY_ENCRYPT, encrypt)
          .build()
      val req = OneTimeWorkRequestBuilder<UploadWorker>().setInputData(data).build()
      WorkManager.getInstance(context).enqueue(req)
    }
  }
}
