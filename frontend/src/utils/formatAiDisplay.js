import { stripTechnicalPortraitFromScoreText } from '@/utils/interviewScoreDetail'
import { mapMarkdownLines } from '@/utils/markdown'

/** 只清理面试协议中的标签，保留 Markdown 和代码里的缩进、运算符。 */
export function formatAiMessageText(raw) {
  const text = stripTechnicalPortraitFromScoreText(raw)
  if (!/评价|追问|优势分析|劣势分析|改进建议|总结|评分详情/.test(text)) return text

  return mapMarkdownLines(text, (line, code) => {
    if (code) return line
    return line
      .replace(/\*\*(追问评价|评价|追问)([：:])\*\*/g, '$1$2')
      .replace(/\*\*(评价|追问)\*\*(?=[ \t]*[：:])/g, '$1')
      .replace(/\*\*追问评价\*\*/g, '追问评价')
      .replace(/^[ \t]*(?:#{1,6}[ \t]*)?(?:追问评价[：:]?|(?:评价|追问)[ \t]*[：:])[ \t]*/, '')
      .replace(/([。！？;；])[ \t]*(?:追问评价[：:]?|(?:评价|追问)[ \t]*[：:])[ \t]*/g, '$1')
      .replace(
        /([。！？;；])[ \t]*((?:总体评价|优势分析|劣势分析|改进建议|总结|评分详情)[ \t]*[:：])/g,
        '$1\n\n$2',
      )
  })
}
