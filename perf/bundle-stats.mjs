#!/usr/bin/env node
// Stage 14 bundle size snapshot: reads frontend/dist/assets and writes a small JSON summary.
import fs from 'node:fs'
import path from 'node:path'

const dist = process.argv[2] ?? 'frontend/dist'
const out = process.argv[3]
const assets = path.join(dist, 'assets')
const files = fs.existsSync(assets)
  ? fs.readdirSync(assets).map((name) => {
      const full = path.join(assets, name)
      const stat = fs.statSync(full)
      return { name, bytes: stat.size, ext: path.extname(name).replace('.', '') }
    })
  : []
const js = files.filter((f) => f.ext === 'js')
const css = files.filter((f) => f.ext === 'css')
const html = path.join(dist, 'index.html')
const indexHtml = fs.existsSync(html) ? fs.readFileSync(html, 'utf8') : ''
const entryJs = [...indexHtml.matchAll(/src="\/assets\/([^"]+\.js)"/g)].map((m) => m[1])
const entryCss = [...indexHtml.matchAll(/href="\/assets\/([^"]+\.css)"/g)].map((m) => m[1])
const sizeOf = (names) => files.filter((f) => names.includes(f.name)).reduce((s, f) => s + f.bytes, 0)
const summary = {
  generatedAt: new Date().toISOString(),
  dist,
  totalBytes: files.reduce((s, f) => s + f.bytes, 0),
  jsTotalBytes: js.reduce((s, f) => s + f.bytes, 0),
  cssTotalBytes: css.reduce((s, f) => s + f.bytes, 0),
  jsFiles: js.length,
  cssFiles: css.length,
  entryJs: entryJs.map((n) => ({ name: n, bytes: files.find((f) => f.name === n)?.bytes ?? 0 })),
  entryCss: entryCss.map((n) => ({ name: n, bytes: files.find((f) => f.name === n)?.bytes ?? 0 })),
  entryJsBytes: sizeOf(entryJs),
  entryCssBytes: sizeOf(entryCss),
  largestJs: js.sort((a, b) => b.bytes - a.bytes).slice(0, 12),
  largestCss: css.sort((a, b) => b.bytes - a.bytes).slice(0, 6),
  jsChunksOver500kb: js.filter((f) => f.bytes > 500 * 1024).length,
}
const text = JSON.stringify(summary, null, 2) + '\n'
if (out) { fs.mkdirSync(path.dirname(out), { recursive: true }); fs.writeFileSync(out, text) }
console.log(`total=${(summary.totalBytes / 1024).toFixed(0)}KB js=${(summary.jsTotalBytes / 1024).toFixed(0)}KB css=${(summary.cssTotalBytes / 1024).toFixed(0)}KB entryJs=${(summary.entryJsBytes / 1024).toFixed(0)}KB entryCss=${(summary.entryCssBytes / 1024).toFixed(0)}KB chunks>500KB=${summary.jsChunksOver500kb}`)
