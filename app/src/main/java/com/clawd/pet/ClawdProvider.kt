package com.clawd.pet

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import java.util.concurrent.ConcurrentLinkedQueue

class ClawdProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != "poll") return null
        val drained = ArrayList<String>()
        while (true) {
            val event = queue.poll() ?: break
            drained.add(event)
        }
        return Bundle().apply { putStringArray("events", drained.toTypedArray()) }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        private const val MAX_EVENTS = 20
        private val queue = ConcurrentLinkedQueue<String>()

        fun push(event: String) {
            queue.add(event)
            while (queue.size > MAX_EVENTS) queue.poll()
        }
    }
}
