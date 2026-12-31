// 用真实的 demo 检查接口记录。界面细节由使用模拟数据的测试检查
import { BASE, dir, finish, isProblem, launch, ok, step } from './common.mjs'

const APP = process.env.E2E_APP
const b = await launch()
const p = await b.newPage({ viewport: { width: 1280, height: 900 } })
p.setDefaultTimeout(8000)
const logs = []
p.on('pageerror', (e) => logs.push(String(e)))
p.on('console', (m) => isProblem(m) && logs.push(m.text()))
const row = (text) => p.locator('tr.request').filter({ hasText: text })
const refresh = () => p.getByRole('button', { name: '刷新', exact: true }).click()
const status = (r) => r.locator('.status-code').innerText()
const cost = async (r) => Number((await r.locator('td').last().innerText()).replace(/\D/g, ''))

await step('记录', async () => {
  await Promise.all(
    ['api/demo?q=%E9%94%AE%E7%9B%98&token=abc', 'api/slow?ms=300', 'api/async?ms=200', 'api/error', 'none'].map((x) => fetch(APP + x)),
  )
  await p.goto(BASE)
  await p.getByRole('link', { name: '接口记录' }).click()
  await row('/api/demo').waitFor()
  ok('每个请求只记录一次', (await p.locator('tr.request').count()) === 5, await p.locator('.request-table').innerText())
  ok('参数已解码和脱敏', (await row('/api/demo').innerText()).includes('/api/demo?q=键盘&token=******'))
  ok('慢接口', (await status(row('/api/slow'))) === '200' && (await cost(row('/api/slow'))) >= 295)
  ok('异步接口', (await status(row('/api/async'))) === '200' && (await cost(row('/api/async'))) >= 195)
  ok('失败的接口', (await status(row('/api/error'))) === '500' && (await status(row('/none'))) === '404')
  await p.screenshot({ path: dir + 'requests.png' })
})
await step('增量读取和清空', async () => {
  await fetch(APP + 'api/demo?n=2')
  await refresh()
  await row('n=2').waitFor()
  ok('新记录加在原有记录之后', (await p.locator('tr.request').count()) === 6)
  await p.getByRole('button', { name: '清空' }).click()
  await p.getByRole('button', { name: '确定' }).click()
  await p.getByText('还没有接口记录').waitFor()
  await fetch(APP + 'api/demo?n=3')
  await refresh()
  await row('n=3').waitFor()
  ok('清空后继续记录', (await p.locator('tr.request').count()) === 1)
})
ok('控制台无错误', !logs.length, logs[0])
await finish(b)
