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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ScanReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "dev.fabik.bluetoothhid.action.BARCODE_SCANNED") return

        val rawValue = intent.getStringExtra("raw_value")
            ?: intent.getStringExtra("processed_value")
            ?: return
        val format = intent.getStringExtra("format") ?: "UNKNOWN"
        val timestamp = intent.getLongExtra("timestamp", System.currentTimeMillis())
        val scanId = intent.getLongExtra("scan_id", -1L)

        try {
            val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(timestamp))
            val escapedValue = "\"${rawValue.replace("\"", "\"\"")}\""
            val row = "$dateStr,$timestamp,$format,$escapedValue\n"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appendViaMediaStore(context, "scanned_barcodes.csv", row)
            } else {
                val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                if (!docsDir.exists()) docsDir.mkdirs()
                val csvFile = File(docsDir, "scanned_barcodes.csv")
                if (!csvFile.exists()) {
                    csvFile.writeText("date_time,timestamp,format,value\n")
                }
                csvFile.appendText(row)
            }

            sendResult(context, scanId, true, "Saved to CSV")
        } catch (e: Exception) {
            sendResult(context, scanId, false, "CSV error: ${e.message}")
        }
    }

    private fun appendViaMediaStore(context: Context, fileName: String, row: String) {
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

        if (fileUri == null) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS)
            }
            fileUri = resolver.insert(collection, values)
                ?: throw IllegalStateException("Could not create $fileName in Documents")

            resolver.openOutputStream(fileUri!!, "wa")?.use { out ->
                out.write("date_time,timestamp,format,value\n".toByteArray())
                out.write(row.toByteArray())
            }
        } else {
            resolver.openOutputStream(fileUri!!, "wa")?.use { out ->
                out.write(row.toByteArray())
            }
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
