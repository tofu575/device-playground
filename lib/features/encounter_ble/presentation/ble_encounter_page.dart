import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../model/ble_encounter_status.dart';
import '../service/ble_encounter_service.dart';

/// BLEの送受信試行を開始・停止し、試行IDと直近のCSVを確認できる画面です。
final class BleEncounterPage extends StatefulWidget {
  const BleEncounterPage({super.key});

  @override
  State<BleEncounterPage> createState() => _BleEncounterPageState();
}

/// 画面の表示中だけ測定状態を更新し、Androidの操作結果を反映します。
final class _BleEncounterPageState extends State<BleEncounterPage> {
  final _service = const BleEncounterService();
  late final AppLifecycleListener _lifecycle;
  Timer? _poll;
  BleEncounterStatus? _status;
  String? _statusError;
  String? _feedback;
  bool _foreground = true;
  bool _busy = false;
  bool _readingStatus = false;

  @override
  void initState() {
    super.initState();
    _lifecycle = AppLifecycleListener(
      onResume: _startPolling,
      onInactive: _stopPolling,
    );
    _startPolling();
  }

  @override
  void dispose() {
    _stopPolling();
    _lifecycle.dispose();
    super.dispose();
  }

  /// 再開直後に状態を確認し、停止通知や受信結果を定期的に取り込みます。
  void _startPolling() {
    _stopPolling();
    unawaited(_readStatus());
    _poll = Timer.periodic(const Duration(milliseconds: 500), (_) {
      if (!_busy) unawaited(_readStatus());
    });
  }

  void _stopPolling() {
    _poll?.cancel();
    _poll = null;
  }

  Future<void> _readStatus() async {
    if (_readingStatus) return;
    _readingStatus = true;
    try {
      final status = await _service.readStatus();
      if (!mounted) return;
      setState(() {
        _status = status;
        _statusError = null;
      });
    } on PlatformException catch (error) {
      if (!mounted) return;
      setState(() => _statusError = '測定状態を取得できませんでした（${error.code}）');
    } finally {
      _readingStatus = false;
    }
  }

  /// 権限や保存先のダイアログが開いている間は、別の操作を開始できないようにします。
  Future<void> _operate(
    String operation,
    Future<String?> Function() action,
  ) async {
    setState(() {
      _busy = true;
      _feedback = null;
    });
    try {
      final feedback = await action();
      if (mounted) setState(() => _feedback = feedback);
    } on PlatformException catch (error) {
      if (!mounted) return;
      setState(() {
        _feedback = error.code == 'permission_denied'
            ? '必要な権限が許可されていません。設定を確認して再試行してください。'
            : '$operationできませんでした（${error.message ?? error.code}）';
      });
    } finally {
      if (mounted) {
        await _readStatus();
        if (mounted) setState(() => _busy = false);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final status = _status;
    final canOperate =
        !_busy && _statusError == null && status?.supported == true;
    final running = status?.running ?? false;
    return Scaffold(
      appBar: AppBar(title: const Text('BLEすれ違い測定')),
      body: ListView(
        padding: const EdgeInsets.all(20),
        children: [
          if (_statusError case final error?) Text(error),
          if (status == null && _statusError == null)
            const Center(child: CircularProgressIndicator()),
          if (status?.supported == false)
            const Text('この実験にはBLE対応のAndroid 12以降の端末が必要です。'),
          if (status case final trial? when trial.supported) ...[
            Text(trial.message, style: Theme.of(context).textTheme.titleMedium),
            if (trial.ownToken.isNotEmpty)
              SelectableText('自分の試行ID ${trial.ownToken}'),
            const SizedBox(height: 12),
            const Text('開始すると今回だけの試行IDを発信し、他の実験端末を探します。次の開始で前回のCSVを上書きします。'),
            SwitchListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('通知付きのフォアグラウンドサービスを使用'),
              value: _foreground,
              onChanged: canOperate && !running
                  ? (enabled) => setState(() => _foreground = enabled)
                  : null,
            ),
            FilledButton(
              onPressed: canOperate && !running
                  ? () => _operate('開始', () async {
                      await _service.start(foreground: _foreground);
                      return null;
                    })
                  : null,
              child: const Text('試行を開始'),
            ),
            OutlinedButton(
              onPressed: canOperate && running
                  ? () => _operate('停止', () async {
                      await _service.stop();
                      return null;
                    })
                  : null,
              child: const Text('停止'),
            ),
            OutlinedButton(
              onPressed: canOperate && !running && trial.hasCsv
                  ? () => _operate('CSVを保存', () async {
                      return await _service.exportCsv() ? 'CSVを保存しました' : null;
                    })
                  : null,
              child: const Text('直近のCSVを保存'),
            ),
            if (_feedback case final feedback?)
              Semantics(liveRegion: true, child: Text(feedback)),
          ],
        ],
      ),
    );
  }
}
