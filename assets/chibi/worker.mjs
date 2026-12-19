import { load } from "./js/tts.mjs";

const base = new URL("./models/", import.meta.url).href;
const customModel = new URL(import.meta.url).searchParams.get("custom");
let speaker = null;

try {
  let model = "chibi-tts";
  if (customModel) {
    const url = new URL(`/chibi-models/${encodeURIComponent(customModel)}`, import.meta.url);
    const response = await fetch(url);
    if (!response.ok) throw new Error(`追加chibiモデルを開けません: ${response.status}`);
    model = new Uint8Array(await response.arrayBuffer());
  }
  speaker = await load(model, { base, cache: false });
  self.postMessage({ type: "ready", sampleRate: speaker.sampleRate, voices: speaker.voices });
} catch (error) {
  self.postMessage({ type: "init-error", error: String(error?.message || error) });
}

self.onmessage = (event) => {
  const message = event.data || {};
  if (message.type !== "speak") return;
  try {
    if (!speaker) throw new Error("chibi-ttsの初期化に失敗しました");
    const result = speaker.speak(message.text, {
      voice: message.voice,
      speed: message.speed,
    });
    if (!result.audio.length) throw new Error("音声を生成できませんでした");
    const pcm = new Int16Array(result.audio.length);
    for (let i = 0; i < result.audio.length; i++) {
      const sample = Math.max(-1, Math.min(1, result.audio[i]));
      pcm[i] = sample < 0 ? Math.round(sample * 32768) : Math.round(sample * 32767);
    }
    self.postMessage({
      type: "audio",
      id: message.id,
      sampleRate: result.sampleRate,
      samples: pcm.length,
      pcm: pcm.buffer,
    }, [pcm.buffer]);
  } catch (error) {
    self.postMessage({ type: "speak-error", id: message.id, error: String(error?.message || error) });
  }
};
