package dev.fabik.exampleplugin.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Environment
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ScanReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "dev.fabik.bluetoothhid.action.BARCODE_SCANNED") return

        val rawValue = intent.getStringExtra("raw_value") ?: return
        val format = intent.getStringExtra("format") ?: "UNKNOWN"
        val timestamp = intent.getLongExtra("timestamp", System.currentTimeMillis())
        val scanId = intent.getLongExtra("scan_id", -1L)

        try {
            val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            if (!docsDir.exists()) {
                docsDir.mkdirs()
            }

            val csvFile = File(docsDir, "scanned_barcodes.csv")
            if (!csvFile.exists()) {
                csvFile.writeText("date_time,timestamp,format,value\n")
            }

            val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(timestamp))
            val escapedValue = "\"${rawValue.replace("\"", "\"\"")}\""
            csvFile.appendText("$dateStr,$timestamp,$format,$escapedValue\n")

            sendResult(context, scanId, true, "Saved to CSV")
        } catch (e: Exception) {
            sendResult(context, scanId, false, "CSV error: ${e.message}")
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
