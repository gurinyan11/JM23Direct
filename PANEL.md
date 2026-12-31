# JM23 Panel DEMO v0.2

JM23Direct v0.1.2（e90d520）から分けた画面試験用ブランチです。TB320FCでの確認には **panel だけ** を使います。車載のアプリやログはそのまま残せます。

## 試し方

- アプリ名は JM23 Panel 0.2 DEMO、ID は `jp.jm23.direct.panel`。画面上段の DEMO が目印です。通信・記録・センサー取得はなく、表示値はすべて仮です。
- 「走行」は左右にドラッグすると吸気絶対圧（緑）、上下で負荷率（橙）が変わります。左端に吸気温、右端に水温、中央に航続距離、下段に平均燃費・Control 1・電圧・ODOを置きました。
- 「傾斜・TPMS」は右へドラッグで車両右側が下がり、上へドラッグで前上がりになります。後方から見た車体です。画面左が車両左です。FL・FR・RL・RR は左前・右前・左後・右後。引出線は各車輪中心から描き、隠れた部分は車体で覆います。
- 「自動再生」で選択中の画面が動きます。「一時停止」またはメーターに触れて停止、「初期値」で水平、既定の走行値に戻ります。アプリが前面を離れると再生を休止します。
- 角度の範囲 ±20° と空気圧の単位 bar は試作用です。警告や安全基準を表す目盛りではありません。

## AndroidIDEでの再ビルド

作業ディレクトリに変更のない main から始めます。既存の開発環境を使い、展開や上書き取り込みはありません。

```sh
cd /storage/internal_new/project/JM23Direct &&
export JAVA_HOME=/opt/java/jdk-17.0.20.1+1 &&
export PATH="$JAVA_HOME/bin:$PATH" &&
git fetch origin &&
git checkout feature/vfd-panel &&
sh tests/run.sh &&
./gradlew :panel:assembleDebug
```

IDE内の `panel/build/outputs/apk/debug/JM23Panel-v0.2-debug.apk` を取り出します。通信試験の作業に戻るには `git checkout main`。別の署名で作成した同名アプリへの上書きはできません。

## 実車向けコードの差分

- この枝の `:app:assembleDebug` は本体用の JM23Direct-v0.1.2-ui2-debug.apk を生成します。IDは従来どおり `jp.jm23.direct` です。端末でのUI確認だけなら本体の更新は不要です。
- 本体のVFDは英語表示のままです。従来画面から「VFD」で走行画面へ、「標準」で戻ります。下段の通信状態・RX・rpm、タップ診断、接続とログを維持します。無効応答時の保持と失効は従来の受信判定に従います。
- Control 1は旧JM23の BridgeService.extractControl1 と同じ 61 00 後の data[15] を使います。CSV列、2100要求、Bluetooth、保存、自動起動は変更していません。航続距離、平均燃費、ODOは実データが入るまで横棒です。
- 共通描画は app 内の jp.jm23.panel に集めています。デモの値と操作は panel 内の PreviewActivity だけにあり、本体には入りません。傾斜・TPMSはデモのみです。TPMS用APKや外部傾斜センサーへの接続はまだありません。
- tests/run.sh は受信・CSV・Control 1に加え、バーの範囲、傾きの符号、角度の全組合せで車体が描画範囲に収まることを検査します。実機での文字サイズ・操作感や車両上の値は別途確認が必要です。

## v0.2 の比較

- 表示名は Caption.java で日本語と英語を管理します。デモ初期表示は日本語。上段の「EN」「日本語」で数値と角度を維持したままメーターの表記を切り替えます。ボタンと単位は共通です。Control 1 の「燃料制御1」は仮称です。
- 数値はタイヤ温度も含めて7セグメント表示です。斜めバー幅は16から21、温度バー幅は42から52に変更。車体は屋根・窓・肩の角を丸め、カメラを後方に寄せました。
- 同じAndroidIDE署名で更新する場合は通常のビルドを使います。前の配布版と署名が異なる場合に並べて比較できるよう、今回の配布APKは `./gradlew -PpanelCompare :panel:assembleDebug` で作成し、IDを `jp.jm23.direct.panel.compare` にしています。デモ2種と本体は互いのデータを読み書きしません。
