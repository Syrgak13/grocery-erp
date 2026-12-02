// NFR-006: стартовый JavaScript ≤ 500 КБ gzip. Считает скрипты, подключённые в dist/index.html,
// и их статические импорты (modulepreload). Ленивые чанки маршрутов не входят в бюджет.
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { gzipSync } from 'node:zlib'

const LIMIT_BYTES = 500 * 1024
const dist = new URL('../dist/', import.meta.url).pathname
const html = readFileSync(join(dist, 'index.html'), 'utf8')
const files = [...html.matchAll(/(?:src|href)="\/(assets\/[^"]+\.js)"/g)].map((m) => m[1])

if (files.length === 0) {
  console.error('No entry scripts found in dist/index.html — run npm run build first')
  process.exit(1)
}

let total = 0
for (const file of new Set(files)) {
  const size = gzipSync(readFileSync(join(dist, file))).length
  total += size
  console.log(`${file}: ${(size / 1024).toFixed(1)} KB gzip`)
}
console.log(`Initial JS: ${(total / 1024).toFixed(1)} KB gzip (limit ${LIMIT_BYTES / 1024} KB)`)
if (total > LIMIT_BYTES) {
  console.error('Initial JS budget exceeded (NFR-006)')
  process.exit(1)
}
