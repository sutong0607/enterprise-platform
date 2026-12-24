/**
 * Small dependency-free Markdown renderer for knowledge documents. All input is HTML-escaped
 * first; only a fixed allow-list of tags is generated afterwards, so document content can never
 * inject scripts or event handlers. Supports headings, emphasis, inline/code blocks, safe links,
 * blockquotes and simple lists.
 */
function escapeHtml(value: string): string {
  return value
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

export function renderMarkdown(source: string | null | undefined): string {
  const raw = (source ?? '').replace(/\r\n/g, '\n')
  const codeBlocks: string[] = []
  let text = escapeHtml(raw)
  text = text.replace(/```([\w-]*)\n([\s\S]*?)```/g, (_match, _lang: string, code: string) => {
    const token = `\u0000CODEBLOCK${codeBlocks.length}\u0000`
    codeBlocks.push(`<pre class="md-code"><code>${code}</code></pre>`)
    return token
  })
  text = text.replace(/`([^`\n]+)`/g, '<code>$1</code>')
  text = text.replace(/^(#{1,6})\s+(.*)$/gm, (_match, hashes: string, content: string) => {
    const level = hashes.length
    return `<h${level}>${content}</h${level}>`
  })
  text = text.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
  text = text.replace(/(^|[^*])\*([^*\n]+)\*/g, '$1<em>$2</em>')
  text = text.replace(
    /\[([^\]]+)\]\((https?:\/\/[^\s)]+|\/[^\s)]*)\)/g,
    '<a href="$2" target="_blank" rel="noopener noreferrer">$1</a>',
  )
  text = text.replace(/^&gt;\s?(.*)$/gm, '<blockquote>$1</blockquote>')
  text = text.replace(/^(?:- |\* )(.*)$/gm, '<li>$1</li>')
  text = text.replace(/\n/g, '<br/>')
  codeBlocks.forEach((html, index) => {
    text = text.replace(`\u0000CODEBLOCK${index}\u0000`, html)
  })
  return text.replace(/(<li>.*?<\/li>(?:\s*<br\/>)?)+/g, (block) => {
    const items = block.replace(/<br\/>/g, '')
    return `<ul>${items}</ul>`
  })
}
