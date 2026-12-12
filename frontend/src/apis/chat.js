import request, { baseURL } from '@/utils/request'
import { normalizeSessionIdParam } from '@/utils/sessionId'

//  获取所有会话标题
export const getAllChatTitles = (token) =>
  // request.get('/goffer/get-title', { headers: token ? { Authorization: `Bearer ${token}` } : {} })
   request.get('/test', { headers: token ? { Authorization: `Bearer ${token}` } : {} })

// //获取所有面试标题
// export const getAllInterviewTitles = () => request.get('/goffer/get-interview-title')

//聊天历史查询接口
export const getChatHistory = (keyword) =>
  request.get('/goffer/get-history', { params: { keyword } })

/**
 * 获取面试历史列表
 * @param {string} [token] Bearer；不传则走拦截器
 * @param {Record<string, unknown>} [params] 如 `{ mode: InterviewMode.BACKEND | FRONTEND }`，由后端按赛道筛选
 */
export const getInterviewHistory = (token, params) => {
  const config = {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  }
  if (params != null && typeof params === 'object' && Object.keys(params).length) {
    config.params = params
  }
  return request.get('/goffer/get-interview-history', config)
}

// 获取聊天信息接口
export const getChatMessage = (sessionId, token) =>
  request.get(
    '/goffer/get-chat-message',
    { params: { sessionId: normalizeSessionIdParam(sessionId) } },
    { headers: token ? { Authorization: `Bearer ${token}` } : {} },
  )

/**
 * 获取单场面试对话（需与面试赛道一致时传 mode，否则后端可能只查后端表导致空列表）
 * @param {string|number} sessionId
 * @param {string} [token]
 * @param {Record<string, unknown>} [params] 如 `{ mode: InterviewMode.FRONTEND }`
 */
export const getInterviewMessage = (sessionId, token, params) => {
  const q = { sessionId: normalizeSessionIdParam(sessionId) }
  if (params != null && typeof params === 'object') {
    Object.assign(q, params)
  }
  return request.get('/goffer/get-interview-message', {
    params: q,
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  })
}
//面试对话接口 (实现首次对话sessionId和message为null)
export const INTERVIEW_API_PATH = '/goffer/interview'
export const InterviewMode = {
  BACKEND: 1,
  FRONTEND: 2,
}
export const InteractionMode = {
  TEXT: 'text',
  VOICE: 'voice',
}

export function createInterviewFormData({
  sessionId,
  mode,
  message,
  audioFile,
  interactionMode = InteractionMode.TEXT,
  firstInterviewDialogue = false,
} = {}) {
  const fd = new FormData()

  if (firstInterviewDialogue) {
    fd.append('sessionId', null)
    fd.append('message', null)
  } else if (sessionId != null && sessionId !== '') {
    fd.append('sessionId', String(sessionId))
  }

  if (mode != null && mode !== '') {
    fd.append('mode', String(mode))
  }

  if (message != null && message !== '') {
    fd.append('message', message)
  }

  if (audioFile instanceof File || audioFile instanceof Blob) {
    fd.append('audioFile', audioFile)
  }
  fd.append('interactionMode', interactionMode || InteractionMode.TEXT)
  return fd
}
//面试对话接口
export const interviewConversation = (formData) => request.post(INTERVIEW_API_PATH, formData)

/** 语音面试（音频）：POST + Query sessionId/mode + multipart audioFile — 响应 data 为 integer[] 音频流 */
export const INTERVIEW_VOICE_PATH = '/goffer/interview/voice'
export const postInterviewVoice = (formData, { sessionId, mode } = {}) =>
  request.post(INTERVIEW_VOICE_PATH, formData, {
    params: {
      sessionId: normalizeSessionIdParam(sessionId),
      mode: mode ?? InterviewMode.BACKEND,
    },
    timeout: 120000,
  })

/** 语音面试（文本）：POST /goffer/interview/voice-text，Query sessionId/mode；Body multipart/form-data，字段 audioFile（必需）。响应多为 text/event-stream（SSE） */
export const INTERVIEW_VOICE_TEXT_PATH = '/goffer/interview/voice-text'
export const postInterviewVoiceText = (formData, { sessionId, mode } = {}) =>
  request.post(INTERVIEW_VOICE_TEXT_PATH, formData, {
    params: {
      sessionId: normalizeSessionIdParam(sessionId),
      mode: mode ?? InterviewMode.BACKEND,
    },
    timeout: 120000,
  })

/** 预创建面试会话：POST /goffer/interview/create-session，Query mode；响应 JSON 的 data 为 sessionId（int64） */
export const INTERVIEW_CREATE_SESSION_PATH = '/goffer/interview/create-session'

/** @param {number} [mode] InterviewMode.BACKEND | FRONTEND */
export const postCreateInterviewSession = (mode) =>
  request.post(INTERVIEW_CREATE_SESSION_PATH, null, {
    params: { mode: mode ?? InterviewMode.BACKEND },
  })

/**
 * 预创建会话并返回可用的 sessionId 字符串（供语音面试开始前调用）。
 * @param {number} [mode]
 * @returns {Promise<string>}
 */
export async function createVoiceInterviewSession(mode) {
  const res = await postCreateInterviewSession(mode)
  const raw = res?.data?.data
  const sid = normalizeSessionIdParam(raw)
  if (!sid || sid === '0') {
    throw new Error('预创建会话失败：未返回有效 sessionId')
  }
  return sid
}

/** 语音面试（合并音频+文本流）：POST /goffer/interview/voice-stream，Query sessionId/mode；Body multipart audioFile → text/event-stream */
export const INTERVIEW_VOICE_STREAM_PATH = '/goffer/interview/voice-stream'

/**
 * 拼接语音流接口完整 URL（供 fetch + SSE 使用；axios 对 SSE 流式响应不便直接消费）。
 * @param {string|number|bigint} sessionId
 * @param {number} [mode]
 */
export function buildInterviewVoiceStreamUrl(sessionId, mode) {
  const url = new URL(`${baseURL}${INTERVIEW_VOICE_STREAM_PATH}`)
  url.searchParams.set('sessionId', String(normalizeSessionIdParam(sessionId)))
  url.searchParams.set('mode', String(mode ?? InterviewMode.BACKEND))
  return url.toString()
}
