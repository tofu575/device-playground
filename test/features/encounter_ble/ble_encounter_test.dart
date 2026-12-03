import 'package:device_playground/app/device_playground_app.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';

/// ホームから測定画面を開き、試行操作と結果表示がAndroid側の状態と連動することを確認します。
void main() {
  testWidgets(
    'starts and stops an ordinary trial and exports its CSV',
    (tester) async {
      const channel = MethodChannel('device_playground/encounter_ble');
      final messenger =
          TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
      var running = false;
      var hasCsv = false;
      messenger.setMockMethodCallHandler(channel, (call) async {
        switch (call.method) {
          case 'status':
            return <String, Object>{
              'supported': true,
              'running': running,
              'message': running ? '広告中・スキャン要求済み' : '停止中',
              'ownToken': running ? '0102030405060708' : '',
              'hasCsv': hasCsv,
            };
          case 'start':
            expect(call.arguments, {'foreground': false});
            running = true;
            return null;
          case 'stop':
            expect(running, isTrue);
            running = false;
            hasCsv = true;
            return null;
          case 'exportCsv':
            expect(hasCsv, isTrue);
            expect(running, isFalse);
            return true;
          default:
            fail('Unexpected BLE method ${call.method}');
        }
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));

      await tester.pumpWidget(const DevicePlaygroundApp());
      await tester.tap(find.text('BLEすれ違い測定'));
      await tester.pumpAndSettle();

      await tester.tap(find.byType(SwitchListTile));
      await tester.tap(find.text('試行を開始'));
      await tester.pumpAndSettle();
      expect(find.text('広告中・スキャン要求済み'), findsOneWidget);
      expect(find.text('自分の試行ID 0102030405060708'), findsOneWidget);

      await tester.tap(find.text('停止'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('直近のCSVを保存'));
      await tester.pumpAndSettle();
      expect(find.text('CSVを保存しました'), findsOneWidget);

      await tester.pageBack();
      await tester.pumpAndSettle();
    },
    variant: const TargetPlatformVariant({TargetPlatform.android}),
  );

  testWidgets(
    'does not offer the Android BLE experiment on iOS',
    (tester) async {
      await tester.pumpWidget(const DevicePlaygroundApp());

      expect(find.text('Haptics'), findsOneWidget);
      expect(find.text('BLEすれ違い測定'), findsNothing);
    },
    variant: const TargetPlatformVariant({TargetPlatform.iOS}),
  );
}
