const workerUrl = new URL("./worker.mjs", import.meta.url);
const customModel = new URL(window.location.href).searchParams.get("custom");
if (customModel) workerUrl.searchParams.set("custom", customModel);
const worker = new Worker(workerUrl, { type: "module" });

worker.onmessage = (event) => {
  const message = event.data || {};
  if (message.type === "ready") {
    window.ChibiAndroid.onReady(message.sampleRate, JSON.stringify(message.voices));
    return;
  }
  if (message.type === "init-error") {
    window.ChibiAndroid.onInitError(String(message.error || "chibi-ttsの初期化に失敗しました"));
    return;
  }
  if (message.type === "speak-error") {
    window.ChibiAndroid.onSpeakError(String(message.id), String(message.error || "音声を生成できませんでした"));
    return;
  }
  if (message.type !== "audio") return;

  const bytes = new Uint8Array(message.pcm);
  const chunkSize = 24576;
  let sequence = 0;
  for (let offset = 0; offset < bytes.length; offset += chunkSize) {
    const end = Math.min(bytes.length, offset + chunkSize);
    let binary = "";
    for (let i = offset; i < end; i++) binary += String.fromCharCode(bytes[i]);
    const last = end === bytes.length;
    window.ChibiAndroid.onAudioChunk(
      String(message.id), sequence++, btoa(binary), last,
      message.sampleRate, message.samples,
    );
  }
};

worker.onerror = (event) => {
  const error = String(event.message || "WebAssembly worker error");
  window.ChibiAndroid.onInitError(error);
};

window.ChibiApp = {
  speak(id, text, voice, speed) {
    worker.postMessage({ type: "speak", id, text, voice, speed });
  },
};
