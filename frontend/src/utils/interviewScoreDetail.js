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
  let s = String(text ?? '')
  s = s.replace(/\*\*/g, '')

  const portraitHead = /\n\s*#{0,6}\s*技术画像\s*[:：]?/
  const portraitHeadLineStart = /^#{0,6}\s*技术画像\s*[:：]?/m

  let iPortrait = s.search(portraitHead)
  if (iPortrait !== -1) {
    iPortrait += 1
  } else {
    const at = s.search(portraitHeadLineStart)
    if (at === -1) return s.trim()
    iPortrait = at
  }

  const tail = s.slice(iPortrait)
  const rel = (re) => {
    const m = tail.search(re)
    return m === -1 ? -1 : iPortrait + m
  }

  const sectionAfter = /\n\s*#{0,6}\s*(总体评价|优势分析|劣势分析|改进建议)\s*[:：]?/
  const iOverall = rel(/\n\s*#{0,6}\s*总体评价\s*[:：]?/)
  const iAdv = rel(/\n\s*#{0,6}\s*优势分析\s*[:：]?/)
  const iWeak = rel(/\n\s*#{0,6}\s*劣势分析\s*[:：]?/)
  const iImp = rel(/\n\s*#{0,6}\s*改进建议\s*[:：]?/)
  const iAny = rel(sectionAfter)

  const candidates = [iOverall, iAdv, iWeak, iImp, iAny]
    .filter((i) => i !== -1)
    .sort((a, b) => a - b)
  if (candidates.length) {
    const cutEnd = candidates[0]
    return (s.slice(0, iPortrait) + s.slice(cutEnd)).replace(/\n{3,}/g, '\n\n').trim()
  }

  const glued = s.indexOf('总体评价', iPortrait + 3)
  if (glued !== -1) {
    return (s.slice(0, iPortrait) + s.slice(glued)).replace(/\n{3,}/g, '\n\n').trim()
  }

  return s.slice(0, iPortrait).trim()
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
