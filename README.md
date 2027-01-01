# JM23 Direct v0.1.4（ECU・WT901C・TPMS）

`feature/usb-sensors` は実車で使用した v0.1.3（bdf95dd）からの更新です。接続操作をまとめ、JM23TPMS ver11 の受信・換算処理を取り込みました。燃料積算・ODO・旧アプリの保存データには触れません。

## S8MSでの初回確認

1. 旧JM23TPMS、純正TPMSアプリ、Serial USB Terminalは停止し、試験中はMacroDroidの旧アプリ起動も止めます。旧アプリは残します。ELM327を使用する別アプリも停止します。
2. Directを起動し、最初にペアリング済みのOBDIIを選択します。接続先は次回以降も保持します。AndroidがUSB許可を求めたら各機器を確認して許可します。
3. 「走行」でECUのRX増加を確認します。「傾斜・TPMS」で角度と四輪の値を確認し、いったん「走行」に戻って再度「傾斜・TPMS」を開きます。角度のRXと四輪の受信回数が進んでいるか、画面タップで確認します。
4. 停車中にUSBを片方ずつ外し、残りの受信、取り外した側の表示失効、挿し戻し後の再識別を確認します。ACC OFF/ON後の復帰は別に確認します。ハブ側で両方が切れた場合はUSB履歴のCLOSEとATTACHも確認します。
5. 左上「JM23 DIRECT」→「USB・TPMS履歴をCSV保存」。直近2,000件をアプリ内に保存し、`Download/JM23_DIRECT/` へコピーします。保存前の履歴はメモリ内に限ります。ECUのCSVは全切断後に「ログ」から取り出します。

[機器管理と判定条件](PANEL.md)を参照してください。下記のテストはビルド環境での検査です。S8MSでの同時通信、ACC通知、USB再許可、ハブ動作の確認は実車で行います。

## AndroidIDEでの更新

既存の作業ツリーに未保存の変更がない状態で実行します。初回の checkout はリモートの同名ブランチを追跡します。

```sh
cd /storage/internal_new/project/JM23Direct &&
export JAVA_HOME=/opt/java/jdk-17.0.20.1+1 &&
export PATH="$JAVA_HOME/bin:$PATH" &&
git fetch origin &&
git checkout feature/usb-sensors &&
git pull --ff-only origin feature/usb-sensors &&
sh tests/run.sh &&
./gradlew :app:assembleDebug
```

出力先は `app/build/outputs/apk/debug/JM23Direct-v0.1.4-debug.apk`。アプリIDは `jp.jm23.direct`、versionCodeは5です。同じAndroidIDEの署名で更新します。署名が合わないときは既存アプリとログを残してください。

## USB拡張とテスト

- 新しい通信形式には、受信バッファを個別に持つ `SensorProfile.Decoder` と検証済みデータの反映・クリア処理を用意します。通信速度、識別待ち時間、無応答時間は機種ごとに指定します。
- 同じ変換器なら `UsbHub` で `register(Ch340Port.DRIVER, profile)` を追加します。別方式の変換器は `UsbPort` とVID/PIDを指定するDriverを追加します。登録した機器だけを開きます。機器管理メニューは登録済みのプロファイルから生成します。表示項目やCSV固有の列は個別に実装します。
- 同一プロファイルは同時に1台。全く同一のデータを送る複数個体の固定割り当ては未対応です。未登録のCH340機器も同一VID/PIDの場合は識別のためにポートを開き、速度を切り替えます。機器本体へのシリアル送信は行いません。
- `sh tests/run.sh` でECU、表示、傾斜、TPMSを検査します。追加で絶対パスの旧JM23TPMS ver11 CSV、Direct傾斜CSVの順に2引数を渡すと両方を照合できます。実ログはリポジトリに含めません。
- `sh tests/usb.sh` でUSB管理の模擬試験を実行します。JVM上でAndroid APIを代用し、2台の順序入替、権限拒否・再許可、個別停止、抜き差し、全停止と再開、第3の架空デバイスを確認します。

---

以下は分岐元 main の記録です。上記のブランチに main の更新コマンドを重ねて実行する必要はありません。

# JM23 Direct v0.1.2

AZ-OFFROAD JM23W 7型（K6A）専用の通信試験版。ELM327から `2100` を直接取得します。v0.1.1でTB320FCとS8MSの実車ログを取得済みです。v0.1.2の変更対象は受信判定、表示と記録です。ELMの設定、要求後の待機時間、換算式は維持しています。

## AndroidIDEで既存プロジェクトを更新

ターミナルで既存のJM23Directのmainを更新します。作業中の変更がある場合は先に退避してください。

```sh
cd /storage/internal_new/project/JM23Direct &&
export JAVA_HOME=/opt/java/jdk-17.0.20.1+1 &&
export PATH="$JAVA_HOME/bin:$PATH" &&
git pull --ff-only origin main &&
sh tests/run.sh &&
./gradlew :app:assembleDebug
```

成功したらIDEのツリーから `app/build/outputs/apk/debug/JM23Direct-v0.1.2-debug.apk` を取り出し、同じ署名のv0.1.1に上書きします。アプリIDは `jp.jm23.direct`、versionCodeは3です。署名が合わない場合はインストールを中断し、旧アプリとログを残してください。

## 応答と表示

- 長さ行 `092` と連続した番号付き行があり、末尾に独立した `BUFFER FULL` 行がある場合、146バイト揃った応答も検査します。行順、各行の桁数、先頭 `61 00`、値の範囲の検査に合格すれば警告付きで採用します。アダプターの警告は画面とCSVに残します。
- 末尾の欠損は従来どおり、先頭101バイトが揃う場合に限って利用します。最後の半端な16進1桁は換算に使いません。欠損分は補いません。
- 無効時は「前回値を表示中」と示し、最後の有効受信から2.5秒で表示を失効させます。画面の判定周期は250msです。無効時に時刻やRXを更新せず、CSVの数値欄は空欄です。切断時は値を隠します。
- メーターをタップすると、その時点の受信内訳と直近の応答時間を確認できます。

## 実車での確認

1. 停車中に、TorqueとSZ-Viewerなど同じELM327を使うアプリの通信を止めます。既存アプリの削除・データ消去は不要です。自動起動マクロによる再接続にも注意してください。
2. ELM327をAndroid側でペアリングしておき、JM23 Directを開きます。「接続」で対象の機器を選びます。Android 12以降は「付近のデバイス」の許可が必要です。接続先は毎回指定します。
3. Bluetooth接続 → ELM初期化 → ECU応答待ちと進み、下表の受信状態を確認します。エンジン稼働中に、RXが継続して増えることと、rpm、水温、絶対圧が実車状態と整合することを確認します。メーター部をタップすると通信状態、直近の有効受信からの経過時間、有効時の噴射時間・車速等を表示します。
4. 30～60秒程度の記録後、「切断」を押し、表示が「接続」に戻ってから「ログ」で該当CSVを選びます。異常終了時もログ一覧を確認できます。
5. 「Download に保存」で内部共有ストレージの `Download/JM23_DIRECT/` に複製します。「保存先を選択」からシステムのファイル選択画面で任意の場所に書き出すこともできます。

メーターに仮の走行値は表示しません。接続中はアプリを背景に移してもフォアグラウンドサービスが動作します。通信終了はアプリまたは通知の「切断」で行います。自動再接続、ACC復帰、長時間連続運用は次段階です。

## 何を判定するか

| 記録 | 意味 |
| --- | --- |
| BT_UNAVAILABLE | 権限不足、Bluetooth無効、ペアリング済み機器がAndroidに見えない等 |
| START / SPP_CONNECTED | 試験開始／Bluetoothのシリアル接続成功 |
| INIT / INIT_ERROR | 設定コマンドと応答／想定外の設定応答 |
| RX | 完全受信（緑）。形式・長さ・値を確認した応答 |
| RX_FULL_WARN | 146バイト＋BUFFER FULL（黄）。全長を検査して採用 |
| RX_PARTIAL | 部分受信（黄）。detailに受信バイト数・半端な1桁の有無、replyに元の応答を保持 |
| INVALID | ECU拒否、NO DATA、行欠落、範囲外など。受信数に含めない |
| IO_ERROR / ERROR / STOP | 入出力異常／停止理由／終了 |

メーターのRXは `RX`、`RX_FULL_WARN`、`RX_PARTIAL` の合計です。採用後は500ms、無効時は1,000ms待機します。無効6回連続で停止します。Bluetooth切断、応答プロンプトの時間切れ、初期設定拒否はその場で停止します。手動切断後はCSV末尾の `STOP` と「手動停止」を確認します。

CSVは先頭14列の並びを維持し、2100応答用に次の3列を末尾に追加しました。時間はアプリ側での計測です。

| 列名 | 意味 |
|---|---|
| first_byte_ms | 要求開始から最初の1文字を読み取るまで |
| read_ms | 最初の1文字から終端 `>` を受け取り処理が戻るまで。前列との合計が elapsed_ms |
| valid_gap_ms | 前の有効応答完了から今回の有効応答完了まで。初回と無効時は空欄 |

ログ原本はアプリ専用領域 `files/trials/` に接続試験ごとに保存します。上限は1回約12 MiBで、上限に達すると試験を止めます。自動削除はしません。アプリのデータ削除やアンインストール前に必要なログを外部へ保存してください。CSVはUTF-8 BOM付、時刻はUnixミリ秒です。reply欄は終端の > を除いたELMの応答で、改行を文字列の \r と \n に置換します。接続途中でタイムアウトした場合の部分応答はdetail欄に入ります。

## 実装範囲

- 独立したアプリID `jp.jm23.direct`。旧JM23、TPMS、Torqueへのサービス接続・旧SharedPreferences読み書きなし。インターネット権限なし。
- ペアリング済みBluetooth Classic機器へのSPP接続。BLEおよび車載機固有の独自Bluetooth APIは対象外。
- 初期化順は `ATZ → ATE0 → ATL0 → ATS0 → ATH0 → ATTP6 → ATCAF1 → ATCFC1 → ATAL → ATSH7E0 → ATCRA7E8`。Protocol 6、11 bit CAN / 500 kbit/s、送信7E0、受信7E8。ECUへの要求は `2100` のみ。有効応答後500 ms待機。ATZはアダプターのリセットです。
- CAF1・ヘッダーなし。長さ行付きの分割応答、または連結済みの単一行を解析。表示には61 00を含め101バイト以上必要です。実機が別形式ならCSVで判定します。
- 7型用の変換式は[既存JM23 ver12](https://github.com/gurinyan11/JM23TorquePlugin/blob/3caf54d255fbcd83c6f0d859d8b1f0f9ce68ef45/app/src/main/java/jp/jb23/torqueplugin/BridgeService.java)から継承。応答の組み立て処理は独立版用に新設しました。
- 画面の5項目は吸気絶対圧、負荷、水温、吸気温、バッテリー電圧。絶対圧の円弧は20～200 kPaで、範囲超過時も数値は250 kPaまで表示します。航続距離・平均燃費は未計算のため「—」。車速・噴射時間・RPMは診断とCSVで確認できます。
- 燃料積算、満タン校正、ODO、全PID移植、傾斜計、TPMS、警報はこの版に含まれません。走行判断に用いる前の試験版です。

## 開発環境・テスト

Gradle 8.9、Android Gradle Plugin 8.7.3、compileSdk 35、minSdk 29、JDK 17。Gradle Wrapper同梱。プロジェクト直下で `sh tests/run.sh` を実行すると、合成データで受信処理・数値変換・CSV終端処理を検証できます。実車ログや署名鍵は含みません。
