package com.example.chatreplacer.replacer

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle

/**
 * 无障碍服务与输入法服务通常运行在不同进程，用 ContentProvider 做跨进程状态桥。
 * 所有读写都发生在 Provider 所在进程，避免多进程直接写 SharedPreferences 造成损坏。
 */
class SessionStateProvider : ContentProvider() {
    companion object {
        const val METHOD_UPDATE = "update_session"
        const val METHOD_GET = "get_session"
        const val KEY_PACKAGE = "package_name"
        const val KEY_TITLE = "session_title"
        const val KEY_TIMESTAMP = "timestamp"
        private const val PREFS = "chatreplacer_session_state"

        fun authority(context: Context): String = "${context.packageName}.chatreplacer.session"
        fun uri(context: Context): Uri = Uri.parse("content://${authority(context)}/state")

        fun update(context: Context, packageName: String, sessionTitle: String): Boolean {
            val extras = Bundle().apply {
                putString(KEY_PACKAGE, packageName)
                putString(KEY_TITLE, sessionTitle)
            }
            return try {
                context.contentResolver.call(uri(context), METHOD_UPDATE, null, extras)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun current(context: Context): SessionState {
            val b = try {
                context.contentResolver.call(uri(context), METHOD_GET, null, null)
            } catch (_: Exception) {
                null
            }
            return SessionState(
                packageName = b?.getString(KEY_PACKAGE).orEmpty(),
                sessionTitle = b?.getString(KEY_TITLE).orEmpty(),
                timestamp = b?.getLong(KEY_TIMESTAMP, 0L) ?: 0L
            )
        }
    }

    data class SessionState(
        val packageName: String,
        val sessionTitle: String,
        val timestamp: Long
    )

    private fun prefs() = context!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun onCreate(): Boolean {
        val ctx = context ?: return false
        ReplacerBridge.initialize(ctx)
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val out = Bundle()
        when (method) {
            METHOD_UPDATE -> {
                prefs().edit()
                    .putString(KEY_PACKAGE, extras?.getString(KEY_PACKAGE).orEmpty())
                    .putString(KEY_TITLE, extras?.getString(KEY_TITLE).orEmpty())
                    .putLong(KEY_TIMESTAMP, System.currentTimeMillis())
                    .apply()
                out.putBoolean("ok", true)
            }
            METHOD_GET -> {
                val p = prefs()
                out.putString(KEY_PACKAGE, p.getString(KEY_PACKAGE, ""))
                out.putString(KEY_TITLE, p.getString(KEY_TITLE, ""))
                out.putLong(KEY_TIMESTAMP, p.getLong(KEY_TIMESTAMP, 0L))
            }
        }
        return out
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor? = null
    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?
    ): Int = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun getType(uri: Uri): String? = null
}
