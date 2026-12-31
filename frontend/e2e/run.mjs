// 并行运行浏览器测试。默认启动使用模拟后端的开发服务器；加 --demo 时连接真实的演示项目。
// 可以只运行指定的测试：npm run e2e -- list json
import { spawn } from 'node:child_process'
import { readdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { createServer } from 'vite'
import { PASSWORD, checkJar, startDemo } from './demo-server.mjs'

const here = fileURLToPath(new URL('.', import.meta.url))
const TIMEOUT = 60_000
/** 也能连接演示项目的测试。其他测试要快进浏览器时间，真实后端的时间不会跟着变化 */
const DEMO_TESTS = ['attributes-operations', 'json', 'list', 'long-content', 'notifications-metadata', 'result-dialog']
/** 只能连接演示项目的测试 */
const DEMO_ONLY = ['demo-jvm', 'demo-requests']

const args = process.argv.slice(2)
const demo = args.includes('--demo')
const all = demo
  ? [...DEMO_TESTS, ...DEMO_ONLY]
  : readdirSync(here)
      .filter((f) => f.endsWith('.test.mjs'))
      .map((f) => f.replace('.test.mjs', ''))
      .filter((n) => !DEMO_ONLY.includes(n))
const chosen = args.filter((a) => a !== '--demo')
const names = chosen.length ? chosen : all
const unknown = names.filter((n) => !all.includes(n))
if (unknown.length) {
  console.error(`没有这些测试：${unknown.join('、')}。可用：${all.join('、')}`)
  process.exit(1)
}

/** 返回测试使用的地址和停止方法，连接演示项目时还有演示项目自己的地址 */
let open
let server
if (demo) {
  checkJar()
  open = startDemo
} else {
  server = await createServer({
    root: fileURLToPath(new URL('..', import.meta.url)),
    mode: 'mock',
    logLevel: 'error',
    server: { host: '127.0.0.1', port: 5183 },
  })
  await server.listen()
  open = async () => ({ url: server.resolvedUrls.local[0], stop() {} })
}

const execute = (name, { url, app }) =>
  new Promise((resolve) => {
    const child = spawn(process.execPath, [`${here}${name}.test.mjs`], {
      env: { ...process.env, E2E_URL: url, ...(demo && { E2E_DEMO: '1', E2E_PASSWORD: PASSWORD, E2E_APP: app }) },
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

async function run(name) {
  let target
  try {
    target = await open()
    return await execute(name, target)
  } catch (e) {
    console.log(`失败  ${name}：${e.message}`)
    return false
  } finally {
    target?.stop()
  }
}

const results = await Promise.all(names.map(run))
await server?.close()
process.exit(results.every(Boolean) ? 0 : 1)
