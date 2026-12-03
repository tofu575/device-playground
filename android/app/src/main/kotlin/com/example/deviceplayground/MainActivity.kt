package com.example.deviceplayground

import com.example.deviceplayground.encounterble.BleEncounterPlugin
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine

/** Device Playgroundを起動し、AndroidのBLE実験を登録します。 */
class MainActivity : FlutterActivity() {
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        flutterEngine.plugins.add(BleEncounterPlugin())
    }
}
