package com.example.deviceplayground.encounterble

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresApi
import io.flutter.embedding.engine.plugins.FlutterPlugin
import io.flutter.embedding.engine.plugins.activity.ActivityAware
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import io.flutter.plugin.common.PluginRegistry
import java.io.IOException

/** Flutterの実験画面から試行を操作し、Androidの権限要求とCSV書き出しを仲介する。 */
internal class BleEncounterPlugin : FlutterPlugin, ActivityAware, MethodChannel.MethodCallHandler,
    PluginRegistry.RequestPermissionsResultListener, PluginRegistry.ActivityResultListener {
    private lateinit var channel: MethodChannel
    private var activityBinding: ActivityPluginBinding? = null
    private var pendingStart: StartRequest? = null
    private var pendingExport: MethodChannel.Result? = null

    override fun onAttachedToEngine(binding: FlutterPlugin.FlutterPluginBinding) {
        channel = MethodChannel(binding.binaryMessenger, "device_playground/encounter_ble")
        channel.setMethodCallHandler(this)
    }

    override fun onDetachedFromEngine(binding: FlutterPlugin.FlutterPluginBinding) {
        channel.setMethodCallHandler(null)
    }

    override fun onAttachedToActivity(binding: ActivityPluginBinding) {
        activityBinding = binding
        binding.addRequestPermissionsResultListener(this)
        binding.addActivityResultListener(this)
    }

    override fun onReattachedToActivityForConfigChanges(binding: ActivityPluginBinding) {
        onAttachedToActivity(binding)
    }

    override fun onDetachedFromActivityForConfigChanges() {
        detachActivity()
    }

    override fun onDetachedFromActivity() {
        detachActivity()
        pendingStart?.result?.error("activity_unavailable", null, null)
        pendingExport?.error("activity_unavailable", null, null)
        pendingStart = null
        pendingExport = null
    }

    private fun detachActivity() {
        activityBinding?.removeRequestPermissionsResultListener(this)
        activityBinding?.removeActivityResultListener(this)
        activityBinding = null
    }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        val activity = activityBinding?.activity
        if (activity == null) {
            result.error("activity_unavailable", null, null)
            return
        }
        val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            activity.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
        when (call.method) {
            "status" -> result.success(mapOf(
                "supported" to supported,
                "running" to ProbeService.running,
                "message" to ProbeService.message,
                "ownToken" to ProbeService.ownToken,
                "hasCsv" to TrialJournal.file(activity).isFile,
            ))
            "start" -> {
                val foreground = call.argument<Boolean>("foreground")
                when {
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !supported -> result.error("unsupported", null, null)
                    foreground == null -> result.error("invalid_argument", null, null)
                    pendingStart != null || pendingExport != null || ProbeService.running ->
                        result.error("busy", null, null)
                    else -> requestStart(activity, StartRequest(foreground, result))
                }
            }
            "stop" -> {
                try {
                    ProbeService.stop(activity)
                    result.success(null)
                } catch (error: RuntimeException) {
                    result.error("stop_failed", error.javaClass.simpleName, null)
                }
            }
            "exportCsv" -> requestExport(activity, result)
            else -> result.notImplemented()
        }
    }

    /** 選択したServiceの方式に必要な権限を確認してから、画面が表示中に起動する。 */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun requestStart(activity: Activity, request: StartRequest) {
        val required = mutableListOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && request.foreground) {
            required += Manifest.permission.POST_NOTIFICATIONS
        }
        val missing = required.filter { activity.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) {
            startTrial(activity, request)
            return
        }
        pendingStart = request
        try {
            activity.requestPermissions(missing.toTypedArray(), PERMISSIONS)
        } catch (error: RuntimeException) {
            pendingStart = null
            request.result.error("start_failed", error.javaClass.simpleName, null)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ): Boolean {
        if (requestCode != PERMISSIONS) return false
        val request = pendingStart ?: return false
        pendingStart = null
        val activity = activityBinding?.activity
        when {
            activity == null -> request.result.error("activity_unavailable", null, null)
            grantResults.isEmpty() || grantResults.any { it != PackageManager.PERMISSION_GRANTED } ->
                request.result.error("permission_denied", null, null)
            else -> startTrial(activity, request)
        }
        return true
    }

    private fun startTrial(activity: Activity, request: StartRequest) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            request.result.error("unsupported", null, null)
            return
        }
        try {
            ProbeService.start(activity, request.foreground)
            request.result.success(null)
        } catch (error: RuntimeException) {
            request.result.error("start_failed", error.javaClass.simpleName, null)
        }
    }

    /** 停止済みの試行ログについて、利用者に保存先を選んでもらう。 */
    private fun requestExport(activity: Activity, result: MethodChannel.Result) {
        if (pendingExport != null || pendingStart != null || ProbeService.running) {
            result.error("busy", null, null)
            return
        }
        if (!TrialJournal.file(activity).isFile) {
            result.error("no_csv", null, null)
            return
        }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_TITLE, "encounter-ble-${System.currentTimeMillis()}.csv")
        pendingExport = result
        try {
            activity.startActivityForResult(intent, EXPORT)
        } catch (error: RuntimeException) {
            pendingExport = null
            result.error("export_failed", error.javaClass.simpleName, null)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode != EXPORT) return false
        val result = pendingExport ?: return false
        pendingExport = null
        if (resultCode == Activity.RESULT_CANCELED) {
            result.success(false)
            return true
        }
        val activity = activityBinding?.activity
        val uri = data?.data
        if (resultCode != Activity.RESULT_OK || activity == null || uri == null) {
            result.error("export_failed", null, null)
            return true
        }
        try {
            val output = activity.contentResolver.openOutputStream(uri) ?: throw IOException()
            output.use { stream -> TrialJournal.file(activity).inputStream().use { it.copyTo(stream) } }
            result.success(true)
        } catch (error: IOException) {
            result.error("export_failed", error.javaClass.simpleName, null)
        } catch (error: RuntimeException) {
            result.error("export_failed", error.javaClass.simpleName, null)
        }
        return true
    }

    private data class StartRequest(val foreground: Boolean, val result: MethodChannel.Result)

    private companion object {
        const val PERMISSIONS = 4801
        const val EXPORT = 4802
    }
}
