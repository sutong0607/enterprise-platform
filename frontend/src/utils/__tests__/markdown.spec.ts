import { describe, expect, it } from 'vitest'
import { renderMarkdown } from '../markdown'

describe('markdown sanitizer (KB rich text allow-list)', () => {
  it('escapes script/img/event-handler HTML instead of rendering it', () => {
    const out = renderMarkdown('<script>alert(1)</script> <img src=x onerror=alert(1)>')
    expect(out).not.toContain('<script')
    expect(out).not.toContain('<img')
    expect(out).toContain('&lt;script&gt;')
    expect(out).toContain('&lt;img')
  })

  it('only turns http(s) or root-relative links into anchors', () => {
    const ok = renderMarkdown('[ok](https://example.com/a?b=1)')
    expect(ok).toContain('href="https://example.com/a?b=1"')
    expect(ok).toContain('rel="noopener noreferrer"')
    const js = renderMarkdown('[x](javascript:alert(1))')
    expect(js).not.toContain('<a ')
    const data = renderMarkdown('[x](data:text/html,<script>alert(1)</script>)')
    expect(data).not.toContain('<a ')
    expect(data).not.toContain('<script')
  })

  it('keeps fenced code escaped and renders headings/emphasis/lists', () => {
    const code = renderMarkdown('```\n<script>alert(1)</script>\n```')
    expect(code).toContain('<pre class="md-code"><code>')
    expect(code).not.toContain('<script')
    expect(code).toContain('&lt;script&gt;')
    const rich = renderMarkdown('# 标题\n\n**粗** 和 *斜* 与 `inline`\n\n- one\n- two\n> quote')
    expect(rich).toContain('<h1>标题</h1>')
    expect(rich).toContain('<strong>粗</strong>')
    expect(rich).toContain('<em>斜</em>')
    expect(rich).toContain('<code>inline</code>')
    expect(rich).toContain('<ul><li>one</li><li>two</li></ul>')
    expect(rich).toContain('<blockquote>quote</blockquote>')
  })

  it('handles null/undefined input safely', () => {
    expect(renderMarkdown(null)).toBe('')
    expect(renderMarkdown(undefined)).toBe('')
  })
})
