# JM23 Direct 0.1.0 · 初回通信試験

AZ-OFFROAD JM23W 7型（K6A）／ATOTO S8MS Android 10向け。TB320FC Android 15でも起動・接続試験ができます。実車での成立は未確認です。

## 初回試験

1. 停車中に、TorqueとSZ-Viewerなど同じELM327を使うアプリの通信を止めます。既存アプリの削除・データ消去は不要です。自動起動マクロによる再接続にも注意してください。
2. ELM327をAndroid側でペアリングしておき、JM23 Directを開きます。「接続」で対象の機器を選びます。Android 12以降は「付近のデバイス」の許可が必要です。接続先は毎回指定します。
3. Bluetooth接続 → ELM初期化 → ECU応答待ち → ECU受信中と進むかを確認します。初回はエンジン稼働中に、RXが継続して増えることと、rpm、水温、絶対圧が実車状態と整合することを確認します。メーター部をタップすると通信状態、直近の受信からの秒数、有効時の噴射時間・車速等を表示します。
4. 30～60秒程度の記録後、「切断」を押し、表示が「接続」に戻ってから「ログ」で該当CSVを選びます。異常終了時もログ一覧を確認できます。
5. 「Download に保存」で内部共有ストレージの `Download/JM23_DIRECT/` に複製します。「保存先を選択」からシステムのファイル選択画面で任意の場所に書き出すこともできます。

メーターに仮の走行値は表示しません。接続中はアプリを背景に移してもフォアグラウンドサービスが動作します。通信終了はアプリまたは通知の「切断」で行います。自動再接続、ACC復帰、長時間連続運用は次段階です。

## 何を判定するか

| 記録 | 意味 |
| --- | --- |
| BT_UNAVAILABLE | 権限不足、Bluetooth無効、ペアリング済み機器がAndroidに見えない等 |
| START / SPP_CONNECTED | 試験開始／Bluetoothのシリアル接続成功 |
| INIT / INIT_ERROR | 設定コマンドと応答／想定外の設定応答 |
| RX | 61 00応答の形式・長さ・値のチェックを通過 |
| INVALID | ECU拒否、NO DATA、行欠落、範囲外など。受信数に含めない |
| IO_ERROR / ERROR / STOP | 入出力異常／停止理由／終了 |

メーターのRXは接続ごとの有効応答数です。無効な応答を受けた時点、または最後の有効応答から2.5秒後に古い値を隠します。無効応答は6回連続で停止します。Bluetooth切断、応答プロンプトの時間切れ、初期設定拒否はその場で停止します。

ログ原本はアプリ専用領域 `files/trials/` に接続試験ごとに保存します。上限は1回約12 MiBで、上限に達すると試験を止めます。自動削除はしません。アプリのデータ削除やアンインストール前に必要なログを外部へ保存してください。CSVはUTF-8 BOM付、時刻はUnixミリ秒です。reply欄は終端の > を除いたELMの応答で、改行を文字列の \r と \n に置換します。接続途中でタイムアウトした場合の部分応答はdetail欄に入ります。

## 実装範囲

- 独立したアプリID `jp.jm23.direct`。旧JM23、TPMS、Torqueへのサービス接続・旧SharedPreferences読み書きなし。インターネット権限なし。
- ペアリング済みBluetooth Classic機器へのSPP接続。BLEおよび車載機固有の独自Bluetooth APIは対象外。
- 初期化順は `ATZ → ATE0 → ATL0 → ATS0 → ATH0 → ATTP6 → ATCAF1 → ATCFC1 → ATAL → ATSH7E0 → ATCRA7E8`。Protocol 6、11 bit CAN / 500 kbit/s、送信7E0、受信7E8。ECUへの要求は `2100` のみ。正常応答後500 ms待機。ATZはアダプターのリセットです。
- CAF1・ヘッダーなし。長さ行付きの分割応答、または連結済みの単一行を解析。表示には61 00を含め101バイト以上必要です。実機が別形式ならCSVで判定します。
- 7型用の変換式は[既存JM23 ver12](https://github.com/gurinyan11/JM23TorquePlugin/blob/3caf54d255fbcd83c6f0d859d8b1f0f9ce68ef45/app/src/main/java/jp/jb23/torqueplugin/BridgeService.java)から継承。応答の組み立て処理は独立版用に新設しました。
- 画面の5項目は吸気絶対圧、負荷、水温、吸気温、バッテリー電圧。絶対圧の円弧は20～200 kPaで、範囲超過時も数値は250 kPaまで表示します。航続距離・平均燃費は未計算のため「—」。車速・噴射時間・RPMは診断とCSVで確認できます。
- 燃料積算、満タン校正、ODO、全PID移植、傾斜計、TPMS、警報はこの版に含まれません。走行判断に用いる前の試験版です。

## AndroidIDE

ZIPを展開し、従来の開発ディレクトリとは別に `JM23Direct` を配置します。Gradle 8.9、Android Gradle Plugin 8.7.3、compileSdk 35、minSdk 29、JDK 17を使用します。Gradle Wrapper同梱。

```sh
cd /storage/internal_new/project/JM23Direct
export JAVA_HOME=/opt/java/jdk-17.0.20.1+1
export PATH="$JAVA_HOME/bin:$PATH"
sh gradlew assembleDebug
```

生成先は `app/build/outputs/apk/debug/JM23Direct-v0.1.0-debug.apk`。GUI側とターミナル側が別の場合は既存のIDE内部コピー手順で取り出します。

配布APKは今回のビルド環境のデバッグ署名です。AndroidIDE側の署名とは異なるため、継続して上書き更新したい場合は初回からAndroidIDEでのビルドを推奨します。署名鍵は同梱していません。

`sh tests/run.sh` でJDK上の通信処理・変換・CSV試験を実行できます。合成データでの試験で、Bluetoothや車両は使用しません。
