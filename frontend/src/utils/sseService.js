import { fetchEventSource, EventStreamContentType } from '@microsoft/fetch-event-source'
import JSONbigint from 'json-bigint'
import { baseURL } from '@/utils/request'
import { useUserStore } from '@/stores'

import { INTERVIEW_API_PATH, InteractionMode } from '@/apis/chat'

/**
 *
 * 使用 json-bigint（useNativeBigInt）将整型解析为 BigInt，再在 normalizeStreamSessionId 中转成字符串。
 * 普通对话 POST /goffer/chat 与 面试对话 POST /goffer/interview 的 SSE 行共用下列解析逻辑。
 */
const sseLineJson = JSONbigint({ useNativeBigInt: true })

/**
 * 解析 SSE 单行 data：兼容文档示例中的数组包一层 `[{ sessionId, content }]`。
 * @param {string} raw
 * @returns {Record<string, unknown>|null} 解析失败返回 null
 */
export function parseSseEventDataLine(raw) {
  try {
    let parsed = sseLineJson.parse(raw)
    if (Array.isArray(parsed) && parsed.length > 0) {
      parsed = parsed[0]
    }
    return parsed
  } catch {
    return null
  }
}

async function readSseErrorMessage(response) {
  const text = await response.text().catch(() => '')
  if (!text?.trim()) return `请求失败 ${response.status}`
  try {
    const j = JSON.parse(text)
    return j.message || j.msg || j.error || (typeof j.data === 'string' ? j.data : null) || text
  } catch {
    return text.length > 400 ? `${text.slice(0, 400)}…` : text
  }
}

//普通对话接口实现流式输出
export function sessionIdForGofferApi(sessionId) {
  if (sessionId == null || sessionId === '') return undefined
  const s = String(sessionId)
  if (s.startsWith('s_')) return undefined
  return s
}

/**
 * SSE 行里解析出的 sessionId：文档里可能出现 0 占位；勿把 0 当作真实会话 id 写入 store，否则第二轮会带 sessionId "0" 触发服务端 500。
 * 【补充】json-bigint 解析出的整型为 BigInt，此处统一转为字符串；仍可与后端 string / number 入参兼容。
 */
export function normalizeStreamSessionId(v) {
  if (v == null || v === '') return undefined
  // 【原实现】未处理 BigInt，大整数若被 JSON.parse 成 Number 会先失真
  if (typeof v === 'bigint') {
    if (v === 0n) return undefined
    const s = v.toString()
    return s === '0' ? undefined : s
  }
  if (v === 0 || v === '0') return undefined
  const s = String(v).trim()
  if (!s || s === '0') return undefined
  return s
}

/**
 * 从 json-bigint 解析后的对象取出 content / sessionId（与普通对话、面试对话字段一致）。
 * sessionId 可能为 BigInt，经 normalizeStreamSessionId 变为字符串，避免进 Number 失真。
 */
export function extractChatLikeSsePayload(parsed) {
  if (!parsed || typeof parsed !== 'object') return null
  const content = parsed.content ?? ''
  const sidRaw =
    parsed.sessionId ?? parsed.session_id ?? parsed.data?.sessionId ?? parsed.data?.session_id
  const sessionId = normalizeStreamSessionId(sidRaw)
  return { content, sessionId }
}

/**

 * POST /goffer/chat，SSE：每行 data: {"sessionId","content"}
  * @param {object} opts
  * @param {string|undefined} opts.sessionId - 可选，服务端会话 id
  * @param {string} opts.message - 用户消息
  * @param {(p: { content: string, sessionId?: string }) => void} [opts.onChunk]
   * @param {() => void} [opts.onDone]
  * @param {(err: unknown) => void} [opts.onError]
  * @param {AbortSignal} [opts.signal]

 */

export function streamGofferChat({ sessionId, message, onChunk, onDone, onError, signal }) {
  const userStore = useUserStore()
  const token = userStore?.token || ''
  const body = { message }
  const sid = sessionIdForGofferApi(sessionId)
  console.log('面试对话sessionId', sid)
  if (sid !== undefined) body.sessionId = sid
  return fetchEventSource(`${baseURL}/goffer/chat`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: EventStreamContentType,
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify(body),
    signal,
    openWhenHidden: true,
    async onopen(response) {
      if (!response.ok) {
        const msg = await readSseErrorMessage(response)
        throw new Error(msg)
      }
    },

    onmessage(ev) {
      const raw = ev.data
      if (raw == null || raw === '' || raw === '[DONE]') return

      const parsed = parseSseEventDataLine(raw)
      const payload = extractChatLikeSsePayload(parsed)
      if (!payload) return
      onChunk?.({ content: payload.content, sessionId: payload.sessionId })
    },

    onerror(err) {
      onError?.(err)
      throw err
    },
  }).then(() => {
    onDone?.()
  })
}

// ---------- 面试对话：POST /goffer/interview，响应 SSE（content / sessionId / audioData / isFinal）----------
// 【与普通对话一致】SSE data 行使用同一套 parseSseEventDataLine（json-bigint）+ extractChatLikeSsePayload，避免 sessionId 大整数进 Number 失真。
// 【说明】曾用 multipart/form-data，若服务端返回 415 Unsupported Media Type，多为接口实际只接受 application/json（如 Spring @RequestBody），故改为 JSON 与 /goffer/chat 一致；语音上传请另传 audioFile（multipart）时再扩展。

/**
 * 面试流式：data 行 JSON 可含 audioData、isFinal（字符串 "true"|"false"）
 */
export function streamGofferInterview({
  sessionId,
  mode,
  message,
  audioFile,
  interactionMode = InteractionMode.TEXT,
  onChunk,
  onDone,
  onError,
  signal,
}) {
  const userStore = useUserStore()
  const token = userStore?.token || ''
  const sid = sessionIdForGofferApi(sessionId)
  const firstInterviewDialogue = sid === undefined

  const body = {
    interactionMode: interactionMode || InteractionMode.TEXT,
  }
  if (mode != null && mode !== '') body.mode = mode
  if (firstInterviewDialogue) {
    body.sessionId = null
    body.message = message != null && message !== '' ? message : null
  } else {
    if (sid !== undefined) body.sessionId = sid
    if (message != null && message !== '') body.message = message
  }

  return fetchEventSource(`${baseURL}${INTERVIEW_API_PATH}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: EventStreamContentType,
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify(body),
    signal,
    openWhenHidden: true,
    async onopen(response) {
      if (!response.ok) {
        const msg = await readSseErrorMessage(response)
        throw new Error(msg)
      }
    },
    onmessage(ev) {
      const raw = ev.data
      if (raw == null || raw === '' || raw === '[DONE]') return
      // try {
      //   const parsed = JSON.parse(raw)
      //   const piece = parsed.content ?? ''
      //   const sidRaw =
      //     parsed.sessionId ?? parsed.session_id ?? parsed.data?.sessionId ?? parsed.data?.session_id
      //   const sidFromStream = normalizeStreamSessionId(sidRaw)
      //   const audioData = parsed.audioData ?? ''
      //   const isFinalRaw = parsed.isFinal
      //   const isFinal =
      //     isFinalRaw === true ||
      //     isFinalRaw === 'true' ||
      //     String(isFinalRaw).toLowerCase() === 'true'
      //   onChunk?.({ content: piece, sessionId: sidFromStream, audioData, isFinal })
      // } catch {
      //   // 非 JSON 行忽略
      // }
      const parsed = parseSseEventDataLine(raw)
      const payload = extractChatLikeSsePayload(parsed)
      if (!payload) return
      const audioData = parsed.audioData ?? ''
      const isFinalRaw = parsed.isFinal
      const isFinal =
        isFinalRaw === true || isFinalRaw === 'true' || String(isFinalRaw).toLowerCase() === 'true'
      onChunk?.({
        content: payload.content,
        sessionId: payload.sessionId,
        audioData,
        isFinal,
      })
    },
    onerror(err) {
      onError?.(err)
      throw err
    },
  }).then(() => {
    onDone?.()
  })
}
