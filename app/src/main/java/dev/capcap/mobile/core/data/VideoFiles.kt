package dev.capcap.mobile.core.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object VideoFiles {
    /** Keeps read access across restarts and returns a name for the project. */
    suspend fun keep(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val name = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (e: RuntimeException) {
            Log.w("VideoFiles", "Provider did not return a name", e)
            null
        }
        name?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "Dự án mới"
    }
}
