import { stripTechnicalPortraitFromScoreText } from '@/utils/interviewScoreDetail'

/**
 * 从「总体评价 / 总体评价及建议」等标题处截断，用于面试回顾里把「总结」与前面过程分开渲染。
 */
function findSummarySectionStartIndex(s) {
  const patterns = [
    /\n\s*#{0,6}\s*总体评价及建议\s*[:：]?\s*/,
    /\n\s*#{0,6}\s*\*\*总体评价\*\*/,
    /\n\s*\*\*总体评价\*\*/,
    /\n\s*#{0,6}\s*总体评价\s*[:：]/,
    /\n\s*总体评价\s*[:：]?\s*\n/,
    /\n\s*总体评价\s*[:：]/,
    /\n\s*#{0,6}\s*总体评价\s*\n/,
    /^\s*#{0,6}\s*总体评价及建议\s*[:：]?\s*/,
    /^\s*#{0,6}\s*\*\*总体评价\*\*/,
    /^\s*\*\*总体评价\*\*/,
    /^\s*#{0,6}\s*总体评价\s*[:：]/,
    /^\s*总体评价\s*[:：]/,
  ]
  let best = -1
  for (const re of patterns) {
    const m = s.search(re)
    if (m !== -1 && (best === -1 || m < best)) best = m
  }
  return best
}

/**
 * 流式结束后：若同一段里既有「过程反馈」又有「总体评价」起的小结，拆成两条 AI 气泡（html / java 模拟面试）。
 */
export function splitLastAiBubbleAfterMockInterviewStream(chatStore, track, fullText) {
  const { main, summary } = splitAiMessageMainAndSummary(fullText)
  if (!summary || !main) return
  if (track === 'html') {
    chatStore.setStreamingAiTextHtml(main)
    chatStore.beginStreamingAiHtml()
    chatStore.setStreamingAiTextHtml(summary)
  } else if (track === 'java') {
    chatStore.setStreamingAiTextJava(main)
    chatStore.beginStreamingAiJava()
    chatStore.setStreamingAiTextJava(summary)
  }
}

/**
 * @returns {{ main: string, summary: string }}
 */
export function splitAiMessageMainAndSummary(text) {
  let s = String(text ?? '').replace(/\r\n/g, '\n')
  s = stripTechnicalPortraitFromScoreText(s)

  const idx = findSummarySectionStartIndex(s)
  if (idx === -1) {
    return { main: s.trim(), summary: '' }
  }

  const main = s.slice(0, idx).trim()
  const summary = s.slice(idx).trim()
  if (!summary) {
    return { main: s.trim(), summary: '' }
  }
  return { main, summary }
}

/**
 * 将接口返回的对话列表展开：若某条 AI 文案中同时包含「面试过程」与「总体评价」总结段，则拆成两条 AI 气泡。
 */
export function expandInterviewMessagesForReview(messages) {
  const out = []
  for (const m of messages || []) {
    const role = m?.role === 'ai' ? 'ai' : 'user'
    const text = String(m?.text ?? '')
    if (role !== 'ai') {
      out.push({ role, text })
      continue
    }
    const { main, summary } = splitAiMessageMainAndSummary(text)
    if (main) out.push({ role: 'ai', text: main })
    if (summary) out.push({ role: 'ai', text: summary })
    if (!main && !summary) out.push({ role: 'ai', text })
  }
  return out
}
