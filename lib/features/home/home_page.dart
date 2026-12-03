import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';

import '../encounter_ble/presentation/ble_encounter_page.dart';
import '../haptics/context/haptics_feature.dart';
import 'widgets/experiment_card.dart';

/// 実装済みのデバイス実験への入口を表示します。
final class HomePage extends StatelessWidget {
  const HomePage({super.key});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Device Playground')),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(20, 24, 20, 32),
        children: <Widget>[
          Text(
            'Experiments',
            style: Theme.of(
              context,
            ).textTheme.headlineSmall?.copyWith(fontWeight: FontWeight.w700),
          ),
          const SizedBox(height: 16),
          ExperimentCard(
            title: 'Haptics',
            description: 'Tactile feedback',
            icon: Icons.vibration_rounded,
            onTap: () => Navigator.of(context).push<void>(
              MaterialPageRoute<void>(builder: (_) => const HapticsFeature()),
            ),
          ),
          if (!kIsWeb && defaultTargetPlatform == TargetPlatform.android)
            ExperimentCard(
              title: 'BLEすれ違い測定',
              description: '近くの端末とのID交換を測定',
              icon: Icons.bluetooth_searching_rounded,
              onTap: () => Navigator.of(context).push<void>(
                MaterialPageRoute<void>(
                  builder: (_) => const BleEncounterPage(),
                ),
              ),
            ),
        ],
      ),
    );
  }
}
