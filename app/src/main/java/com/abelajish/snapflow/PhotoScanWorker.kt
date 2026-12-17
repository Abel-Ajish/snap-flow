package com.abelajish.snapflow
import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

class PhotoScanWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        if (!applicationContext.getSharedPreferences("snapflow", Context.MODE_PRIVATE).getBoolean("monitoring", false)) return Result.success()
        return try { PhotoScanner.scan(applicationContext, promptNew = true); Result.success() }
        catch (_: SecurityException) { Result.failure() }
        catch (_: Exception) { Result.retry() }
    }
}