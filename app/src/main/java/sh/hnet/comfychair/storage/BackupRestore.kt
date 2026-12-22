package sh.hnet.comfychair.storage

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R
import sh.hnet.comfychair.WorkflowManager
import sh.hnet.comfychair.cache.MediaCache
import sh.hnet.comfychair.cache.MediaStateHolder
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.util.AppError
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.DebugLogger
import sh.hnet.comfychair.util.Obfuscator

/**
 * Restoring a backup file, the same from Settings and from the welcome wizard: reading the file, checking it, restoring
 * it and bringing the running app up to date (workflows, caches, prompt libraries, connection).
 */
object BackupRestore {
    private const val TAG = "BackupRestore"

    /**
     * A backup file read from the device: its JSON, its name as the file picker shows it, and for a .zip backup the
     * copy of it holding the mod's data (People, films, H3 references...).
     */
    data class BackupFile(val json: String, val displayName: String?, val zip: java.io.File? = null)

    /** Reads a picked file, a .zip backup or a plain .json one; null when it can't be opened. */
    suspend fun read(context: Context, uri: Uri): BackupFile? = withContext(Dispatchers.IO) {
        try {
            // Copied first: a zip is read by its entries, and may be large (photos, film clips)
            val copy = java.io.File(context.cacheDir, "restore_backup.bin")
            context.contentResolver.openInputStream(uri)?.use { input -> copy.outputStream().use { input.copyTo(it) } }
                ?: return@withContext null
            val name = displayName(context, uri)
            if (ModBackup.isZip(copy)) {
                // A zip without the backup JSON is no backup: its text (none) is refused as such
                BackupFile(ModBackup.readJson(copy) ?: "", name, copy)
            } else {
                BackupFile(copy.readText(), name).also { copy.delete() }
            }
        } catch (e: Exception) {
            DebugLogger.e(TAG, "Failed to read backup file: ${Obfuscator.error(e)}")
            null
        }
    }

    private fun displayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (e: Exception) {
        null
    }

    /** What the file is and what it would bring back, without writing anything. */
    suspend fun check(context: Context, json: String): BackupCheck =
        withContext(Dispatchers.Default) { BackupManager(context).check(json) }

    /**
     * Restores the backup and brings the running app up to date. A partial restore is reported as an error with the
     * skipped items behind Show; the caller reports success and failures in its own way.
     */
    suspend fun restore(context: Context, file: BackupFile): RestoreResult {
        val appContext = context.applicationContext
        val result = withContext(Dispatchers.IO) {
            BackupManager(appContext).restoreBackup(file.json).let { result ->
                // The mod's data, from a .zip backup
                val zip = file.zip
                if (result is RestoreResult.Success && zip != null) {
                    result.copy(modDataRestored = ModBackup.restore(appContext, zip, result.serverIdMapping)).also { zip.delete() }
                } else {
                    result
                }
            }.also { result ->
                if (result is RestoreResult.Success) {
                    // Restored workflows read in the background (many files); the welcome wizard may restore before
                    // anything loaded them
                    WorkflowManager.initialize(appContext)
                    WorkflowManager.reloadWorkflows()
                }
            }
        }
        if (result is RestoreResult.Success) {
            if (result.serversChanged) {
                // Another set of servers: disconnect (the caches go with the connection)
                ConnectionManager.disconnect()
            } else {
                // Just clear in-memory caches (disk files already cleared by BackupManager)
                MediaCache.clearAll()
                MediaStateHolder.clearAll()
            }
            // Written straight to the preferences: the prompt libraries on the screens refresh
            PromptPresetStorage.notifyChanged()
            reportSkipped(appContext, result)
            // The screens hold People, references and the gallery in memory: the app starts again to read them back
            if (result.modDataRestored) restartSoon(appContext)
        }
        return result
    }

    /** Starts the app again after a moment (the restore's message shows first). */
    private fun restartSoon(context: Context) {
        android.widget.Toast.makeText(context, R.string.msg_backup_restarting, android.widget.Toast.LENGTH_LONG).show()
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component ?: return@postDelayed
            context.startActivity(android.content.Intent.makeRestartActivityTask(launch))
            Runtime.getRuntime().exit(0)
        }, 2000)
    }

    private fun reportSkipped(context: Context, result: RestoreResult.Success) {
        if (result.skippedWorkflows.isEmpty() && result.skippedPrompts.isEmpty()) return
        val details = buildList {
            if (result.skippedWorkflows.isNotEmpty()) {
                add(context.getString(R.string.label_backup_skipped_workflows, result.skippedWorkflows.joinToString(", ")))
            }
            if (result.skippedPrompts.isNotEmpty()) {
                add(context.getString(R.string.label_backup_skipped_prompts, result.skippedPrompts.joinToString(", ")))
            }
        }
        AppErrors.report(AppError(context.getString(R.string.error_backup_restore_partial), details = details))
    }
}
