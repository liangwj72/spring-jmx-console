// 启动临时的开发服务器，并行运行全部测试。可以只运行指定的测试：npm run e2e -- list json
import { spawn } from 'node:child_process'
import { readdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { createServer } from 'vite'

const here = fileURLToPath(new URL('.', import.meta.url))
const TIMEOUT = 60_000
const all = readdirSync(here)
  .filter((f) => f.endsWith('.test.mjs'))
  .map((f) => f.replace('.test.mjs', ''))
const names = process.argv.length > 2 ? process.argv.slice(2) : all
const unknown = names.filter((n) => !all.includes(n))
if (unknown.length) {
  console.error(`没有这些测试：${unknown.join('、')}。可用：${all.join('、')}`)
  process.exit(1)
}

const server = await createServer({
  root: fileURLToPath(new URL('..', import.meta.url)),
  logLevel: 'error',
  server: { host: '127.0.0.1', port: 5183 },
})
await server.listen()
const url = server.resolvedUrls.local[0]

const run = (name) =>
  new Promise((resolve) => {
    const child = spawn(process.execPath, [`${here}${name}.test.mjs`], {
      env: { ...process.env, E2E_URL: url },
      timeout: TIMEOUT,
    })
    let out = ''
    child.stdout.on('data', (d) => (out += d))
    child.stderr.on('data', (d) => (out += d))
    child.on('close', (code) => {
      const lines = out.trim().split('\n')
      const passed = lines.filter((l) => l.startsWith('PASS ')).length
      const good = code === 0 && lines.includes('DONE')
      console.log(`${good ? '通过' : '失败'}  ${name}：${passed} 项通过`)
      if (!good)
        console.log(
          lines.filter((l) => !l.startsWith('PASS ') && l !== 'DONE').join('\n') || `没有正常结束，退出码 ${code}`,
        )
      resolve(good)
    })
  })

const results = await Promise.all(names.map(run))
await server.close()
process.exit(results.every(Boolean) ? 0 : 1)
