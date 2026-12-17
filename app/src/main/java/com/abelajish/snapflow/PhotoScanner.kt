package com.abelajish.snapflow
import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore

object PhotoScanner {
    fun scan(context: Context, promptNew: Boolean = false): List<PhotoRecord> {
        val store = PhotoStore(context)
        val auto = context.getSharedPreferences("snapflow", Context.MODE_PRIVATE).getBoolean("auto_approve", false)
        val columns = mutableListOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.DATE_ADDED)
        if (Build.VERSION.SDK_INT >= 29) columns += MediaStore.Images.Media.RELATIVE_PATH else columns += MediaStore.Images.Media.DATA
        val selection = (if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH + " = ? AND " else MediaStore.Images.Media.DATA + " LIKE ? AND ") + MediaStore.Images.Media.DATE_ADDED + " >= ?"
        val startedAt = context.getSharedPreferences("snapflow", Context.MODE_PRIVATE).getLong("monitor_started_at", Long.MAX_VALUE)
        val args = if (Build.VERSION.SDK_INT >= 29) arrayOf("DCIM/Camera/", startedAt.toString()) else arrayOf("%/DCIM/Camera/%", startedAt.toString())
        val newlyAdded = mutableListOf<PhotoRecord>()
        context.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, columns.toTypedArray(), selection, args, MediaStore.Images.Media.DATE_ADDED + " DESC")?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val dateCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                val photo = PhotoRecord(id, uri.toString(), c.getString(nameCol) ?: "Camera photo", c.getLong(dateCol), if (auto) "APPROVED — awaiting album integration" else "PENDING APPROVAL", auto, !promptNew)
                if (store.addIfNew(photo)) newlyAdded += photo
            }
        }
        store.close()
        return newlyAdded
    }
}