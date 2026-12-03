# BLEすれ違い通信のAndroid実機検証

Device PlaygroundのAndroid 12以降（API 31+）向け実験。試験者が各端末で「試行を開始」を押した間、各端末が同時に広告・スキャンを行う。ネット接続を切ったままID交換を測定できる。アカウントやサーバーの設定は不要。

## 導入

JDK 17以上、FVM、FlutterのAndroidビルドに必要なSDKとPlatform Toolsを用意する。リポジトリのルートでdebug APKをビルドし、Android端末2台以上にインストールする。

```sh
fvm flutter pub get
fvm flutter build apk --debug
adb -s "$DEVICE_A" install -r build/app/outputs/flutter-apk/app-debug.apk
adb -s "$DEVICE_B" install -r build/app/outputs/flutter-apk/app-debug.apk
```

各端末でBluetoothをオンにし、Device Playgroundのホームから「BLEすれ違い測定」を開く。初回の試行開始時に「近くのデバイス」の権限を許可する。通知付きモードではAndroid 13以降で通知の許可も求める。データ通信とWi-Fiは切り、Bluetoothだけオンにする。試行開始ごとにアプリが新しい乱数を発行するので、自分の試行IDを控えて相手の受信ログと対応させる。

**モード**　チェックありは、画面表示中の明示操作からconnectedDeviceのforeground service（FGS）を開始する。ホームやロックに移っても通知から停止できる。チェックなしは同じ広告・スキャン条件の通常Serviceで、バックグラウンド実行制限の対照とする。「アプリが背景にあること」と「FGSを使っていること」を別々に記録する。スキャンはサービスデータで絞り込み、BALANCED、レポート遅延0、広告はBALANCED・MEDIUM出力で固定した。OSの省電力・プロセス停止・OEM差やスキャン開始回数制限を実測する。起動失敗やプロセス消失後の自動再開は行わない。[Androidの背景BLE](https://developer.android.com/develop/connectivity/bluetooth/ble/background)・[FGSの種別](https://developer.android.com/develop/background-work/services/fgs/service-types#connected-device)・[Bluetooth権限](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions)

**パケット**　接続を要求しないLegacy AdvertisingのService Dataに専用128-bit UUID、バージョン1バイト、乱数8バイトを載せる。AD構造の長さ・型2バイト、UUID16、データ9で27バイト。Flagsの3バイトを見込んで計30バイトであり、31バイト内に収まる。別のUUIDリスト、端末名、Tx Power、スキャン応答は載せない。長さ・バージョン不一致は破棄する。この8バイトの乱数は試行の照合に使う。

**保存と停止**　MAC・端末名・GPSを記録せず、広告の試行IDと試行内時間をAndroidのバックアップ対象外にあるアプリ専用領域に保存する。試行IDはアカウントに関連付けない。同一試行中は同じIDが電波で観測できる。停止ボタン、通知の停止、または30分のタイマーで計測を終える。タイマーはdeep sleep中の端末を起こさない。試験終了時に両端末で停止を確認する。

## 測定条件

開始前に端末別の機種・OS/build・節電設定・電池残量、持ち方・衣服・混雑度、試行長、時計合わせの誤差を紙または測定表に控える。参加端末はA/B/Cなどのラベルで管理する。

| 条件 | A/B の状態 | 操作 |
| --- | --- | --- |
| 対照 | 前面 / 前面 | 同じ机または一定の距離で60秒滞在 |
| 背景片側 | 前面 / ホーム画面 | 送受の両方向を記録し、端末を入れ替える |
| 背景両側 | ホーム / ホーム | 移行直後と、5分以上背景に置いた後を分ける |
| ロック | 両端末ロック | 画面消灯と実際のロックを別途確認し、移行直後と待機後を分ける |
| 短時間の通過 | 上記各画面条件 | 端末を約1 mですれ違わせ、近接を約3秒に揃える。実際の時間を記録 |
| ポケット | 同じ動線・画面条件 | 手持ちとポケット、端末の向きを分ける |
| 複数台 | A/B/C同時 | 各受信側で他の2つのIDを識別し、6方向それぞれの成否を記録 |
| 重複・滞在 | 一定距離に60秒 | first/totalの同一トークンのカウントと最初・最後を比較する |
| 電池 | 背景30分を同じ時間で反復 | 無線試験停止の対照、通常Service、FGSを同じ機種・輝度・電波条件で比較 |

同一機種だけで結論を出さず、可能なら複数のメーカー・OS組み合わせで行う。各行を通常Service・FGSそれぞれで**最低10回**、短時間通過のようにばらつく条件は回数を増やす。方向A→BとB→Aは別の結果とする。電池試験では計測中に充電せず、前後のBatteryStats・充電カウンタ（端末対応時）と経過時間を記録する。全端末で同じ設定・時間を使い、端末全体の消費に他アプリや画面の消費も含まれることを記す。電池%に差が出なければ測定分解能不足として区別する。[Androidの電力測定](https://developer.android.com/topic/performance/power/setup-battery-historian)

1. 毎回別の試行IDを使う。電波遮蔽袋などで開始前の近接を避け、両端末で「広告中・スキャン要求済み」まで確認する。必要な背景・ロック・待機の条件を整える。短時間に何度も開始するとOSのスキャン回数制限がかかり得るため、試行間隔も記録する。
2. 両端末の時計を合わせた後、通信を切る。袋を開けた時刻、または動線上の所定の距離へ入った時刻を共通時刻 `t0`、遮蔽を戻した時刻を `t1` とする。ポケットの位置を固定し、測定中は端末を操作しない。BLEは所定距離の外側でも届くため、時刻窓の前に対象IDが届いた試行は別記して再測定する。
3. 終了後に両端末で停止し、**次の開始前**に各端末の「直近のCSVを保存」で退避する。debug buildなら `adb -s "$DEVICE_A" exec-out run-as com.example.deviceplayground cat no_backup/encounter-ble-latest.csv > A.csv` でも取得できる。CSVに出る試行IDと時刻は参加者の照合用であり、PRへは端末ラベルの集計だけを掲載する。
4. 開始行の `epoch` は開始時のUTCエポックミリ秒。対象トークンの最初の受信は `epoch + first_ms` で換算し、`t0` からの差を latency_ms とする。OSが渡したScanResultの単調時計を使う。イベントの `elapsed_ms` との差はコールバック遅延の目安になる。測定中の時計変更や時計誤差内の境界事例を特定する。ロック解除後の遅延配送も明記する。
5. [測定表](measurements.csv) を `trial-results.csv` にコピーし、1試行・1方向につき1行記録する。近接窓内の受信を `hit`、時間内に観測できないケース（OSによるサービス停止を含む）を `miss` とする。開始前受信・手順ミス・測定時刻が不明なケースのみ `invalid` とし理由を残す。CSVで `stop` が欠落した場合はプロセス終了などの可能性がある。最終total未取得は0件と断定せず、最初の受信ログ・OS状態と照合する。
6. このガイドのディレクトリで `python3 summarize.py trial-results.csv` を実行し、条件・方向ごとの有効試行数、検出率、失敗数、無効数、検出した試行の中央値・p95を出す。各試行の `packet_count` は停止までの生広告数。同一試行内の複数広告を再会として数えない。失敗理由、端末の設定、電池差は集計に添えて残す。

## iOSの見通し

| 組み合わせ | 検証が必要な点 |
| --- | --- |
| Android ↔ Android | 本アプリで広告とフィルター付きスキャンを同時実行し、特に背景・ロック時の成立条件を測る。 |
| iOS ↔ iOS | Core Bluetoothでは背景モードの宣言が必要。背景で広告するサービスUUIDはoverflow領域に入り、そのUUIDを明示して探すiOS端末だけが発見できる。背景スキャンでは重複通知がまとめられ、全スキャナが背景だと検出間隔も延びる。専用サービスUUIDで発見して接続後にGATT characteristicを読む方式を独立PoCで試す。 |
| Android → iOS | iOS前面スキャンで本Service Dataの受信可否を実機測定する。Androidの現行フレームは独立したサービスUUID一覧を載せていないため、背景でのサービス指定スキャン一致を仮定しない。必要なら発見用広告とGATT交換を評価する。 |
| iOS → Android | `CBPeripheralManager.startAdvertising` が受け付けるキーはlocal nameとservice UUIDsに限られ、現行の8バイトService Dataをそのまま発信できない。背景でのoverflowはAndroid向けの発見経路として使えない。前面でのGATT方式と背景成立性を分けて測る。 |

Apple公式の [startAdvertising](https://developer.apple.com/documentation/corebluetooth/cbperipheralmanager/startadvertising(_:)) と [Core Bluetooth Background Processing](https://developer.apple.com/library/archive/documentation/NetworkingInternetWeb/Conceptual/CoreBluetooth_concepts/CoreBluetoothBackgroundProcessingForIOSApps/PerformingTasksWhileYourAppIsInTheBackground.html) を参照した。

## 実機結果と本番判断

Android実機での試行数は0。背景・ポケット内の検出率、ロック時の遅延、消費電力、iOS相互運用はいずれも未測定。製品への組み込み可否は実測後に判断する。評価者は測定前に最低検出率・近接時間・電池負担の許容値を決め、端末別・方向別に比較する。目標に満たない条件では、利用可能なOS/条件に限定する案、利用者が明示的に開始する前面のみの交換、QRコード等の代替案を併記して判断する。
