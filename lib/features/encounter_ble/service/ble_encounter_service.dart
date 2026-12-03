import 'package:flutter/services.dart';

import '../model/ble_encounter_status.dart';

/// Android側のBLE試行を操作し、画面に必要な状態を取得します。
final class BleEncounterService {
  const BleEncounterService();

  static const _channel = MethodChannel('device_playground/encounter_ble');

  Future<BleEncounterStatus> readStatus() async {
    final data = await _channel.invokeMapMethod<String, Object>('status');
    if (data == null) throw PlatformException(code: 'missing_status');
    return BleEncounterStatus(
      supported: data['supported'] as bool,
      running: data['running'] as bool,
      message: data['message'] as String,
      ownToken: data['ownToken'] as String,
      hasCsv: data['hasCsv'] as bool,
    );
  }

  Future<void> start({required bool foreground}) =>
      _channel.invokeMethod<void>('start', {'foreground': foreground});

  Future<void> stop() => _channel.invokeMethod<void>('stop');

  Future<bool> exportCsv() async {
    final saved = await _channel.invokeMethod<bool>('exportCsv');
    if (saved == null) throw PlatformException(code: 'missing_export_result');
    return saved;
  }
}
