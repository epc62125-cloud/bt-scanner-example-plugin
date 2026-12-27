package dev.fabik.exampleplugin.receiver

import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

class ScanReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "dev.fabik.bluetoothhid.action.BARCODE_SCANNED") return

        val rawValue = intent.getStringExtra("raw_value")
            ?: intent.getStringExtra("processed_value")
            ?: return
        val scanId = intent.getLongExtra("scan_id", -1L)

        try {
            val escapedValue = if (rawValue.contains(",") || rawValue.contains("\"") || rawValue.contains("\n")) {
                "\"${rawValue.replace("\"", "\"\"")}\""
            } else {
                rawValue
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appendViaMediaStore(context, "scanned_barcodes.csv", escapedValue)
            } else {
                val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                if (!docsDir.exists()) docsDir.mkdirs()
                val csvFile = File(docsDir, "scanned_barcodes.csv")
                val existingLines = if (csvFile.exists()) {
                    csvFile.readLines().count { it.isNotBlank() }
                } else {
                    0
                }
                val nextCount = existingLines + 1
                csvFile.appendText("$nextCount,$escapedValue\n")
            }

            sendResult(context, scanId, true, "Saved to CSV")
        } catch (e: Exception) {
            sendResult(context, scanId, false, "CSV error: ${e.message}")
        }
    }

    private fun appendViaMediaStore(context: Context, fileName: String, escapedValue: String) {
        val resolver = context.contentResolver
        val collection = MediaStore.Files.getContentUri("external")

        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf(fileName, "%Documents%")

        var fileUri: Uri? = null
        resolver.query(collection, projection, selection, selectionArgs, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                fileUri = ContentUris.withAppendedId(collection, id)
            }
        }

        var existingLines = 0
        if (fileUri == null) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS)
            }
            fileUri = resolver.insert(collection, values)
                ?: throw IllegalStateException("Could not create $fileName in Documents")
        } else {
            resolver.openInputStream(fileUri!!)?.bufferedReader()?.use { reader ->
                existingLines = reader.lineSequence().count { it.isNotBlank() }
            }
        }

        val nextCount = existingLines + 1
        val row = "$nextCount,$escapedValue\n"

        resolver.openOutputStream(fileUri!!, "wa")?.use { out ->
            out.write(row.toByteArray())
        }
    }

    private fun sendResult(context: Context, scanId: Long, ok: Boolean, detail: String) {
        if (scanId == -1L) return
        val reply = Intent("dev.fabik.bluetoothhid.action.SEND_RESULT").apply {
            setPackage("dev.fabik.bluetoothhid")
            putExtra("scan_id", scanId)
            putExtra("result_ok", ok)
            putExtra("result_detail", detail)
        }
        context.sendBroadcast(reply)
    }
}
