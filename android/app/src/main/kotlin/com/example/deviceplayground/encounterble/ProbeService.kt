package com.example.deviceplayground.encounterble

import android.annotation.SuppressLint
import android.app.*
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.*
import androidx.annotation.RequiresApi
import com.example.deviceplayground.MainActivity
import java.io.IOException

/** 明示的な一試行だけ広告・スキャンし、開始時と異常終了時をCSVで区別する。 */
@SuppressLint("MissingPermission")
class ProbeService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val serviceUuid = ParcelUuid(EncounterFrame.service)
    private var journal: TrialJournal? = null
    private var seen = PeerObservations("")
    private var advertiser: BluetoothLeAdvertiser? = null
    private var scanner: BluetoothLeScanner? = null
    private var receiverRegistered = false
    private var stopReason = "service_destroyed"
    private var stopping = false
    private var packets = 0
    private val deadline = Runnable { finishTrial("time_limit") }

    private val states = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> event("screen_off")
                Intent.ACTION_SCREEN_ON -> event("screen_on")
                BluetoothAdapter.ACTION_STATE_CHANGED -> if (
                    intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_OFF
                ) finishTrial("bluetooth_off")
            }
        }
    }

    private val scan = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) { record(result) }
        override fun onBatchScanResults(results: MutableList<ScanResult>) { results.forEach(::record) }
        override fun onScanFailed(errorCode: Int) { finishTrial("scan_failed_$errorCode") }
    }

    private val advertise = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            if (stopping || journal == null) return
            event("advertising_ready")
            val filter = ScanFilter.Builder().setServiceData(serviceUuid, byteArrayOf(EncounterFrame.version)).build()
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED)
                .setReportDelay(0).build()
            try {
                scanner?.startScan(listOf(filter), settings, scan)
                event("scan_requested")
                message = "広告中・スキャン要求済み"
            } catch (e: RuntimeException) { finishTrial("scan_${e.javaClass.simpleName}") }
        }
        override fun onStartFailure(errorCode: Int) { finishTrial("advertise_failed_$errorCode") }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action != START) {
            finishTrial("user")
            return START_NOT_STICKY
        }
        if (journal != null || stopping) return START_NOT_STICKY
        val foreground = intent.getBooleanExtra(FGS, true)
        try {
            if (foreground) startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            val token = EncounterFrame.generate()
            val own = EncounterFrame.hex(token)
            journal = TrialJournal(this, own, foreground)
            ownToken = own
            seen = PeerObservations(own)
            message = "Bluetooth確認中"
            val adapter = getSystemService(BluetoothManager::class.java)?.adapter
            if (adapter == null || !adapter.isEnabled) { finishTrial("bluetooth_unavailable"); return START_NOT_STICKY }
            advertiser = adapter.bluetoothLeAdvertiser
            scanner = adapter.bluetoothLeScanner
            if (advertiser == null || scanner == null) { finishTrial("unsupported_radio"); return START_NOT_STICKY }
            val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            }
            // Only system broadcasts. A protected Bluetooth broadcast can originate outside system UID.
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(states, filter, Context.RECEIVER_EXPORTED)
            else registerReceiver(states, filter)
            receiverRegistered = true
            val settings = AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM).setConnectable(false).build()
            val data = AdvertiseData.Builder().setIncludeDeviceName(false).setIncludeTxPowerLevel(false)
                .addServiceData(serviceUuid, EncounterFrame.encode(token)).build()
            advertiser?.startAdvertising(settings, data, advertise)
            handler.postDelayed(deadline, MAX_MS)
        } catch (e: RuntimeException) { finishTrial("start_${e.javaClass.simpleName}") }
        catch (e: IOException) { finishTrial("journal_io_error") }
        return START_NOT_STICKY
    }

    private fun record(result: ScanResult) {
        val log = journal ?: return
        if (stopping) return
        if (SystemClock.elapsedRealtime() - log.started >= MAX_MS) { finishTrial("time_limit"); return }
        val token = EncounterFrame.decode(result.scanRecord?.getServiceData(serviceUuid)) ?: return
        val peer = seen.receive(token, result.timestampNanos / 1_000_000 - log.started) ?: return
        packets++
        if (peer.count == 1) writePeer("first", peer)
        message = "受信 ${seen.peers.size} 種類 / $packets 回  最終 $token"
    }

    private fun writePeer(event: String, peer: PeerObservations.Peer) {
        try { journal?.write(event, peer.token, peer.count, peer.firstMs, peer.lastMs) }
        catch (e: IOException) { finishTrial("journal_io_error") }
    }

    private fun event(name: String) {
        try { journal?.write(name) } catch (e: IOException) { finishTrial("journal_io_error") }
    }

    private fun finishTrial(reason: String) {
        if (stopping) return
        stopping = true
        stopReason = reason
        stopSelf()
    }

    override fun onDestroy() {
        stopping = true
        handler.removeCallbacks(deadline)
        try { scanner?.stopScan(scan) } catch (_: RuntimeException) {}
        try { advertiser?.stopAdvertising(advertise) } catch (_: RuntimeException) {}
        if (receiverRegistered) unregisterReceiver(states)
        for (peer in seen.peers) writePeer("total", peer)
        try { journal?.finish(stopReason) } catch (_: IOException) { stopReason = "journal_io_error" }
        journal = null
        running = false
        message = "終了 $stopReason / ${seen.peers.size} 種類 / $packets 回"
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    /** Android 12以降の試行で、実行中の表示と停止操作を通知に載せる。 */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "BLE測定", NotificationManager.IMPORTANCE_LOW))
        val immutable = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val openApp = Intent(this, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(this, 1, openApp, immutable)
        val stop = PendingIntent.getService(this, 2, Intent(this, ProbeService::class.java).setAction(STOP), immutable)
        return Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("BLEすれ違い測定中").setContentText("通知から試行を停止できます")
            .setContentIntent(open).setOngoing(true).addAction(Notification.Action.Builder(null, "停止", stop).build()).build()
    }

    companion object {
        private const val START = "com.example.deviceplayground.encounterble.START"
        private const val STOP = "com.example.deviceplayground.encounterble.STOP"
        private const val FGS = "foreground_service"
        private const val MAX_MS = 30 * 60_000L
        private const val CHANNEL = "encounter_ble"
        private const val NOTIFICATION_ID = 1
        /** 同じプロセスからの開始を受け付け、OSがServiceを起動する間も二重開始を防ぐ。 */
        @RequiresApi(Build.VERSION_CODES.S)
        internal fun start(context: Context, foreground: Boolean) {
            check(!running) { "A trial is already running" }
            val intent = Intent(context, ProbeService::class.java).setAction(START)
                .putExtra(FGS, foreground)
            if (foreground) context.startForegroundService(intent) else context.startService(intent)
            ownToken = ""
            message = "開始中"
            running = true
        }

        /** 実行中の試行に停止を要求する。 */
        internal fun stop(context: Context) {
            if (running) context.startService(Intent(context, ProbeService::class.java).setAction(STOP))
        }

        internal var running = false
            private set
        internal var ownToken = ""
            private set
        internal var message = "停止中"
            private set
    }
}
