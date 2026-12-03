package com.example.deviceplayground.encounterble

import android.content.Context
import android.os.SystemClock
import java.io.File

/** 直近の試行を専用領域に残す。スキャン結果から住所・MAC・端末名を取得しない。 */
internal class TrialJournal(context: Context, val own: String, foreground: Boolean) {
    val started = SystemClock.elapsedRealtime()
    private val startEpochMs = System.currentTimeMillis()
    private val file = file(context)
    private val output = file.bufferedWriter()

    init {
        output.appendLine("event,elapsed_ms,token,count,first_ms,last_ms,detail")
        write("start", own, detail = "epoch=$startEpochMs mode=${if (foreground) "fgs" else "ordinary"}")
    }

    fun write(event: String, token: String = "", count: Int = 0, first: Long? = null,
              last: Long? = null, detail: String = "") {
        output.appendLine(listOf(event, SystemClock.elapsedRealtime() - started, token,
            count, first ?: "", last ?: "", detail).joinToString(","))
        output.flush()
    }

    fun finish(detail: String) {
        try { write("stop", detail = detail) } finally { output.close() }
    }

    companion object {
        /** 端末のバックアップ対象外に、直近の測定ログを保存する。 */
        fun file(context: Context): File = File(context.noBackupFilesDir, "encounter-ble-latest.csv")
    }
}
