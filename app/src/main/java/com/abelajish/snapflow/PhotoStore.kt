package com.abelajish.snapflow
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class PhotoRecord(val id: Long, val uri: String, val name: String, val dateAdded: Long, val status: String, val approved: Boolean)

class PhotoStore(context: Context) : SQLiteOpenHelper(context, "snapflow.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE photos (_id INTEGER PRIMARY KEY, uri TEXT NOT NULL UNIQUE, name TEXT NOT NULL, date_added INTEGER NOT NULL, status TEXT NOT NULL, approved INTEGER NOT NULL DEFAULT 0)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    fun addIfNew(photo: PhotoRecord) {
        val values = ContentValues().apply {
            put("_id", photo.id); put("uri", photo.uri); put("name", photo.name)
            put("date_added", photo.dateAdded); put("status", photo.status); put("approved", if (photo.approved) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("photos", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    }
    fun setApproved(ids: Collection<Long>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.forEach { id ->
                val values = ContentValues().apply { put("approved", 1); put("status", "APPROVED — awaiting album integration") }
                db.update("photos", values, "_id = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun getAll(): List<PhotoRecord> {
        val result = mutableListOf<PhotoRecord>()
        readableDatabase.query("photos", arrayOf("_id","uri","name","date_added","status","approved"), null,null,null,null,"date_added DESC").use { c ->
            while (c.moveToNext()) result += PhotoRecord(c.getLong(0),c.getString(1),c.getString(2),c.getLong(3),c.getString(4),c.getInt(5)==1)
        }
        return result
    }
}