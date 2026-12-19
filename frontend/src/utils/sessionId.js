/**
 * 将 sessionId 规范为接口查询参数用的字符串。
 * 兼容 BigInt、以及超过 Number.MAX_SAFE_INTEGER 时必须保持的十进制串，避免经 Number 失真。
 */
export function normalizeSessionIdParam(v) {
  if (v == null || v === '') return ''
  if (typeof v === 'bigint') return v.toString()
  return String(v).trim()
}

/**
 * 是否为前端本地占位会话 id（如 createSession 生成的 `s_${Date.now()}`）。
 * 文档要求语音/面试接口传「当前对话」的 sessionId，该值应由首次对话流式响应返回并写入 store，
 * 在收到服务端 id 之前不应调用 /goffer/interview/voice 等接口。
 */
export function isPlaceholderSessionId(v) {
  if (v == null || v === '') return true
  return String(v).trim().startsWith('s_')
}
