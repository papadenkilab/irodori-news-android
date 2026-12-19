# chibi-tts Android assets

このフォルダーには、chibi-runtime 0.1.0 のJavaScript/WebAssembly実行ファイルと、Apache License 2.0で公開されたchibi-tts・chibi-yomiのint4重み、chibi-yomiの英語語彙辞書を同梱しています。ユーザーの入力文は端末内で処理し、重みと辞書もAPK内から読み込みます。

|同梱ファイル|公開元・固定リビジョン|サイズ|SHA-256|
|---|---|---:|---|
|`models/chibi-tts/chibi-runtime/chibi-tts-int4.gguf`|[simulacra-inc/chibi-tts](https://huggingface.co/simulacra-inc/chibi-tts/tree/dbf18c4be44f3f77beb3187d861aacb60336462f) `dbf18c4be44f3f77beb3187d861aacb60336462f`|3,100,096 bytes|`1679d028b8a70e3fe5838b1b96be94ec3f97dd375dfd7122b038b9cdd1004fe2`|
|`models/chibi-yomi/chibi-runtime/chibi-yomi-int4.gguf`|[simulacra-inc/chibi-yomi](https://huggingface.co/simulacra-inc/chibi-yomi/tree/d76d99c3c193db5bdd3086cb1723e80fb70749fd) `d76d99c3c193db5bdd3086cb1723e80fb70749fd`|6,764,960 bytes|`a3257c28c7c8666c9918bcd59e9865098d94382af58bb515198816bade85a873`|
|`models/chibi-yomi/words.tsv`|[simulacra-inc/chibi-yomi](https://huggingface.co/simulacra-inc/chibi-yomi/tree/d76d99c3c193db5bdd3086cb1723e80fb70749fd) `d76d99c3c193db5bdd3086cb1723e80fb70749fd`|193,974 bytes|`81fe65501b38d1428b8b23b721163d4cd80a2add9789f30fa1b66f799c0e5c3e`|

モデルカードは重みと辞書をApache-2.0と明記しています。ランタイムのライセンス本文は`LICENSE.chibi-runtime`に同梱しています。コードと重みの各配布元:

- [simulacra-inc/chibi-runtime](https://github.com/simulacra-inc/chibi-runtime), npm `chibi-runtime@0.1.0` (Apache-2.0)
- [simulacra-inc/chibi-tts](https://github.com/simulacra-inc/chibi-tts) / [モデルカード](https://huggingface.co/simulacra-inc/chibi-tts) (Apache-2.0)
- [simulacra-inc/chibi-yomi](https://github.com/simulacra-inc/chibi-yomi) / [モデルカード](https://huggingface.co/simulacra-inc/chibi-yomi) (Apache-2.0、`words.tsv`を含む)

WASM/JavaScriptは`chibi-runtime`の公式npm配布物（`chibi-runtime@0.1.0`）を変更せず同梱しています。アプリで使うtts／yomiのsimd・relaxed両ビルドだけを `dist/` に入れています（`.d.ts` 型定義は除く）。

|同梱ファイル|サイズ|SHA-256|
|---|---:|---|
|`dist/tts/web/simd/chibi_tts.js` / `dist/tts/web/relaxed/chibi_tts.js`|13,671 bytes|`b22962bfc8fb0df841a06e41be32a27eae778c447ac946225c4b7e9b00532c72`|
|`dist/tts/web/simd/chibi_tts_bg.wasm`|163,860 bytes|`6885f8ce7b49b3ef7bc4deeb151e1236d5716e651c6649f1edeed78f4b6b1423`|
|`dist/tts/web/relaxed/chibi_tts_bg.wasm`|163,909 bytes|`cc78c70201eca107c08b7777234573c1a3b166c70c1a7e4de8f4145a062108b0`|
|`dist/yomi/web/simd/chibi_yomi.js` / `dist/yomi/web/relaxed/chibi_yomi.js`|12,440 bytes|`f153a0acee3e57b97b34c2341e8a8c726ef8472a01ca49b1025e1ec2391a44fb`|
|`dist/yomi/web/simd/chibi_yomi_bg.wasm`|215,577 bytes|`89f69d1da4933cd78ae90f09e779fadcc85377ccf09b071a72e0d18a04897728`|
|`dist/yomi/web/relaxed/chibi_yomi_bg.wasm`|215,499 bytes|`dad0230f64f20463286acbf12f5b0a4c133a29f73a8fb2861f2a96a615bf5737`|`worker.mjs`と`ui.mjs`はAndroidアプリ内の接続用コードです。声はモデルに含まれる`yamato`と`mio`を選べます。
