/**
 * 将面试/评分等 AI 返回的类 Markdown 文案转为易读纯文本：去掉 **，表格与章节分行展示。
 */

import { stripTechnicalPortraitFromScoreText } from '@/utils/interviewScoreDetail'

/** 行首 ATX 标题标记 ###、## 等 */
function stripMarkdownHeadingMarkers(s) {
  return String(s).replace(/^[ \t]*#{1,6}\s+/gm, '')
}

/** 单独一行的 Markdown 水平线 --- */
function stripMarkdownHrLines(s) {
  return String(s).replace(/^[ \t]*-{3,}[ \t]*$/gm, '')
}

/** 字段名被反引号包裹时去掉，如 `evaluation`： */
function stripBackticksAroundFieldNames(s) {
  return String(s).replace(/`([a-zA-Z_][a-zA-Z0-9_]*)`\s*[:：]/g, '$1：')
}

/** 去掉 AI 结构化标签「追问评价」「评价：」「追问：」等（不误伤「总体评价」「技术评价」等词） */
function stripInterviewEvaluationLabels(s) {
  let t = String(s)
  t = t.replace(/(^|\n)\s*#{0,6}\s*追问评价\s*[:：]?\s*/g, '$1')
  t = t.replace(/(^|\n)\s*追问评价\s*[:：]?\s*/g, '$1')
  t = t.replace(/([。！？;；])\s*追问评价\s*[:：]?\s*/g, '$1')
  t = t.replace(/(^|\n)\s*#{0,6}\s*追问\s*[:：]\s*/g, '$1')
  t = t.replace(/(^|\n)\s*追问\s*[:：]\s*/g, '$1')
  t = t.replace(/([。！？;；])\s*追问\s*[:：]\s*/g, '$1')
  t = t.replace(/(^|\n)\s*#{0,6}\s*评价\s*[:：]\s*/g, '$1')
  t = t.replace(/(^|\n)\s*评价\s*[:：]\s*/g, '$1')
  t = t.replace(/([。！？;；])\s*评价\s*[:：]\s*/g, '$1')
  return t.replace(/\n{3,}/g, '\n\n')
}

/** 去掉 Markdown 代码块围栏（含未闭合的 ```js / ``` 等），避免末尾残留 ```js */
function stripMarkdownCodeFences(s) {
  let t = String(s).replace(/\r\n/g, '\n')
  t = t.replace(/^\s*```[\w#+.\-]*\s*$/gm, '')
  t = t.replace(/\s*```[\w#+.\-]*\s*$/gm, '')
  let prev = ''
  while (prev !== t) {
    prev = t
    t = t.replace(/\s*```[\w#+.\-]*\s*$/gm, '').trimEnd()
  }
  return t
}

function isMarkdownTableSeparatorRow(line) {
  const t = String(line).trim()
  if (!t.includes('|')) return false
  const inner = t.replace(/^\|/, '').replace(/\|$/, '')
  return /^[\s\-:|]+$/.test(inner)
}

function formatPipeTableLine(line) {
  const t = String(line).trim()
  if (!t.includes('|')) return line
  const cells = t
    .split('|')
    .map((c) => c.trim())
    .filter((c) => c.length > 0)
  if (cells.length < 2) return line
  if (cells.every((c) => /^[\-:]+$/.test(c))) return ''
  if (cells.length === 2) return `${cells[0]}：${cells[1]}`
  return cells.join(' ｜ ')
}

/**
 * @param {unknown} raw
 * @returns {string}
 */
export function formatAiMessageText(raw) {
  let s = String(raw ?? '')
  if (!s.trim()) return ''

  s = s.replace(/\*\*/g, '')

  s = s.replace(/\r\n/g, '\n')

  s = stripTechnicalPortraitFromScoreText(s)

  s = stripMarkdownHrLines(s)
  s = stripMarkdownHeadingMarkers(s)
  s = stripBackticksAroundFieldNames(s)

  s = stripMarkdownCodeFences(s)

  s = s.replace(/\|\|/g, '\n')

  let lines = s.split('\n').map((l) => l.trim())

  lines = lines
    .map((l) => {
      if (isMarkdownTableSeparatorRow(l)) return ''
      if (l.includes('|')) return formatPipeTableLine(l)
      return l
    })
    .filter((l) => l.length > 0)

  s = lines.join('\n')

  s = s.replace(
    /([。！？;；])\s*((技术画像|总体评价|优势分析|劣势分析|改进建议|总结|评分详情)\s*[:：])/g,
    '$1\n\n$2',
  )

  s = s.replace(/\n{3,}/g, '\n\n')

  s = stripMarkdownCodeFences(s)

  s = stripInterviewEvaluationLabels(s)

  return s.trim()
}
