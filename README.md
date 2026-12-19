# いろどりニュース読み上げ

RSS / Atom の記事と、入力した文章を Android 端末上で音声にして再生する非公式アプリです。音声合成は端末内で行い、記事本文や入力文を外部の音声合成サービスへ送りません（RSS・記事画像・モデルの取得には通信を使います）。

音声エンジンは2系統あります。

- **Irodori-TTS**（[irodori-cpu](https://github.com/nyosegawa/irodori-cpu)）: 大容量モデル（約1.65〜1.76 GB）を別途取り込んで使います。標準の声、同梱ナレーター2種、登録した声ファイル、録音からの声クローンが使えます。話し方の指示や感情・演技タグも使えます。
- **chibi-tts / chibi-yomi**（内蔵）: WebAssemblyランタイムと日本語モデル（合計約11 MB）をアプリに同梱しているので、追加のモデル登録なしで **yamato / mio** の声が使えます。別途学習したchibi音声モデルも取り込めます。chibiは日本語向けで、速さ設定だけが適用され、Irodoriの話し方指示・感情タグ・デコーダー・声クローン設定は適用されません。

画面は下部タブの「ニュース」「保存」「テキスト」「設定」に分かれています。

## RSSニュース

- HTTPSのRSS 2.0 / Atom URLを登録して記事を取得します。URLは複数行（1行に1件）またはカンマ・セミコロン区切りでまとめて登録でき、重複は除かれます。HTTPのURLは登録できません。
- フィードの `description` / `summary` / `content:encoded` / Atom `content` から利用可能な本文を取り込みます。フィードに全文が含まれていれば記事全文を読み上げ、含まれていなければ配信されている範囲だけを読み上げます。記事ページを取得・解析するスクレイピングは行いません。
- 文字コードはサーバーの宣言とXML宣言に従うので、Shift_JIS / EUC-JP のフィードにも対応します。相対URLの記事リンクも解決します。
- 記事の画像はフィードの `media:thumbnail`、`media:content`、`enclosure`、または本文HTML内の `img` URLから表示します（HTTPSの画像のみ）。
- 未読・保存フィルター、「あとで聴く」記事のストック（保存）、配信元の記事を開くリンクを備えています。ソースを削除すると、そのソースから取得した記事と保存記事も端末から削除します。
- 読み上げが終わると、次の未読記事があれば2秒後に続けて読み上げます。待機中は「次の記事を中止」で取り消せます。
- 読み上げ中は現在読んでいる文と文番号を表示し、再生位置に合わせて単語をハイライトします（位置は目安です）。読み上げ中の全文表示は設定で切り替えられ、OFFでも現在文・文番号・記事リンクは表示します。
- 取得は1フィードあたり最大100件、本文は1記事あたり最大20,000文字まで取り込みます。端末内の記事キャッシュは、保存記事を残して合計160件を目安に古い記事から整理します。

ニュースソースはアプリに初期登録していません。記事や画像はAPKに同梱せず、ユーザーが追加したRSS / Atomから端末に取得・キャッシュします。

### 無料で購読できる公式RSSの例

以下は利用料なしで購読できる東京都の公式フィードです。アプリへの登録はユーザーが任意に行い、記事や画像をアプリには同梱しません。

- [My TOKYO 新着情報 RSS 2.0](https://www.my.metro.tokyo.lg.jp/rss/-/asset_publisher/rijn/rss) — [公式RSS案内](https://www.my.metro.tokyo.lg.jp/about/rss)には記事タイトル・リンク・説明・本文・サムネイル等が示されています。
- [東京都公式ホームページ 新着情報 RSS 2.0](https://www.metro.tokyo.lg.jp/index.html/-/asset_publisher/knkg/rss) — [公式RSS案内](https://www.metro.tokyo.lg.jp/policy/rss)には見出し・キャプション画像・記事全文・リンク情報が示されています。

「無料で購読できる」ことは、記事・画像を自由に再配布できることを意味しません。両方の公式案内は、RSSを使った再配布やサイト・アプリ等の構築について事前申請を求めています。東京都のサイトポリシーも掲載コンテンツの無断複製・転用を認めていません。公開アプリでの利用や商用利用を予定する場合は、各配信元に確認・申請してください。フィードごとの本文・画像・キャッシュ条件も登録前に確認してください。

## 声と読み上げ

- **声の選択**: テキスト画面で、標準・ナレーター（合成）・ナレーター（演技）・登録した声・chibi内蔵音声（yamato / mio）・取り込んだchibi音声から選びます。既定はchibiのmioです。
- **話し方の指示**: ニュース向けの落ち着いた中立的な読み上げを既定で設定しています（Irodoriの声のみ）。感情タグ・演技タグもIrodoriの声で使えます。chibiの声ではタグもそのまま読まれるので注意してください。
- **声ファイルの登録**: 設定画面で任意の `.voice.gguf` を複数まとめて登録でき、一覧で「使う」「名前変更」「削除」ができます。標準・プリセットの声は非表示にでき、設定から戻せます。
- **声クローン作成**: 設定画面で原稿を読み上げて録音（48 kHzモノラル、最大115秒）し、名前を付けて声ファイルを作成・登録できます。本人の同意なく他人の声をクローンしたり、なりすましに使ったりしないでください。
- **chibiカスタム音声**: chibi-ttsの `add-voice` で別途学習し、chibi-runtimeの変換ツールでGGUF化したモデルを設定画面から取り込めます。GGUF内の話者名を読み取り、声の選択欄に追加します。録音WAV、学習チェックポイント、Irodoriの `.voice.gguf` は対象外です。
- **数値スライダー**: シード（seed、0〜100、「毎回ランダム」あり）、ステップ数（steps、1〜32）、速さ（speed、0.50〜2.00）、長さの倍率（duration_scale、0.50〜2.00）を調整できます。ステップ数・速さ・長さの倍率には「既定値を使う」切り替えがあります。PDDモデルではステップ数は固定のため指定を送りません。
- **エンジンオプション**: 言語（language）、末尾無音の保持（keep_tail）、スレッド数（threads）、計算精度（precision: int8 / bf16 / f32）、PDDモデルでのデコーダー（標準・蒸留 w768・蒸留 w384）を設定できます。声やエンジン設定の変更は次回読み上げ時にエンジンを再起動して反映します。複数モデルを取り込み済みの場合は、テキスト画面でもモデルを選べます。
- **ストリーミング再生**: 生成が終わる前に、できあがった分から再生を始めます。設定でオン／オフと、再生開始までのバッファ時間（0〜30秒、既定5秒）を変更できます。オフのときは生成完了後に再生します。停止ボタンで生成も止められます。
- **長文の声の維持**: 標準の声の長文は文ごとに分割して合成し、最初の文の続きとして声を引き継ぐので、途中で声が変わりにくくなっています。
- **バックグラウンド再生**: 設定で切り替えられます（既定オン）。オンのときはフォアグラウンドサービス＋通知（停止ボタン付き）で、画面を消しても最後まで再生します。通知を許可しない場合は停止ボタン付き通知が出ません。
- **生成した音声の保存**: 読み上げた音声をWAVファイルとして保存できます。
- 設定は端末に保存され、次回起動時も保持されます。**生成時間**と**音声の長さ**を表示し、設定で詳細表示を有効にすると段階別の内訳とメモリ使用量も表示します。Irodoriの生成時間には起動時のモデル読み込みは含まれません。

## インストール

[GitHub Releases](https://github.com/papadenkilab/irodori-news-android/releases) のプレビューAPKを使うか、下記の手順でソースからビルドします。パッケージ名は `io.github.papadenkilab.irodorinews` で、元の「いろどり読み上げ」と共存できます。

1. プレビューAPKをインストールします（ARM64用、デバッグ署名です）。
2. chibi内蔵音声だけなら、そのまま使えます。ニュース画面でRSS URLを追加するか、テキスト画面で文章を入力して「読み上げる」を押してください。
3. Irodoriの声を使う場合は、設定画面でモデル（MF／PDD-4step／PDD-2step／v5-Small）を選び、URLからダウンロードするか、端末に保存したモデルファイルを取り込みます。ダウンロードはHTTPSのみで、サイズとSHA-256を検証します。途中で切れても途中まで保存して続きから再開します（自動で数回再試行）。取り込み済みモデルは設定画面で削除できます。
4. 別途学習済みのchibi声は、設定画面の「chibi音声GGUFを取り込む」から登録します。

対象は **Android 9 以上の ARM64 端末**です。chibi音声はWebView内のWebAssemblyで動くため、Android System WebViewが古い端末では動かないことがあります。IrodoriモデルはAPKと別配布で、1つあたり約1.65〜1.76 GBです。chibiモデルとランタイムはAPKに約11 MB含まれ、chibiモデルは読み込み時にサイズとSHA-256を検証します。

動作報告には端末名、Android バージョン、アプリのバージョンを添えてください。[Issues](https://github.com/papadenkilab/irodori-news-android/issues)

## ソースからビルド

JDK 11 以上、CMake 3.20 以上、Git、zip、Android SDK Platform 35、Build Tools 35.0.0、Android NDK r29（29.0.14206865）を用意します。

```sh
git clone https://github.com/papadenkilab/irodori-news-android.git
cd irodori-news-android
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/29.0.14206865"
./build.sh
```

`dist/irodori-news-android-debug-arm64.apk` が生成されます。初回ビルドでは固定した上流コミット（`native/upstream-revision`）を取得するため通信が必要です。NDKでエンジンを組み込みます（Android向けパッチは不要です）。別途ダウンロードするIrodori-TTSの大容量モデルはビルドに不要です。chibi-tts / chibi-yomiの同梱GGUFとWebAssemblyランタイム（`assets/chibi/dist/`）はソースに含まれ、APKのアセットとして使われます。

配布用APKを署名する場合は、配布鍵の `IRODORI_KEYSTORE`、保護したパスワードファイルの `IRODORI_KEYSTORE_PASSWORD_FILE`、必要に応じて `IRODORI_KEY_ALIAS` を設定し、`./build.sh release` を実行します（`dist/irodori-news-android-release-arm64.apk` が生成されます）。

## クレジットとライセンス

- 元アプリ [afjk/irodori-android](https://github.com/afjk/irodori-android)（Apache-2.0）をベースにした派生アプリです。派生元は、改造版の試作機能を入れたフォークの [feature/trial-features ブランチ](https://github.com/papadenkilab/irodori-android/tree/feature/trial-features) です。
- アプリは [Apache License 2.0](LICENSE) です。エンジンは [nyosegawa/irodori-cpu v0.2.0](https://github.com/nyosegawa/irodori-cpu/releases/tag/v0.2.0)（コミット [`76a4b65`](https://github.com/nyosegawa/irodori-cpu/commit/76a4b6505d38878f9ba7428b16a991ce5d1f4204)）をベースにしています。ARM64 NEON／SDOT などの Android 向け対応はエンジン本体に入っており、アプリ側のパッチはありません。
- Irodoriモデルは MF／PDD-4step／PDD-2step／v5-Small から選べます（いずれも Q8_0 GGUF、サイズと SHA-256 を検証）。ライセンスと利用上の条件は各モデルカード（[Irodori-TTS-v5-Small-MF](https://huggingface.co/Aratako/Irodori-TTS-v5-Small-MF#license--ethical-restrictions) など）を参照してください。GGUF は [speech.cpp の配布用変換](https://github.com/nyosegawa/speech.cpp/blob/main/docs/models/irodori-tts.md) です。
- 元アプリのプリセット声（声 A・B・C）は、生成元と再配布条件を確認できていないため、このリポジトリには含めていません。同梱する声は、由来を明記した下記のナレーター2種とchibi内蔵音声だけです。
- **ナレーター（合成）**はテキストだけから作ったオリジナルの架空音声です。Irodori-TTS v5-Small PDD-4step（MIT）で生成し、アプリのApache-2.0ライセンスで同梱します。実在人物の録音・Discord投稿は使っていません。由来、生成条件、利用条件は[音声アセットのライセンス案内](assets/VOICE_ASSET_LICENSE.md)を参照してください。モデルのMITライセンス原文もAPKに同梱しています。
- **ナレーター（演技）**はQwen3-TTS VoiceDesign（Apache-2.0）で生成した90秒の日本語演技音声を参照にしています。実在人物の録音・模倣は使っていません。ライセンス原文と生成条件は[音声アセットのライセンス案内](assets/VOICE_ASSET_LICENSE.md)を参照してください。
- chibi-tts、chibi-yomiのコードと同梱モデルは各公式配布元・モデルカードにApache-2.0と記載されています。固定リビジョン、各ファイルのサイズとSHA-256、出典一覧は[同梱NOTICE](assets/chibi/NOTICE.md)、ライセンス本文は[`assets/chibi/`](assets/chibi/)にあるLICENSEファイルを参照してください。
