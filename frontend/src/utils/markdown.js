import MarkdownIt from 'markdown-it'

// 仅允许解析器生成的标签，不执行消息中的 HTML，也不自动加载外部图片。
const markdown = new MarkdownIt({ html: false, breaks: true }).disable('image')
markdown.renderer.rules.table_open = () => '<div class="markdown-table"><table>'
markdown.renderer.rules.table_close = () => '</table></div>'
markdown.renderer.rules.link_open = (tokens, index, options, env, renderer) => {
  tokens[index].attrSet('target', '_blank')
  tokens[index].attrSet('rel', 'noopener noreferrer')
  return renderer.renderToken(tokens, index, options)
}

export function renderMarkdown(text) {
  return markdown.render(text ?? '')
}

// 面试标签也可能出现在代码示例中，用解析器的行范围跳过代码块，包括流式输出时未闭合的围栏。
export function mapMarkdownLines(text, transform) {
  const lines = text.split('\n')
  const codeLines = new Set()
  if (/`{3}|~{3}|^(?: {4}|\t)/m.test(text)) {
    for (const token of markdown.parse(text, {})) {
      if (token.type !== 'fence' && token.type !== 'code_block') continue
      const [start, end] = token.map
      for (let i = start; i < end; i++) codeLines.add(i)
    }
  }
  return lines.map((line, i) => transform(line, codeLines.has(i))).join('\n')
}

// 保持原文偏移量，以便匹配评分标题后按原文切分。
export function maskMarkdownCode(text) {
  return mapMarkdownLines(text, (line, code) => (code ? '-'.repeat(line.length) : line))
}
