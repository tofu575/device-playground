/// BLEの対応可否、試行状態、直近のCSVの有無を表示するための値です。
final class BleEncounterStatus {
  const BleEncounterStatus({
    required this.supported,
    required this.running,
    required this.message,
    required this.ownToken,
    required this.hasCsv,
  });

  final bool supported;
  final bool running;
  final String message;
  final String ownToken;
  final bool hasCsv;
}
