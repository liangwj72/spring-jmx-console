import { mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { chromium } from 'playwright-core'

/** 页面地址，由 run.mjs 传入 */
export const BASE = process.env.E2E_URL ?? 'http://127.0.0.1:5173/'

/** 截图目录，不提交 */
export const dir = fileURLToPath(new URL('./screenshots/', import.meta.url))
mkdirSync(dir, { recursive: true })

/** 使用本机安装的 Chrome，不另外下载浏览器 */
/** 默认已登录；login: false 时从登录页开始 */
export async function launch({ login = true, ...options } = {}) {
  const browser = await chromium.launch({ channel: 'chrome', ...options })
  if (!login) return browser
  for (const create of ['newPage', 'newContext']) {
    const original = browser[create].bind(browser)
    browser[create] = async (o) => {
      const target = await original(o)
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
