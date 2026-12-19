# Bundled synthetic voice asset

`voice-news-narrator.voice.gguf` is an original synthetic voice asset created for this project. It was generated from text only with the MIT-licensed [DeNA Irodori-TTS v5-Small PDD-4step model](https://huggingface.co/dena-ai/Irodori-TTS-v5-Small-PDD-4step), then converted to the runtime's voice-file format with the Apache-2.0-licensed [irodori-cpu runtime](https://github.com/nyosegawa/irodori-cpu). No human reference recording or Discord-posted file was used.

The generated asset is distributed under the same Apache License 2.0 as this application. The full application license is included in the source repository as `LICENSE` and in the APK as `irodori-android-LICENSE.txt`. The model MIT notice is included in the APK as `irodori-tts-pdd4-MIT-LICENSE.txt`.

The model card prohibits cloning or impersonating a person without explicit consent and deceptive synthetic speech; those restrictions remain applicable. This voice was designed as a generic fictional narrator, not to resemble a real person or character. The model card also notes that a voice generated from text may coincidentally resemble someone.

Reproduction details: PDD-4step Q8_0, 4-step synthesis with the `w768-48k` decoder, seed `20261218`. Voice caption: “落ち着いた中音域の日本語ナレーター。親しみやすく柔らかい声色で、明瞭な発音と自然な抑揚。特定の人物や作品のキャラクターに似せない、独自の架空の声。” The 38.44-second sample was synthesized from original neutral test text and was not included in the APK; only the 121 KB voice embedding is bundled.

Official model card and license: [Irodori-TTS-v5-Small-PDD-4step](https://huggingface.co/dena-ai/Irodori-TTS-v5-Small-PDD-4step).


## Additional asset: acting narrator

`voice-narrator-acting-qwen.voice.gguf` is derived from an approximately 90-second Japanese reference WAV synthesized by Qwen3-TTS VoiceDesign, model `Qwen/Qwen3-TTS-12Hz-1.7B-VoiceDesign` at revision `5ecdb67327fd37bb2e042aab12ff7391903235d3`. The reference WAV was generated from an original text script and a generic fictional voice/style instruction using Qwen's runtime, not Irodori CPU. No human reference recording, real-person imitation, or Discord-posted audio was used.

The Qwen model repository is marked Apache-2.0. Its license permits use, reproduction, derivative works, and distribution subject to its notice terms; the full license text is included in the APK as `qwen3-tts-Apache-2.0-LICENSE.txt`. The generated reference and app voice asset are project-created assets distributed under this application's Apache-2.0 license. The `.voice.gguf` conversion itself uses the Apache-2.0-licensed `irodori-cpu` runtime with the MIT-licensed PDD-4step encoder model.

The performance was designed as a fictional Japanese storyteller, medium register, with a quiet reflective opening, curiosity, a brief surprised/worried passage, then relief and a warm finish. The direction is generic and does not imitate any real person or character. The 90-second reference WAV is provided separately for review and is not bundled into the APK.
