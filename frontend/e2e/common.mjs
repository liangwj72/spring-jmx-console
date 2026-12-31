import { mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { chromium } from 'playwright-core'

/** 页面地址，由 run.mjs 传入 */
export const BASE = process.env.E2E_URL ?? 'http://127.0.0.1:5173/'

/** 是否连接真实的演示项目，而不是模拟后端 */
export const DEMO = !!process.env.E2E_DEMO

/** 截图目录，不提交 */
export const dir = fileURLToPath(new URL(DEMO ? './screenshots/demo/' : './screenshots/', import.meta.url))
mkdirSync(dir, { recursive: true })

/** 浏览器控制台中不应该出现的内容。接口返回错误状态码时，浏览器总会输出一条，页面已经处理，不算问题 */
export const isProblem = (m) => ['error', 'warning'].includes(m.type()) && !(DEMO && m.text().startsWith('Failed to load resource'))

/** 使用本机安装的 Chrome，不另外下载浏览器。默认已登录；login: false 时从登录页开始 */
export async function launch({ login = true, ...options } = {}) {
  const browser = await chromium.launch({ channel: 'chrome', ...options })
  if (!login) return browser
  for (const create of ['newPage', 'newContext']) {
    const original = browser[create].bind(browser)
    browser[create] = async (o) => {
      const target = await original(o)
      if (DEMO) {
        const response = await target.request.post(BASE + 'api/login', { data: { username: 'admin', password: process.env.E2E_PASSWORD } })
        if (!response.ok()) throw new Error(`登录演示项目失败：${response.status()}`)
        return target
      }
      await target.addInitScript(() => localStorage.setItem('jmx-console.mock-login', JSON.stringify({ loginAt: Date.now(), lastAccess: Date.now() })))
      return target
    }
  }
  return browser
}

/** 操作右上角“模拟数据”菜单中的选项 */
export async function demo(page, label, on = true) {
  const menu = page.locator('.demo')
  await menu.locator('summary').click()
  await menu.getByLabel(label).setChecked(on)
  await menu.locator('summary').click()
}

let bad = 0

export function ok(name, condition, detail = '') {
  if (!condition) bad++
  console.log((condition ? 'PASS ' : 'FAIL ') + name + (condition ? '' : ' → ' + detail))
}

/** 一步失败后继续执行后面的步骤 */
export async function step(name, run) {
  try {
    await run()
  } catch (e) {
    ok(name, false, String(e).slice(0, 300))
  }
}

export async function finish(browser) {
  await browser.close()
  console.log('DONE')
  process.exitCode = bad ? 1 : 0
}
