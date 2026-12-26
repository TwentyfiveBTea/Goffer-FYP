/* global AudioWorkletProcessor, registerProcessor */
/**
 * 麦克风 Float32 PCM 抓取（单声道）。
 * 在 worklet 内聚合成与原先 ScriptProcessor(4096) 相近的块再 postMessage，
 * 以便主线程 pcmChunkLikelyHasSpeech（需足够样点）与静音逻辑仍有效。
 */
const DEFAULT_BLOCK = 4096

class PcmCaptureProcessor extends AudioWorkletProcessor {
  constructor(options) {
    super(options)
    const n = Number(options?.processorOptions?.blockSize)
    this._block = n >= 512 && n <= 16384 ? Math.floor(n) : DEFAULT_BLOCK
    this._acc = new Float32Array(this._block)
    this._accPos = 0
  }

  process(inputs, outputs) {
    const out = outputs[0]
    if (out?.[0]) {
      out[0].fill(0)
    }
    const input = inputs[0]
    if (!input?.[0]?.length) {
      return true
    }
    const ch0 = input[0]
    let read = 0
    while (read < ch0.length) {
      const need = this._block - this._accPos
      const take = Math.min(need, ch0.length - read)
      this._acc.set(ch0.subarray(read, read + take), this._accPos)
      this._accPos += take
      read += take
      if (this._accPos >= this._block) {
        const copy = new Float32Array(this._block)
        copy.set(this._acc)
        this.port.postMessage(copy, [copy.buffer])
        this._accPos = 0
      }
    }
    return true
  }
}

registerProcessor('pcm-capture', PcmCaptureProcessor)
