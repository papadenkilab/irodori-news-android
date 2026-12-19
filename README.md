# いろどりニュース読み上げ

日本語の文章を Android 端末上で音声にして再生する非公式アプリです。[irodori-cpu](https://github.com/nyosegawa/irodori-cpu) に加えて、[chibi-tts / chibi-yomi](https://nyosegawa.com/posts/chibi-tts-and-chibi-yomi/) のWebAssemblyランタイムと日本語音声モデルをアプリに内蔵しています。Irodoriモデルを取り込んだ後、または内蔵chibi音声を選べば、音声合成は端末内で動作します。

入力した文章を標準、登録した声、内蔵chibi音声で読み上げます。

声の選択欄では、Irodoriの登録済み音声に加えて、追加のモデル登録なしで使える **chibi-tts · yamato / mio** も選べます。chibiは日本語向けで、速さ設定を利用します。Irodoriの話し方指示、感情タグ、デコーダーや声クローン設定はchibiには適用されません。chibi-yomiはchibi-ttsの日本語読み・アクセント解析に使われます。

## 追加機能

- **画面構成**: メイン画面は文章入力・声質選択・話し方の指示・
  数値スライダー・読み上げに絞り、声ファイルの登録、モデル、
  言語（language）から計算精度（precision）までは設定ページに分けました。
- 話し方の指示には、ニュース向けの落ち着いた中立的な読み上げを既定で設定します。
- **声ファイルの登録**: 設定ページで任意の `.voice.gguf` を複数まとめて
  登録でき、登録済みの声は一覧で「使う」「削除」を操作できます。
  メイン画面の声質は登録した声から選びます。
- **声クローン作成**: 設定ページで原稿を読み上げて録音（48kHzモノラル、
  最大115秒）し、名前を付けて声ファイルを作成・登録できます。
- **数値スライダー**: シード（seed）、ステップ数（steps）、速さ（speed）、
  長さの倍率（duration_scale）はスライダーで調整し、
  「既定値を使う」「毎回ランダム」の切り替えも付けました。
- **エンジンオプション**: スレッド数（threads）と計算精度
  （precision: int8 / bf16 / f32）を変更できます。声ファイルの登録・削除と
  あわせて、次回読み上げ時にエンジンを再起動して反映します。
- 設定は端末に保存され、次回起動時も保持されます。合成後に端末のメディア音量で再生し、**生成時間**と**音声の長さ**を表示します。生成時間には、起動時のモデル読み込みは含まれません。設定で生成時間の詳細表示を有効にすると、段階別の内訳も表示します。PDD-4step／PDD-2stepではデコーダーを標準・蒸留 w768・蒸留 w384から選べます。画面を開いている間は同じ合成プロセスでモデルを再利用します。

## その他の機能

- **ストリーミング再生**: 生成が終わる前に、できあがった分から再生を
  始めます。設定でオン／オフと、再生開始までのバッファ時間
  （0〜30秒、既定5秒）を変更できます。オフのときは生成完了後に
  再生します。停止ボタンで生成も止められます。
- **標準の声の長文**: 文ごとに分割して合成し、最初の文の続きとして
  声を引き継ぐので、途中で声が変わりません。
- **chibi-tts / chibi-yomi内蔵**: int4音声・読みモデルと公式WebAssemblyランタイムを同梱し、Irodoriとは別の声エンジンとして選べます。モデル一式は約11 MBです。
- **chibiカスタム音声**: chibi-ttsの`add-voice`で別途学習し、chibi-runtimeの変換ツールでGGUF化したモデルを設定から取り込めます。GGUF内の話者名を読み取り、声の選択欄に追加します。録音WAV、学習チェックポイント、Irodoriの`.voice.gguf`は対象外です。
- **メイン画面のモデル選択**: 複数モデルを取り込み済みの場合に表示します。
- **モデルの削除**: 設定ページで取り込み済みモデルを削除できます。
- **ダウンロード再開**: モデルのダウンロードが途中で切れても、途中まで
  保存して続きから再開します（自動で数回再試行）。
- **生成した音声の保存**: WAVファイルとして保存できます。
- **メモリ表示**: 詳細表示がオンのとき、リアルタイムのメモリ使用量と
  空き容量を表示します。
- 入力欄は文章に合わせて大きくなります。感情タグ・演技タグはIrodoriの声で
  使えます（chibiの声ではタグもそのまま読まれます）。
- **バックグラウンド再生**: 設定で切り替えられます（既定オン）。オンの
  ときはフォアグラウンドサービス＋通知（停止ボタン付き）で、画面を
  消しても最後まで再生します。

## RSSニュース

HTTPSのRSS 2.0 / Atom URLを登録してニュースを取得します。URLは複数行（1行に1件）またはカンマ・セミコロン区切りでまとめて登録でき、重複を除いて一括更新します。ソースを削除すると、そのソースから取得した記事と保存記事も端末から削除します。未読・保存フィルター、あとで聴く記事のストック、配信元を開くリンクを備えています。フィードの description / summary / content:encoded / Atom content から利用可能な本文を取り込み、提供されている場合は記事全文を読み上げます。記事の画像はフィードの media:thumbnail、media:content、enclosure、または本文HTML内の img URL から表示します。読み上げ中の全文表示は設定で切り替えられ、RSS記事にも適用されます。全文表示をOFFにしても、下部の現在文・文番号・記事リンクは表示し、読み上げ位置に合わせて現在の単語をハイライトします。記事ページを取得・解析するスクレイピングは行いません。読み上げ完了後、次の未読記事があれば2秒後に続けて読み上げます。待機中は「次の記事を中止」で取り消せます。RSS本文は端末内に保持し、音声合成も端末内で実行します。

ニュースソースはアプリに初期登録していません。記事や画像はAPKに同梱せず、ユーザーが追加したRSS/Atomから端末に取得・キャッシュします。

### 無料で購読できる公式RSSの例

以下は利用料なしで購読できる東京都の公式フィードです。アプリへの登録はユーザーが任意に行い、記事や画像をアプリには同梱しません。

- [My TOKYO 新着情報 RSS 2.0](https://www.my.metro.tokyo.lg.jp/rss/-/asset_publisher/rijn/rss) — [公式RSS案内](https://www.my.metro.tokyo.lg.jp/about/rss)には記事タイトル・リンク・説明・本文・サムネイル等が示されています。
- [東京都公式ホームページ 新着情報 RSS 2.0](https://www.metro.tokyo.lg.jp/index.html/-/asset_publisher/knkg/rss) — [公式RSS案内](https://www.metro.tokyo.lg.jp/policy/rss)には見出し・キャプション画像・記事全文・リンク情報が示されています。

「無料で購読できる」ことは、記事・画像を自由に再配布できることを意味しません。両方の公式案内は、RSSを使った再配布やサイト・アプリ等の構築について事前申請を求めています。東京都のサイトポリシーも掲載コンテンツの無断複製・転用を認めていません。公開アプリでの利用や商用利用を予定する場合は、各配信元に確認・申請してください。フィードごとの本文・画像・キャッシュ条件も登録前に確認してください。

## インストール

1. 下記の手順でソースからビルドします（パッケージ名は `io.github.papadenkilab.irodorinews` で、元の「いろどり読み上げ」と共存できます）。
2. [Irodori-TTS v5-Small-MF Q8_0 モデル（GGUF、約1.65 GB）](https://huggingface.co/sakasegawa/Irodori-TTS-v5-Small-MF-GGUF/resolve/6b7f6db8ff613a2c176af66abca74abef3164246/Irodori-TTS-1.3B-MF-v5-Q8_0.gguf) を端末の「ダウンロード」などに保存します。
3. Irodoriの声を使う場合は、設定ページでモデルファイルを取り込むか、モデル（MF／PDD-4step／PDD-2step／v5-Small）を選んでURLからダウンロードします。chibi-tts内蔵声は追加のモデル登録なしで利用できます。別途学習済みのchibi声は、設定ページの「chibi音声GGUFを取り込む」から登録します。
4. ニュース画面でRSS URLを追加するか、テキスト画面で文章を入力し、声の選択欄で使うエンジンを選んで「読み上げる」を押します。

プレビュー版は **Android 9 以上の ARM64 端末**を対象としています。実機検証環境は **Sony Xperia SOG02（Android 12）** です。IrodoriモデルはAPKと別配布で、1つあたり約1.65〜1.76 GBです。chibiモデルとランタイムはAPKに約11 MB含まれます。chibiモデルは起動時にサイズとSHA-256を検証します。

動作報告には端末名、Android バージョン、アプリのバージョンを添えてください。 [Issues](https://github.com/papadenkilab/irodori-news-android/issues)

## ソースからビルド

JDK 11 以上、CMake 3.20 以上、Git、zip、Android SDK Platform 35、Build Tools 35.0.0、Android NDK r29（29.0.14206865）を用意します。

```sh
git clone https://github.com/papadenkilab/irodori-news-android.git
cd irodori-news-android
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/29.0.14206865"
./build.sh
```

`dist/irodori-news-android-debug-arm64.apk` が生成されます。初回ビルドで上流のコミットを取得し、NDK でエンジンを組み込みます（Android向けパッチは不要になりました）。別途ダウンロードするIrodori-TTSの大容量モデルはビルドに不要です。chibi-tts/chibi-yomiの同梱GGUFとWebAssemblyランタイム（`assets/chibi/dist/`）はソースに含まれ、APKのアセットとして使われます。配布用 APK を署名する場合は、配布鍵の `IRODORI_KEYSTORE`、保護したパスワードファイルの `IRODORI_KEYSTORE_PASSWORD_FILE`、必要に応じて `IRODORI_KEY_ALIAS` を設定し、`./build.sh release` を実行します。

## クレジットとライセンス

- アプリは [Apache License 2.0](LICENSE) です。エンジンは [nyosegawa/irodori-cpu のコミット `76a4b65`](https://github.com/nyosegawa/irodori-cpu/commit/76a4b6505d38878f9ba7428b16a991ce5d1f4204)（「Release 0.2.0」コミット。まだタグ／リリースにはなっていません）をベースにしています。ARM64 NEON／SDOT などの Android 向け対応はエンジン本体に入っており、アプリ側のパッチはありません。
- モデルは MF／PDD-4step／PDD-2step／v5-Small から選べます（いずれも Q8_0 GGUF、サイズと SHA-256 を検証）。PDD はステップ数固定のため、ステップ指定は送りません。ライセンスと利用上の条件は [モデルカード](https://huggingface.co/Aratako/Irodori-TTS-v5-Small-MF#license--ethical-restrictions) を参照してください。GGUF は [speech.cpp の配布用変換](https://github.com/nyosegawa/speech.cpp/blob/main/docs/models/irodori-tts.md) です。
- 元アプリ [afjk/irodori-android](https://github.com/afjk/irodori-android)（Apache-2.0）をベースにした派生アプリです。派生元は、改造版の試作機能を入れたフォークの [feature/trial-features ブランチ](https://github.com/papadenkilab/irodori-android/tree/feature/trial-features) です。元アプリのプリセット声（声 A・B・C）は、生成元と再配布条件を確認できていないため、このリポジトリには含めていません。同梱する声は、由来を明記した下記のナレーター2種とchibi内蔵音声だけです。
- **ナレーター（合成）**はテキストだけから作ったオリジナルの架空音声です。Irodori-TTS v5-Small PDD-4step（MIT）で生成し、アプリのApache-2.0ライセンスで同梱します。実在人物の録音・Discord投稿は使っていません。由来、生成条件、利用条件は[音声アセットのライセンス案内](assets/VOICE_ASSET_LICENSE.md)を参照してください。 モデルのMITライセンス原文もAPKに同梱しています。
- **ナレーター（演技）**はQwen3-TTS VoiceDesign（Apache-2.0）で生成した90秒の日本語演技音声を参照にしています。実在人物の録音・模倣は使っていません。ライセンス原文と生成条件は[音声アセットのライセンス案内](assets/VOICE_ASSET_LICENSE.md)を参照してください。
- chibi-tts、chibi-yomiのコードと同梱モデルは各公式配布元・モデルカードにApache-2.0と記載されています。固定リビジョン、各ファイルのサイズとSHA-256、出典一覧は[同梱NOTICE](assets/chibi/NOTICE.md)、ライセンス本文は[`assets/chibi/`](assets/chibi/)にあるLICENSEファイルを参照してください。
