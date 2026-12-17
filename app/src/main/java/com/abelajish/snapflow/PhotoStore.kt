package com.abelajish.snapflow
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class PhotoRecord(val id: Long, val uri: String, val name: String, val dateAdded: Long, val status: String, val approved: Boolean, val prompted: Boolean, val rejected: Boolean = false)

class PhotoStore(context: Context) : SQLiteOpenHelper(context, "snapflow.db", null, 4) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE photos (_id INTEGER PRIMARY KEY, uri TEXT NOT NULL UNIQUE, name TEXT NOT NULL, date_added INTEGER NOT NULL, status TEXT NOT NULL, approved INTEGER NOT NULL DEFAULT 0, prompted INTEGER NOT NULL DEFAULT 0, rejected INTEGER NOT NULL DEFAULT 0)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE photos ADD COLUMN prompted INTEGER NOT NULL DEFAULT 1")
        if (oldVersion < 3) db.execSQL("UPDATE photos SET prompted = 1")
        if (oldVersion < 4) db.execSQL("ALTER TABLE photos ADD COLUMN rejected INTEGER NOT NULL DEFAULT 0")
    }
    fun pruneBefore(timestamp: Long) {
        writableDatabase.delete("photos", "date_added < ?", arrayOf(timestamp.toString()))
    }
    fun addIfNew(photo: PhotoRecord): Boolean {
        val values = ContentValues().apply {
            put("_id", photo.id); put("uri", photo.uri); put("name", photo.name)
            put("date_added", photo.dateAdded); put("status", photo.status)
            put("approved", if (photo.approved) 1 else 0); put("prompted", if (photo.prompted) 1 else 0)
        }
        return writableDatabase.insertWithOnConflict("photos", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }
    fun setApproved(ids: Collection<Long>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.forEach { id ->
                val values = ContentValues().apply { put("approved", 1); put("prompted", 1); put("status", "APPROVED — awaiting album integration") }
                db.update("photos", values, "_id = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun setRejected(ids: Collection<Long>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.forEach { id ->
                val values = ContentValues().apply { put("rejected", 1); put("prompted", 1); put("status", "REJECTED — not added to approval queue") }
                db.update("photos", values, "_id = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun markPrompted(id: Long) {
        val values = ContentValues().apply { put("prompted", 1) }
        writableDatabase.update("photos", values, "_id = ?", arrayOf(id.toString()))
    }
    fun getAll(): List<PhotoRecord> {
        val result = mutableListOf<PhotoRecord>()
        readableDatabase.query("photos", arrayOf("_id","uri","name","date_added","status","approved","prompted","rejected"), null,null,null,null,"date_added DESC").use { c ->
            while (c.moveToNext()) result += PhotoRecord(c.getLong(0),c.getString(1),c.getString(2),c.getLong(3),c.getString(4),c.getInt(5)==1,c.getInt(6)==1,c.getInt(7)==1)
        }
        return result
    }
}