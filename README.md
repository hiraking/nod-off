# Nod Off

寝る前の「あと 30 分だけ聴く」ための、Android のスリープタイマー。

クイック設定のタイルを 1 回タップすると、既定の時間（初期値 30 分）でタイマーが始まります。時間になると、15 秒かけて音量を下げてから、再生中のメディアを**一時停止**し、音量を元に戻します。強制終了ではなく一時停止なので、再生アプリの視聴位置は残ります。

- スリープタイマーを持たない動画・音声アプリのために作りました。再生中のアプリはどれでも一時停止します
- 自分専用で、Play ストアには出していません。動作を確かめたのは Galaxy S26（Android 16・API 36）だけです
- 見た目と文言の決まりは [DESIGN.md](DESIGN.md)、動きの決まりは [設計書](docs/superpowers/specs/2026-11-11-nod-off-mvp-design.md)

## 使い方

| 操作 | 動き |
|---|---|
| タイルをタップ | 既定の時間でタイマーを始めます。動いているとき（音量を下げている途中も）にタップすると、キャンセルします |
| タイルを長押し | 設定画面を開きます |
| 通知の「+10 分」 | 残り時間に 10 分足します |
| 通知の「キャンセル」 | タイマーを止めます。音量を下げている途中なら、すぐに元に戻します |

## ほかのアプリからの操作

同じ署名のアプリだけが、ContentProvider の `call` でタイマーを操作できます。署名が違うアプリ（adb の shell を含む）は `SecurityException` で断られます。自分専用の音声アシスタント beck から、声でのタイマー操作に使っています。

- authority：`io.github.hiraking.nodoff.timer`（`content://io.github.hiraking.nodoff.timer`）
- method：`start`・`extend`・`cancel`・`status`
- 引数：`minutes`（Int、1〜180 分）。`start` で省くと既定の時間、`extend` で省くと 10 分
- 返事：`version`（1）・`ok`・`result`（`started`／`extended`／`cancelled`／`status`／`not_running`／`bad_args`）・`state`（`idle`／`running`／`fading`）・`remaining_ms`（動いているときだけ）・`minutes`（`start` で使った分）・`listener_access`
- 動いていないときの `extend`・`cancel` は `not_running`（`ok` は true）。知らない method や範囲の外の `minutes` は `bad_args`（`ok` は false）

## ビルドと入れ方

```bash
# local.properties に sdk.dir を書いておく（git には入れない）
./gradlew testDebugUnitTest assembleDebug --console=plain
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

署名は debug の鍵です。

## 初回の準備

アプリ（ランチャーの Nod Off）を開くと、「準備」の欄に 3 項目が出ます。右の「許可 ›」「追加 ›」を順に押してください。すべて済むと、準備の欄は消えます（あとで許可が外れたら、また出ます）。

1. **通知へのアクセス**：再生中のアプリに一時停止を送るのに使います。開いた一覧で Nod Off をオンにします
2. **通知の表示**：タイマー中の残り時間と「+10 分」「キャンセル」の通知に使います
3. **タイルを追加**：クイックパネルに Nod Off のタイルを足します

既定の時間は、同じ画面の「既定の時間（分）」で 15／20／30／45／60 分かカスタム（1〜180 分）から選びます。

> **補足**：省電力モードを使っていると、再生アプリによっては、画面を消したあと次の動画へ進めずに止まることがあります（Udemy など）。その場合は、そのアプリのバッテリー設定を「制限なし」にしてください。

## 開発用（debug ビルドだけ）

何秒後に終わるタイマーを adb から始められます（秒数はフェードの 15 秒より長くします）。

```bash
adb shell am broadcast -a io.github.hiraking.nodoff.DEBUG_START \
  -n io.github.hiraking.nodoff/.TimerActionReceiver --ei seconds 45
```

## ライセンス

[MIT](LICENSE)
