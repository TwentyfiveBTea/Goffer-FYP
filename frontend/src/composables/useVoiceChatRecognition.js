// 语音面试：录音 → 上传 → 接收响应并播放
// ref：会对传入的对象进行深度响应式转换，即对象内部的所有属性都会被递归地转换为响应式。
// shallowRef：仅对 .value 本身的引用变化做出响应
import { ref, shallowRef } from 'vue'
import { useUserStore } from '@/stores'
import { InterviewMode, buildInterviewVoiceStreamUrl } from '@/apis/chat'
import { isPlaceholderSessionId, normalizeSessionIdParam } from '@/utils/sessionId'
import { parseSseEventDataLine, normalizeStreamSessionId } from '@/utils/sseService'
import pcmCaptureWorkletUrl from './pcm-capture-processor.js?url'

function strTrim(v) {
  if (v == null) return ''
  return String(v).trim()
}

/** Base64 → 0~255 整数数组，供 TTS 媒体字节或 PCM 走 playAudioIntegerArray */
function decodeBase64ToNumericArray(b64) {
  if (typeof b64 !== 'string' || b64.length < 8) return null
  try {
    const clean = b64.trim().replace(/^data:[^;]+;base64,/, '')
    const bin = atob(clean)
    const out = new Array(bin.length)
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i) & 0xff
    return out
  } catch {
    return null
  }
}

/**
 * 从 SSE/JSON 行中取出 TTS 样本：兼容 audioData（number[] 或 base64 字符串）、嵌套字段。
 * 后端可「有文案则无音频、无文案则传 audioData」——纯音频阶段常为 base64 字符串。
 * @returns {number[] | null}
 */
function pickAudioSamplesFromRow(row) {
  if (!row || typeof row !== 'object') return null
  if (typeof row.audioData === 'string' && row.audioData.length > 8) {
    const decoded = decodeBase64ToNumericArray(row.audioData)
    if (decoded?.length) return decoded
  }
  const candidates = [
    row.audioData,
    row.ttsAudio,
    row.voiceData,
    row.pcm,
    row.pcmData,
    row.audio,
    row.aiAudio,
    row.interviewerAudio,
    row?.data?.audioData,
    row?.result?.audioData,
    row?.ai?.audioData,
  ]
  for (const v of candidates) {
    if (Array.isArray(v) && v.length > 0) return v.map((x) => Number(x))
    if (typeof v === 'string' && v.length > 8) {
      const decoded = decodeBase64ToNumericArray(v)
      if (decoded?.length) return decoded
    }
  }
  const b64 = row.audioBase64 ?? row.ttsBase64 ?? row.audio_base64 ?? row.tts_audio_base64
  if (typeof b64 === 'string') {
    const decoded = decodeBase64ToNumericArray(b64)
    if (decoded?.length) return decoded
  }
  return null
}

/**
 * 后端在 content 内用 `user:` / `assistant:` 区分说话人，仅作解析，不展示标签。
 */
function hasRolePrefixMarkersInContent(s) {
  return typeof s === 'string' && /user:\s*|assistant:\s*/i.test(s)
}

/**
 * 将带 user:/assistant: 标记的整段文案拆成 { role, text }，text 不含标签。
 * @returns {{ role: 'user' | 'ai', text: string }[]}
 */
function parseRolePrefixedContent(str) {
  if (!str || typeof str !== 'string') return []
  const re = /(user:|assistant:)\s*/gi
  const segments = []
  let lastIdx = 0
  let pendingRole = null
  let m
  while ((m = re.exec(str)) !== null) {
    if (pendingRole !== null && m.index > lastIdx) {
      appendRoleSegment(segments, pendingRole, str.slice(lastIdx, m.index))
    }
    pendingRole = /user/i.test(m[1]) ? 'user' : 'ai'
    lastIdx = m.index + m[0].length
  }
  if (pendingRole !== null && lastIdx < str.length) {
    appendRoleSegment(segments, pendingRole, str.slice(lastIdx))
  }
  return segments
}

function appendRoleSegment(segments, roleKey, raw) {
  const t = String(raw).replace(/\r/g, '').trim()
  if (!t) return
  const role = roleKey === 'user' ? 'user' : 'ai'
  const last = segments[segments.length - 1]
  if (last && last.role === role) {
    last.text += t
  } else {
    segments.push({ role, text: t })
  }
}

/**
 * 流式合并：后端每条 SSE 可能是「全量重发」（新串以已累计为前缀）或「只发增量」。
 * 直接赋值会只显示最后一片
 */
function mergeStreamingRoleText(prevAccum, incomingPiece) {
  const prevStr = prevAccum == null ? '' : String(prevAccum)
  const piece = incomingPiece == null ? '' : String(incomingPiece)
  if (!piece) return prevStr
  if (!prevStr) return piece
  if (piece === prevStr) return prevStr
  if (piece.startsWith(prevStr)) return piece
  if (prevStr.startsWith(piece)) return prevStr
  return prevStr + piece
}

/**
 * 解析 voice-stream 单行 JSON：拆分用户 ASR / 面试官文案 / TTS。
 * 用户侧须带 transcript/asrText/userContent 之一，或 role:user。
 * 仅有 content、无用户字段时：默认识为面试官（AI），避免把纯文本回复误判到用户气泡。
 */
function splitVoiceStreamRow(row) {
  if (!row || typeof row !== 'object') {
    return {
      sessionId: undefined,
      userFull: '',
      userDelta: '',
      aiDelta: '',
      audioData: null,
    }
  }
  const sidRaw = row.sessionId ?? row.session_id
  const sessionId = normalizeStreamSessionId(sidRaw)
  const audioArr = pickAudioSamplesFromRow(row)
  const hasAudio = Array.isArray(audioArr) && audioArr.length > 0
  const roleRaw = strTrim(row.role || row.messageRole || row.speaker || '').toLowerCase()

  const userFull =
    strTrim(
      row.transcript ??
        row.userContent ??
        row.asrText ??
        row.candidateText ??
        row.recognizedText ??
        row.recognitionText,
    ) || ''
  const content = typeof row.content === 'string' ? row.content : ''

  let userDelta = ''
  let aiDelta = ''

  if (roleRaw === 'user' || roleRaw === 'candidate') {
    userDelta = strTrim(content) || userFull
  } else if (roleRaw === 'ai' || roleRaw === 'assistant' || roleRaw === 'interviewer') {
    aiDelta = strTrim(content)
  } else if (userFull && strTrim(content)) {
    aiDelta = strTrim(content)
  } else if (userFull) {
    /* 仅用户全文 */
  } else if (strTrim(content) && hasAudio) {
    aiDelta = strTrim(content)
  } else if (strTrim(content)) {
    aiDelta = strTrim(content)
  }

  return {
    sessionId,
    userFull,
    userDelta,
    aiDelta,
    audioData: hasAudio ? audioArr : null,
  }
}

/** 上传给后端的 WAV 采样率（与常见 ASR 一致；若采集率不同会先线性重采样） */
const VOICE_UPLOAD_SAMPLE_RATE = 32000

function writeAscii(view, offset, str) {
  for (let i = 0; i < str.length; i++) view.setUint8(offset + i, str.charCodeAt(i))
}

/**
 * Float32 单声道 PCM → 16-bit LE WAV Blob
 * @param {Float32Array} samples
 * @param {number} sampleRate WAV 头中的采样率
 */
function encodeFloat32ToWavBlob(samples, sampleRate) {
  const numChannels = 1
  const bitsPerSample = 16
  const blockAlign = (numChannels * bitsPerSample) / 8
  const byteRate = sampleRate * blockAlign
  const dataSize = samples.length * blockAlign
  const buffer = new ArrayBuffer(44 + dataSize)
  const view = new DataView(buffer)
  writeAscii(view, 0, 'RIFF')
  view.setUint32(4, 36 + dataSize, true)
  writeAscii(view, 8, 'WAVE')
  writeAscii(view, 12, 'fmt ')
  view.setUint32(16, 16, true)
  view.setUint16(20, 1, true)
  view.setUint16(22, numChannels, true)
  view.setUint32(24, sampleRate, true)
  view.setUint32(28, byteRate, true)
  view.setUint16(32, blockAlign, true)
  view.setUint16(34, bitsPerSample, true)
  writeAscii(view, 36, 'data')
  view.setUint32(40, dataSize, true)
  let o = 44
  for (let i = 0; i < samples.length; i++, o += 2) {
    const s = Math.max(-1, Math.min(1, samples[i]))
    view.setInt16(o, s < 0 ? s * 0x8000 : s * 0x7fff, true)
  }
  return new Blob([buffer], { type: 'audio/wav' })
}

function mergeFloat32Arrays(chunks) {
  let n = 0
  for (const c of chunks) n += c.length
  const out = new Float32Array(n)
  let off = 0
  for (const c of chunks) {
    out.set(c, off)
    off += c.length
  }
  return out
}

/** 线性重采样（上传前统一到 16kHz） */
function resampleFloat32Linear(input, fromRate, toRate) {
  if (fromRate === toRate || input.length === 0) return input
  const ratio = fromRate / toRate
  const outLen = Math.max(1, Math.round(input.length / ratio))
  const out = new Float32Array(outLen)
  for (let i = 0; i < outLen; i++) {
    const src = i * ratio
    const i0 = Math.floor(src)
    const i1 = Math.min(i0 + 1, input.length - 1)
    const t = src - i0
    out[i] = input[i0] * (1 - t) + input[i1] * t
  }
  return out
}

/** 与 @/utils/request 响应拦截器一致：业务成功码 */
function isGofferBizSuccess(code) {
  return code === '0000000' || code === '' || code == null || code === undefined
}

/**
 * 从 axios 响应中取出 integer[]（兼容 { code, data: [] } 与直接数组）
 */
function extractAudioIntegerArray(res) {
  const body = res?.data
  if (!body || typeof body !== 'object') return null
  if (Array.isArray(body)) return body
  const inner = body.data
  if (Array.isArray(inner)) return inner
  return null
}

/**
 * 语音接口若返回识别文案，写入输入框（兼容多种 data 形状）。
 * 注意：业务失败时 body.message 常为错误说明（如「请先调用语音面试接口」），
 * 绝不能当作用户转写文案——仅当 code 为成功时才允许使用顶层 message 作兜底。
 */
function extractVoiceTextFromResponse(res) {
  const body = res?.data
  if (!body || typeof body !== 'object') return ''
  const ok = isGofferBizSuccess(body.code)
  const d = body.data
  if (typeof d === 'string' && d.trim()) return d.trim()
  if (d && typeof d === 'object' && !Array.isArray(d)) {
    const t = d.text ?? d.message ?? d.transcript ?? d.content ?? d.recognizedText
    if (typeof t === 'string' && t.trim()) return t.trim()
  }
  if (ok && typeof body.message === 'string' && body.message.trim()) return body.message.trim()
  return ''
}

function arrayMaxAbs(arr) {
  let m = 0
  for (let i = 0; i < arr.length; i++) {
    const a = Math.abs(Number(arr[i]))
    if (a > m) m = a
  }
  return m
}

/** Float32 PCM（-1~1）片段是否像有效人声：低于阈值则视为静音，不上传，减少无说话却出字 / 误触发 AI */
const VOICE_SPEECH_MIN_RMS = 0.003
const VOICE_SPEECH_MIN_PEAK = 0.01

/**
 * 静音满该时长（ms）后，将本轮累计 PCM 合并为一条 WAV 一次性 POST（与「每收到含人声数据就重置定时器」一致）。
 * 越大越不易把一句拆多段，但「说完→出字」越慢；1600ms 左右在响应速度与整句上传之间较均衡。
 */
/** 停嘴后多久合并上传；过小易拆句，过大则「说完半天不出字」 */
const VOICE_SILENCE_SEND_MS = 900

function pcmChunkLikelyHasSpeech(pcm) {
  if (!pcm || pcm.length < 320) return false
  let sumSq = 0
  let peak = 0
  for (let i = 0; i < pcm.length; i++) {
    const v = pcm[i]
    const a = Math.abs(v)
    if (a > peak) peak = a
    sumSq += v * v
  }
  const rms = Math.sqrt(sumSq / pcm.length)
  return rms >= VOICE_SPEECH_MIN_RMS || peak >= VOICE_SPEECH_MIN_PEAK
}

/** 长段 PCM（含句末静音）整体 RMS 易被拉低；滑窗任一片段像人声即视为本段有语音 */
function float32HasSpeechAnyWindow(pcm, hop = 3200) {
  if (!pcm || pcm.length < 320) return false
  for (let i = 0; i < pcm.length; i += hop) {
    const end = Math.min(i + Math.max(hop, 320), pcm.length)
    const slice = pcm.subarray(i, end)
    if (pcmChunkLikelyHasSpeech(slice)) return true
  }
  return false
}

class InterviewVoiceManager {
  constructor({
    getToken,
    onTranscript,
    onVoiceMessage,
    autoPauseAfterUtterance,
    onUtteranceEnd,
  } = {}) {
    this.getToken = typeof getToken === 'function' ? getToken : () => ''
    this.onTranscript = typeof onTranscript === 'function' ? onTranscript : null
    /** 结构化语音流回调（Java 面试页写入 javaTalkingList）；未传时仍用 onTranscript + 输入框 */
    this.onVoiceMessage = typeof onVoiceMessage === 'function' ? onVoiceMessage : null
    /** 模拟面试：在一次完整音频发送后触发 onUtteranceEnd（通常接 pause，「说完→已暂停→点继续」） */
    this.autoPauseAfterUtterance = autoPauseAfterUtterance === true
    this.onUtteranceEnd = typeof onUtteranceEnd === 'function' ? onUtteranceEnd : null
    /** @deprecated 已由 PCM+WAV 替代，保留字段避免旧注释引用报错 */
    this.mediaRecorder = null
    /** 本轮 utterance 累计 PCM（Float32Array），静音满 VOICE_SILENCE_SEND_MS 后合并为一条 WAV 发送 */
    this._pcmChunks = []
    this._mediaStreamSource = null
    /** @type {AudioWorkletNode | null} 替代已弃用的 ScriptProcessorNode */
    this._captureWorkletNode = null
    /** 已对当前 audioContext 执行过 audioWorklet.addModule 时为该上下文引用 */
    this._pcmWorkletModuleAudioContext = null
    this._muteGain = null
    /** 静音检测：含人声时重置；满 VOICE_SILENCE_SEND_MS 触发合并上传 */
    this._silenceTimer = null
    /** 仅用于麦克风采集与编码，stopRecording 时可关闭 */
    this.audioContext = new AudioContext({ sampleRate: VOICE_UPLOAD_SAMPLE_RATE })
    /** 仅用于 SSE TTS 播放，与录音上下文分离，避免 close() 后听不到声 */
    this._ttsContext = null
    this.audioQueue = []
    this.isPlaying = false
    this.currentSource = null
    this.paused = false
    this.stream = null
    this.sessionId = ''
    /** 面试模式：1 后端 2 前端（与文档一致） */
    this.mode = InterviewMode.BACKEND
    /** 结束录音时 abort，打断 voice-text 轮询 / SSE 读流 */
    this.abortController = null
    /** 同一时刻只跑一条 voice-stream 链路，避免并发 POST 导致响应乱序 */
    this._chunkPipelineChain = Promise.resolve()
    /**
     * 跨多次 POST voice-stream / 多次 _readVoiceStreamSse 合并文案（每段 WAV 单独请求，勿在每次 SSE 开头清零）。
     * 否则后端若按片返回 ASR，界面只剩当前片前几字。
     */
    this._voiceStreamUserAcc = ''
    this._voiceStreamAiAcc = ''
    /** 最近面试官完整文案，用于过滤 TTS 经扬声器串入麦克风的伪用户 ASR */
    this._lastAiTextForEchoCheck = ''
    /** 当前这一次 voice-stream SSE 是否已出现面试官内容，用于在流结束后才清空用户 ASR 累加（避免 AI 先到时清掉未发完的用户转写） */
    this._sawAiInCurrentVoiceSse = false
    /** AI TTS 播放链活跃时 true：不累积麦克风，避免扬声器串音进 ASR（与手动 pause 分离，不改变「已暂停」UI） */
    this._muteMicForTts = false
  }

  _clearSilenceTimer() {
    if (this._silenceTimer != null) {
      clearTimeout(this._silenceTimer)
      this._silenceTimer = null
    }
  }

  setSessionId(id) {
    this.sessionId = id != null ? String(id) : ''
  }

  setMode(mode) {
    if (mode === InterviewMode.FRONTEND) this.mode = InterviewMode.FRONTEND
    else this.mode = InterviewMode.BACKEND
  }

  ensureAudioContext() {
    if (!this.audioContext || this.audioContext.state === 'closed') {
      this.audioContext = new AudioContext({ sampleRate: VOICE_UPLOAD_SAMPLE_RATE })
      this._pcmWorkletModuleAudioContext = null
    }
  }

  /** 加载一次 pcm-capture worklet（新 AudioContext 须重新加载） */
  async _ensurePcmWorkletModule() {
    const ctx = this.audioContext
    if (!ctx || ctx.state === 'closed') return
    if (this._pcmWorkletModuleAudioContext === ctx) return
    await ctx.audioWorklet.addModule(pcmCaptureWorkletUrl)
    this._pcmWorkletModuleAudioContext = ctx
  }

  /** 播放面试官 TTS：独立 AudioContext，勿在 stopRecording 里关闭 */
  ensureTtsContext() {
    if (!this._ttsContext || this._ttsContext.state === 'closed') {
      this._ttsContext = new AudioContext()
    }
    return this._ttsContext
  }

  /**
   * 清空用户 ASR 累加（在整段 voice-stream SSE 读完且本轮出现过面试官输出时调用，勿在每条 AI 事件上调用，否则会截断同流内后续用户转写）。
   */
  _clearVoiceStreamUserAccAfterInterviewerReply() {
    this._voiceStreamUserAcc = ''
  }

  _markAiSeenInVoiceSse() {
    this._sawAiInCurrentVoiceSse = true
  }

  /**
   * 用户新一轮开口时清空面试官文案累加器。
   * 否则 _voiceStreamAiAcc 跨轮合并，下一条 AI 气泡仍带上「你好我是 Goffer…第一个问题…」整段。
   */
  _clearVoiceStreamAiAccBeforeUserSpeech() {
    this._voiceStreamAiAcc = ''
  }

  /**
   * 统一出口：更新 AI 快照；丢弃疑似把 AI 尾句/TTS 误识别成用户的极短片段。
   */
  _dispatchVoiceMessage(evt) {
    if (!this.onVoiceMessage) return
    if (evt?.type === 'user') {
      const u = strTrim(evt.accumulated)
      if (this._shouldSuppressGarbageUserTranscript(u)) {
        this._voiceStreamUserAcc = ''
        return
      }
      if (this._shouldSuppressUserAsAiEcho(evt.accumulated)) {
        return
      }
    }
    if (evt?.type === 'ai') {
      this._markAiSeenInVoiceSse()
    }
    if (evt?.type === 'ai' && typeof evt.accumulated === 'string') {
      const t = strTrim(evt.accumulated)
      if (t) this._lastAiTextForEchoCheck = t
    }
    this.onVoiceMessage(evt)
  }

  /**
   * 用户转写片段出现在最近 AI 文案尾部且为极短英文等时，多为暂停瞬间或扬声器串音。
   */
  _shouldSuppressUserAsAiEcho(accumulated) {
    const u = strTrim(accumulated)
    if (!u || u.length > 14) return false
    const ai = this._lastAiTextForEchoCheck
    if (!ai || ai.length < 4) return false
    const tail = ai.slice(-Math.min(240, ai.length))
    if (!tail.includes(u)) return false
    const letters = u.replace(/[^a-zA-Z]/g, '')
    if (letters.length >= 1 && letters.length <= 8) return true
    return false
  }

  /**
   * 极短 ASR（环境声/静音误触发）：不展示用户气泡并清空累加，避免「没说话却出字」。
   */
  _shouldSuppressGarbageUserTranscript(accumulated) {
    const t = strTrim(accumulated)
    if (!t || t.length > 12) return false
    if (/^(yes|no|yeah|yep|ok|okay)\.?$/i.test(t)) return true
    if (/^[嗯啊哦呃额诶哈嘻\s,，。.!！…]{1,10}$/.test(t)) return true
    if (/^[嗯啊哦呃][道得地].{0,4}[。.!！…]?$/.test(t)) return true
    return false
  }

  _disconnectCaptureGraph() {
    try {
      if (this._captureWorkletNode?.port) {
        this._captureWorkletNode.port.onmessage = null
      }
      this._captureWorkletNode?.disconnect()
      this._muteGain?.disconnect()
      this._mediaStreamSource?.disconnect()
    } catch {
      /* noop */
    }
    this._captureWorkletNode = null
    this._muteGain = null
    this._mediaStreamSource = null
  }

  /**
   * 将已合并的 Float32 单声道 PCM 编码为 WAV 并入队 voice-stream（与原先 sendAudioChunk 后半段一致）。
   * @param {Float32Array} merged
   * @param {AbortSignal | undefined} signal fetch 用；退出录音后的尾包应传 undefined，避免被 abort 打断
   */
  _scheduleVoiceUploadFromMergedPcm(merged, signal) {
    if (!merged?.length || !float32HasSpeechAnyWindow(merged)) return
    if (!this.sessionId || isPlaceholderSessionId(this.sessionId)) {
      console.warn('[VoiceInterview] 缺少或非服务端 sessionId，跳过上传（需先完成首轮文字对话）')
      return
    }
    const srIn = this.audioContext?.sampleRate || VOICE_UPLOAD_SAMPLE_RATE
    const samples = resampleFloat32Linear(merged, srIn, VOICE_UPLOAD_SAMPLE_RATE)
    const blob = encodeFloat32ToWavBlob(samples, VOICE_UPLOAD_SAMPLE_RATE)
    const formData = new FormData()
    formData.append('audioFile', blob, 'audio.wav')

    this._chunkPipelineChain = this._chunkPipelineChain
      .then(async () => {
        try {
          await this._runVoiceChunkPipeline(formData, blob, signal)
        } catch (error) {
          if (error?.name === 'AbortError') return
          console.error('[VoiceInterview] 片段链路失败:', error)
        }
      })
      .catch(() => {
        /* 仅吞掉链上未捕获的 rejection，避免断链 */
      })
  }

  /** 静音超过 VOICE_SILENCE_SEND_MS：合并本轮 PCM → 一次上传；模拟面试下随后触发 onUtteranceEnd（暂停） */
  _flushUtteranceAfterSilence() {
    this._silenceTimer = null
    if (this.paused) return
    if (!this._pcmChunks.length) return
    if (!this.sessionId || isPlaceholderSessionId(this.sessionId)) {
      this._pcmChunks = []
      return
    }

    const merged = mergeFloat32Arrays(this._pcmChunks)
    this._pcmChunks = []
    if (!float32HasSpeechAnyWindow(merged)) return

    this._scheduleVoiceUploadFromMergedPcm(merged, this.abortController?.signal)

    if (this.autoPauseAfterUtterance && this.onUtteranceEnd) {
      try {
        this.onUtteranceEnd()
      } catch (e) {
        console.warn('[VoiceInterview] onUtteranceEnd', e)
      }
    }
  }

  async startRecording() {
    this.ensureAudioContext()
    if (this.audioContext.state === 'suspended') {
      await this.audioContext.resume()
    }
    await this._ensurePcmWorkletModule()
    const stream = await navigator.mediaDevices.getUserMedia({
      audio: { sampleRate: VOICE_UPLOAD_SAMPLE_RATE, channelCount: 1 },
    })
    this.stream = stream

    this._pcmChunks = []
    const ctx = this.audioContext
    this._mediaStreamSource = ctx.createMediaStreamSource(stream)
    this._captureWorkletNode = new AudioWorkletNode(ctx, 'pcm-capture', {
      numberOfInputs: 1,
      numberOfOutputs: 1,
      outputChannelCount: [1],
      processorOptions: { blockSize: 2048 },
    })
    this._muteGain = ctx.createGain()
    this._muteGain.gain.value = 0
    this._captureWorkletNode.port.onmessage = (e) => {
      if (this.paused || this._muteMicForTts) return
      const ch0 = e.data
      if (!(ch0 instanceof Float32Array) || !ch0.length) return
      this._pcmChunks.push(new Float32Array(ch0))
      if (pcmChunkLikelyHasSpeech(ch0)) {
        this._clearSilenceTimer()
        this._silenceTimer = window.setTimeout(() => {
          this._flushUtteranceAfterSilence()
        }, VOICE_SILENCE_SEND_MS)
      }
    }
    this._mediaStreamSource.connect(this._captureWorkletNode)
    this._captureWorkletNode.connect(this._muteGain)
    this._muteGain.connect(ctx.destination)

    this.abortController = new AbortController()
    this.paused = false
    this._clearSilenceTimer()
    this._voiceStreamUserAcc = ''
    this._voiceStreamAiAcc = ''
    this._lastAiTextForEchoCheck = ''
    this._sawAiInCurrentVoiceSse = false
  }

  pauseRecording() {
    if (!this._captureWorkletNode) return
    this.paused = true
    this._clearSilenceTimer()
    /** 丢弃暂停前未上传的 PCM，避免与继续录音后拼段上传导致 ASR 把 TTS/环境声判成用户话 */
    this._pcmChunks = []
  }

  resumeRecording() {
    if (!this._captureWorkletNode) return
    this.paused = false
    this._clearSilenceTimer()
  }

  /**
   * 将 ReadableStream 合并为完整 ArrayBuffer 后解码播放
   * 【保留】原流式二进制播放路径，若后端改回 SSE/二进制可读此段。
   */
  async playResponseStream(reader) {
    const chunks = []
    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      if (value?.length) chunks.push(value)
    }
    if (chunks.length === 0) return

    let total = 0
    for (const c of chunks) total += c.length
    const u8 = new Uint8Array(total)
    let offset = 0
    for (const c of chunks) {
      u8.set(c, offset)
      offset += c.length
    }
    const copy = u8.buffer.slice(u8.byteOffset, u8.byteOffset + u8.byteLength)
    const tts = this.ensureTtsContext()
    try {
      const audioBuffer = await tts.decodeAudioData(copy)
      await this.enqueueOrPlay(audioBuffer)
    } catch (e) {
      console.warn('[VoiceInterview] 音频解码失败，请与后端约定流式二进制格式', e)
    }
  }

  /**
   * 文档：响应为 application/json，body 为 integer[]「音频流」。
   * 依次尝试：① 完整 WAV/MP3 等可 decodeAudioData 的二进制字节；② int16 单声道 PCM（采样率默认 24000，若听感不对可与后端确认）。
   */
  async playAudioIntegerArray(arr) {
    if (!Array.isArray(arr) || arr.length === 0) return
    const ctx = this.ensureTtsContext()
    if (ctx.state === 'suspended') {
      try {
        await ctx.resume()
      } catch {
        /* 部分环境需用户手势后方能播放 */
      }
    }

    const maxAbs = arrayMaxAbs(arr)
    /**
     * 仅当样本数值都在 0~255 量级时，才可能为「整段 WAV/MP3 字节」；但仍可能是 int16 里幅度很小的片段，
     * 取低 8 位会偶然像 RIFF 头，对不完整流调用 decodeAudioData 会报 EncodingError。
     * 故：① 必须达到一定长度才尝试容器解码；② RIFF 至少要有完整头（约 44B）+ 少量数据。
     */
    const MIN_BYTES_FOR_CONTAINER_DECODE = 64
    if (maxAbs <= 255 && arr.length >= MIN_BYTES_FOR_CONTAINER_DECODE) {
      const u8 = new Uint8Array(arr.length)
      for (let i = 0; i < arr.length; i++) u8[i] = arr[i] & 0xff
      const sig = String.fromCharCode(u8[0], u8[1], u8[2], u8[3])
      const head3 = String.fromCharCode(u8[0], u8[1], u8[2])
      const maybeMp3 = u8[0] === 0xff && (u8[1] & 0xe0) === 0xe0
      const looksLikeWav = sig === 'RIFF' && arr.length >= 44
      const looksLikeMp3 = maybeMp3 || head3 === 'ID3'
      if (looksLikeWav || looksLikeMp3) {
        try {
          const ab = u8.buffer.slice(u8.byteOffset, u8.byteOffset + u8.byteLength)
          const decoded = await ctx.decodeAudioData(ab)
          await this.enqueueOrPlay(decoded)
          return
        } catch {
          /* 多为分片 SSE 仅含半帧 MP3/WAV，勿刷屏；按 int16 PCM 兜底 */
        }
      }
    }

    const sampleRate = 24000
    const buf = ctx.createBuffer(1, arr.length, sampleRate)
    const ch = buf.getChannelData(0)
    for (let i = 0; i < arr.length; i++) {
      const v = Number(arr[i])
      ch[i] = Math.max(-1, Math.min(1, v / 32768))
    }
    await this.enqueueOrPlay(buf)
  }

  async enqueueOrPlay(audioBuffer) {
    if (this.currentSource && this.isPlaying) {
      this.audioQueue.push(audioBuffer)
    } else {
      await this.playBuffer(audioBuffer)
    }
  }

  /**
   * @param {boolean} [isContinuation] 队列内后续片段为 true：不在此段单独解除「TTS 期间关麦」
   */
  async playBuffer(audioBuffer, isContinuation = false) {
    const ctx = this.ensureTtsContext()
    if (!isContinuation && this._captureWorkletNode) {
      this._muteMicForTts = true
      this._clearSilenceTimer()
      this._pcmChunks = []
    }
    return new Promise((resolve) => {
      const source = ctx.createBufferSource()
      source.buffer = audioBuffer
      source.connect(ctx.destination)
      source.onended = async () => {
        this.isPlaying = false
        this.currentSource = null
        if (this.audioQueue.length > 0) {
          const next = this.audioQueue.shift()
          await this.playBuffer(next, true)
        } else if (!isContinuation && this._captureWorkletNode) {
          this._muteMicForTts = false
        }
        resolve()
      }
      this.isPlaying = true
      this.currentSource = source
      source.start()
    })
  }

  /**
   *  POST /goffer/interview/voice-stream：读 SSE，解析用户/面试官文案 + audioData（TTS）。
   */
  async _readVoiceStreamSse(body, signal) {
    const reader = body.getReader()
    const decoder = new TextDecoder()
    let buffer = ''
    let textAccum = ''
    /**
     * 后端常把「一整段 MP3/WAV」拆成多行 base64；逐行 decode 时除首包外多为不完整帧，
     * decodeAudioData 失败后会误走 PCM 路径 → 杂音/听不清。与 playResponseStream 相同：先拼字节再解码。
     */
    const sseTtsChunks = []
    const flushStreamingTts = async () => {
      if (!sseTtsChunks.length) return
      const merged = sseTtsChunks.flat()
      sseTtsChunks.length = 0
      await this.playAudioIntegerArray(merged)
    }

    if (this.onVoiceMessage) {
      this._dispatchVoiceMessage({ type: 'segment-start' })
    }

    try {
      while (true) {
        if (signal?.aborted) break
        const { done, value } = await reader.read()
        if (done) break
        buffer += decoder.decode(value, { stream: true })
        const lines = buffer.split(/\r?\n/)
        buffer = lines.pop() || ''
        for (const line of lines) {
          if (!line.startsWith('data:')) continue
          const raw = line.slice(5).trim()
          if (!raw || raw === '[DONE]') continue
          const parsed = parseSseEventDataLine(raw)
          if (!parsed || typeof parsed !== 'object') continue
          const row = Array.isArray(parsed) ? parsed[0] : parsed
          if (!row || typeof row !== 'object') continue

          if (this.onVoiceMessage) {
            const rowContent = typeof row.content === 'string' ? row.content : ''
            if (hasRolePrefixMarkersInContent(rowContent)) {
              const audioArr = pickAudioSamplesFromRow(row)
              const sidRaw = row.sessionId ?? row.session_id
              const sid = normalizeStreamSessionId(sidRaw)
              if (sid) {
                this._dispatchVoiceMessage({ type: 'session', sessionId: sid })
              }
              const segments = parseRolePrefixedContent(rowContent)
              let audioHooked = false
              for (const seg of segments) {
                if (seg.role === 'user') {
                  this._clearVoiceStreamAiAccBeforeUserSpeech()
                  this._voiceStreamUserAcc = mergeStreamingRoleText(
                    this._voiceStreamUserAcc,
                    seg.text,
                  )
                  this._dispatchVoiceMessage({
                    type: 'user',
                    accumulated: this._voiceStreamUserAcc,
                  })
                } else {
                  this._voiceStreamAiAcc = mergeStreamingRoleText(this._voiceStreamAiAcc, seg.text)
                  const withAudio = Boolean(!audioHooked && audioArr?.length)
                  this._dispatchVoiceMessage({
                    type: 'ai',
                    accumulated: this._voiceStreamAiAcc,
                    ...(withAudio ? { audioData: audioArr } : {}),
                  })
                  if (withAudio) audioHooked = true
                }
              }
              if (audioArr?.length && !audioHooked) {
                this._dispatchVoiceMessage({
                  type: 'ai',
                  accumulated: this._voiceStreamAiAcc,
                  audioData: audioArr,
                  audioOnly: true,
                })
              }
              if (audioArr?.length) {
                sseTtsChunks.push(audioArr)
              }
              continue
            }

            const parts = splitVoiceStreamRow(row)
            const incomingText = !!(parts.userFull || parts.userDelta || parts.aiDelta)
            if (parts.sessionId) {
              this._dispatchVoiceMessage({ type: 'session', sessionId: parts.sessionId })
            }
            if (parts.userFull) {
              this._clearVoiceStreamAiAccBeforeUserSpeech()
              this._voiceStreamUserAcc = mergeStreamingRoleText(
                this._voiceStreamUserAcc,
                parts.userFull,
              )
              this._dispatchVoiceMessage({ type: 'user', accumulated: this._voiceStreamUserAcc })
            } else if (parts.userDelta) {
              this._clearVoiceStreamAiAccBeforeUserSpeech()
              this._voiceStreamUserAcc = mergeStreamingRoleText(
                this._voiceStreamUserAcc,
                parts.userDelta,
              )
              this._dispatchVoiceMessage({ type: 'user', accumulated: this._voiceStreamUserAcc })
            }
            if (parts.aiDelta) {
              this._voiceStreamAiAcc = mergeStreamingRoleText(this._voiceStreamAiAcc, parts.aiDelta)
              this._dispatchVoiceMessage({
                type: 'ai',
                accumulated: this._voiceStreamAiAcc,
                audioData: parts.audioData,
              })
            } else if (parts.audioData?.length) {
              /* 仅有 TTS、无 content 增量时仍回调并播放（面试官纯语音片） */
              this._dispatchVoiceMessage({
                type: 'ai',
                accumulated: this._voiceStreamAiAcc,
                audioData: parts.audioData,
                audioOnly: true,
              })
            }
            /* 先出字再播上一段 TTS，避免「等整段面试官音频播完才出现用户转写」 */
            if (incomingText && sseTtsChunks.length) {
              await flushStreamingTts()
            }
            if (parts.audioData?.length) {
              sseTtsChunks.push(parts.audioData)
            }
            continue
          }

          const c = row.content
          if (typeof c === 'string' && c) {
            textAccum += c
            this.onTranscript?.(textAccum)
            if (sseTtsChunks.length) await flushStreamingTts()
          }
          const ad = row.audioData
          if (Array.isArray(ad) && ad.length) {
            sseTtsChunks.push(ad)
          }
        }
      }
    } catch (e) {
      if (e?.name !== 'AbortError') console.warn('[VoiceInterview] voice-stream SSE 读取', e)
    } finally {
      await flushStreamingTts()
      if (this._sawAiInCurrentVoiceSse) {
        this._clearVoiceStreamUserAccAfterInterviewerReply()
      }
    }
  }

  /**
   * 单片段流水线（串行）：POST voice-stream（SSE：文案 + TTS 整数数组）。
   * 【修改】替代原「voice → 轮询 voice-text → TTS」。
   */
  async _runVoiceChunkPipeline(formData, blob, signal) {
    void blob
    this._sawAiInCurrentVoiceSse = false
    const url = buildInterviewVoiceStreamUrl(this.sessionId, this.mode)

    console.info('[VoiceInterview] POST /goffer/interview/voice-stream（SSE）…')
    const res = await fetch(url.toString(), {
      method: 'POST',
      headers: {
        ...(this.getToken() ? { Authorization: `Bearer ${this.getToken()}` } : {}),
      },
      body: formData,
      signal,
    })
    if (!res.ok) {
      const errBody = await res.text().catch(() => '')
      console.warn('[VoiceInterview] voice-stream HTTP', res.status, errBody.slice(0, 300))
      throw new Error(`voice-stream ${res.status}`)
    }
    console.info('[VoiceInterview] 上传音频成功')
    const ct = (res.headers.get('content-type') || '').toLowerCase()
    if (ct.includes('text/event-stream') && res.body) {
      await this._readVoiceStreamSse(res.body, signal)
      return
    }
    const data = await res.json().catch(() => null)
    const payload = data?.data != null && typeof data.data === 'object' ? data.data : data
    if (this.onVoiceMessage && payload && typeof payload === 'object' && !Array.isArray(payload)) {
      const jsonContent = typeof payload.content === 'string' ? payload.content : ''
      if (hasRolePrefixMarkersInContent(jsonContent)) {
        const audioArr = pickAudioSamplesFromRow(payload)
        const sid = normalizeStreamSessionId(payload.sessionId ?? payload.session_id)
        if (sid) {
          this._dispatchVoiceMessage({ type: 'session', sessionId: sid })
        }
        const segments = parseRolePrefixedContent(jsonContent)
        let audioHooked = false
        for (const seg of segments) {
          if (seg.role === 'user') {
            this._clearVoiceStreamAiAccBeforeUserSpeech()
            this._voiceStreamUserAcc = mergeStreamingRoleText(this._voiceStreamUserAcc, seg.text)
            this._dispatchVoiceMessage({ type: 'user', accumulated: this._voiceStreamUserAcc })
          } else {
            this._voiceStreamAiAcc = mergeStreamingRoleText(this._voiceStreamAiAcc, seg.text)
            const withAudio = Boolean(!audioHooked && audioArr?.length)
            this._dispatchVoiceMessage({
              type: 'ai',
              accumulated: this._voiceStreamAiAcc,
              ...(withAudio ? { audioData: audioArr } : {}),
            })
            if (withAudio) audioHooked = true
          }
        }
        if (audioArr?.length && !audioHooked) {
          this._dispatchVoiceMessage({
            type: 'ai',
            accumulated: this._voiceStreamAiAcc,
            audioData: audioArr,
            audioOnly: true,
          })
        }
        if (audioArr?.length) {
          await this.playAudioIntegerArray(audioArr)
        }
      } else {
        const parts = splitVoiceStreamRow(payload)
        if (parts.sessionId) {
          this._dispatchVoiceMessage({ type: 'session', sessionId: parts.sessionId })
        }
        if (parts.userFull) {
          this._clearVoiceStreamAiAccBeforeUserSpeech()
          this._voiceStreamUserAcc = mergeStreamingRoleText(
            this._voiceStreamUserAcc,
            parts.userFull,
          )
          this._dispatchVoiceMessage({ type: 'user', accumulated: this._voiceStreamUserAcc })
        } else if (parts.userDelta) {
          this._clearVoiceStreamAiAccBeforeUserSpeech()
          this._voiceStreamUserAcc = mergeStreamingRoleText(
            this._voiceStreamUserAcc,
            parts.userDelta,
          )
          this._dispatchVoiceMessage({ type: 'user', accumulated: this._voiceStreamUserAcc })
        }
        if (parts.aiDelta) {
          this._voiceStreamAiAcc = mergeStreamingRoleText(this._voiceStreamAiAcc, parts.aiDelta)
          this._dispatchVoiceMessage({
            type: 'ai',
            accumulated: this._voiceStreamAiAcc,
            audioData: parts.audioData,
          })
        } else if (parts.audioData?.length) {
          this._dispatchVoiceMessage({
            type: 'ai',
            accumulated: this._voiceStreamAiAcc,
            audioData: parts.audioData,
            audioOnly: true,
          })
        }
        if (parts.audioData?.length) {
          await this.playAudioIntegerArray(parts.audioData)
        }
      }
      if (this._sawAiInCurrentVoiceSse) {
        this._clearVoiceStreamUserAccAfterInterviewerReply()
      }
    } else {
      const text = extractVoiceTextFromResponse({ data })
      if (text?.trim()) this.onTranscript?.(text)
      const arr = extractAudioIntegerArray({ data })
      if (arr?.length) await this.playAudioIntegerArray(arr)
    }
  }

  stopRecording() {
    this._clearSilenceTimer()

    const pendingTail = this._pcmChunks.length > 0 ? mergeFloat32Arrays(this._pcmChunks) : null
    this._pcmChunks = []

    try {
      this.abortController?.abort()
    } catch {
      /* noop */
    }
    this.abortController = null

    if (
      pendingTail &&
      float32HasSpeechAnyWindow(pendingTail) &&
      this.sessionId &&
      !isPlaceholderSessionId(this.sessionId)
    ) {
      this._scheduleVoiceUploadFromMergedPcm(pendingTail, undefined)
    } else {
      this._chunkPipelineChain = Promise.resolve()
    }

    this._disconnectCaptureGraph()
    this.mediaRecorder = null
    if (this.stream) {
      this.stream.getTracks().forEach((t) => t.stop())
      this.stream = null
    }
    this.paused = false
    this._muteMicForTts = false
    this._voiceStreamUserAcc = ''
    this._voiceStreamAiAcc = ''
    this._lastAiTextForEchoCheck = ''
    this.audioQueue = []
    this.isPlaying = false
    this.currentSource = null
    if (this.audioContext && this.audioContext.state !== 'closed') {
      try {
        this.audioContext.close()
      } catch {
        /* noop */
      }
    }
    /* 勿关闭 _ttsContext，否则退出语音面试瞬间 SSE 尾包 TTS 无法出声 */
  }
}

/**
 * @param {object} [options]
 * @param {(evt: { type: string, accumulated?: string, sessionId?: string, audioData?: number[] }) => void} [options.onVoiceStreamMessage] 若传入（如 Java 模拟面试），语音流写入列表而非输入框
 * @param {boolean} [options.autoPauseAfterUtterance] 为 true 时：在「静音满 VOICE_SILENCE_SEND_MS 合并上传」之后自动 pause
 * @param {() => void} [options.onAfterUtteranceSilencePause] 仅在上述自动暂停路径中、于 pause 之前调用，用于 UI 重置「下一轮用户气泡」等；手动点暂停不会触发
 */
export function useVoiceChatRecognition(options = {}) {
  const userStore = useUserStore()
  const isListening = ref(false)
  const isPaused = ref(false)
  const liveTranscript = ref('')
  const lastError = ref(null)
  const { onVoiceStreamMessage } = options

  function createManager() {
    const onSilencePauseHook =
      typeof options.onAfterUtteranceSilencePause === 'function'
        ? options.onAfterUtteranceSilencePause
        : null
    return new InterviewVoiceManager({
      getToken: () => userStore.token || '',
      onTranscript: (text) => {
        if (!onVoiceStreamMessage && text) liveTranscript.value = text
      },
      onVoiceMessage: onVoiceStreamMessage || null,
      autoPauseAfterUtterance: options.autoPauseAfterUtterance === true,
      onUtteranceEnd: () => {
        try {
          onSilencePauseHook?.()
        } catch (e) {
          console.warn('[VoiceInterview] onAfterUtteranceSilencePause', e)
        }
        pause()
      },
    })
  }

  const managerRef = shallowRef(createManager())

  async function start(opts = {}) {
    lastError.value = null
    const { sessionId, mode } = opts
    if (isPlaceholderSessionId(sessionId)) {
      lastError.value = new Error('SESSION_NOT_READY')
      console.warn(
        '[VoiceInterview] 拒绝录音：sessionId 仍为本地占位，请先发送文字完成首轮对话以获取服务端 sessionId',
      )
      isListening.value = false
      return
    }
    managerRef.value.setSessionId(sessionId ?? '')
    managerRef.value.setMode(mode)
    try {
      await managerRef.value.startRecording()
      isListening.value = true
      isPaused.value = false
      liveTranscript.value = ''
    } catch (e) {
      lastError.value = e
      console.error('[VoiceChat] 无法开始录音', e)
      isListening.value = false
    }
  }

  function stop() {
    managerRef.value.stopRecording()
    isListening.value = false
    isPaused.value = false
    managerRef.value = createManager()
  }

  function pause() {
    managerRef.value.pauseRecording()
    isPaused.value = true
  }

  function resume() {
    managerRef.value.resumeRecording()
    isPaused.value = false
  }

  function togglePauseResume() {
    if (isPaused.value) resume()
    else pause()
  }

  return {
    isListening,
    isPaused,
    liveTranscript,
    lastError,
    start,
    stop,
    pause,
    resume,
    togglePauseResume,
  }
}

/** 预创建会话接口实现在 @/apis/chat，此处再导出以兼容从 composable 引入 */
export { createVoiceInterviewSession } from '@/apis/chat'
