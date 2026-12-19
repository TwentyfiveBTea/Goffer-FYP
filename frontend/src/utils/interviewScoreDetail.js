import { maskMarkdownCode } from '@/utils/markdown'
import { getScoreDetail } from '@/apis/score'
import { normalizeSessionIdParam, isPlaceholderSessionId } from '@/utils/sessionId'

/** 已成功拉取并展示过评分详情的 sessionId，避免流式重复触发 */
const completedScoreDetail = new Set()
const pendingScoreDetail = new Set()

export function shouldFetchInterviewScoreDetail(aiText) {
  const s = String(aiText ?? '')
  if (!s.trim()) return false
  if (/totalScore/i.test(s)) return true
  if (/面试\s*已?\s*结束|本场面试结束|面试到此结束|面试结束/i.test(s)) return true
  return false
}

/** 是否为面试评分 data 对象（含 evaluation / advantages 等，不含技术画像渲染） */
function isInterviewScoreDataObject(o) {
  if (!o || typeof o !== 'object' || Array.isArray(o)) return false
  return (
    'evaluation' in o ||
    'advantages' in o ||
    'disadvantages' in o ||
    'suggestion' in o
  )
}

/** 仅拼接四段文案：与后端 InterviewScoreRespDTO.data 中 evaluation 等字段一致，不输出 score / totalScore */
function formatInterviewScoreDtoToPlainText(obj) {
  const ev = String(obj.evaluation ?? '').trim()
  const ad = String(obj.advantages ?? '').trim()
  const di = String(obj.disadvantages ?? '').trim()
  const su = String(obj.suggestion ?? '').trim()
  const parts = []
  if (ev) parts.push(`总体评价\n${ev}`)
  if (ad) parts.push(`优势分析\n${ad}`)
  if (di) parts.push(`劣势分析\n${di}`)
  if (su) parts.push(`改进建议\n${su}`)
  return parts.join('\n\n')
}

export function formatScoreDetailPayload(raw) {
  if (raw == null) return ''
  if (typeof raw === 'string') return raw.trim() ? raw : ''
  if (typeof raw === 'object') {
    if (isInterviewScoreDataObject(raw)) {
      return formatInterviewScoreDtoToPlainText(raw)
    }
    if (typeof raw.message === 'string' && raw.message.trim()) return raw.message
    try {
      return JSON.stringify(raw, null, 2)
    } catch {
      return String(raw)
    }
  }
  return String(raw)
}

/**
 * 去掉「技术画像」整块（含模块：评分与各技术栈分数），保留总体评价 / 优势分析等后续内容。
 * 兼容 Markdown 标题：`### 技术画像`、`### 总体评价` 等。
 */
export function stripTechnicalPortraitFromScoreText(text) {
  const s = String(text ?? '')
  if (!s.includes('技术画像')) return s
  const headings = maskMarkdownCode(s)
  const start = headings.search(/^[ \t]*#{0,6}[ \t]*(?:\*\*)?技术画像/m)
  if (start === -1) return s

  const tail = headings.slice(start)
  let end = tail.search(/^[ \t]*#{0,6}[ \t]*(?:\*\*)?(?:总体评价|优势分析|劣势分析|改进建议)/m)
  // 兼容模型把总体评价紧接在分数后面、没有另起一行的情况。
  if (end === -1) end = tail.search(/(?:\*\*)?总体评价/)
  const before = s.slice(0, start).trimEnd()
  return end === -1 ? before : [before, s.slice(start + end)].filter(Boolean).join('\n\n')
}

export async function fetchInterviewScoreDetailText(sessionId) {
  const sid = normalizeSessionIdParam(sessionId)
  if (!sid || sid === '0' || isPlaceholderSessionId(sid)) return null
  const res = await getScoreDetail(sid)
  const raw = res?.data?.data ?? res?.data
  const text = stripTechnicalPortraitFromScoreText(formatScoreDetailPayload(raw))
  return text || null
}

/**
 * 当 AI 文案含 totalScore 或面试结束语义时，拉取评分详情并通过 appendAi 追加为新的 AI 气泡（同一会话仅一次）。
 */
export async function runAppendInterviewScoreDetailIfNeeded({ aiText, getSessionId, appendAi }) {
  if (!shouldFetchInterviewScoreDetail(aiText)) return
  const sid = normalizeSessionIdParam(getSessionId?.())
  if (!sid || sid === '0' || isPlaceholderSessionId(sid)) return
  if (completedScoreDetail.has(sid)) return
  if (pendingScoreDetail.has(sid)) return
  pendingScoreDetail.add(sid)
  try {
    const text = await fetchInterviewScoreDetailText(sid)
    if (!text) return
    completedScoreDetail.add(sid)
    appendAi(`【面试评分详情】\n\n${text}`)
  } catch (e) {
    console.error('[interviewScoreDetail] 拉取评分详情失败', e)
  } finally {
    pendingScoreDetail.delete(sid)
  }
}
