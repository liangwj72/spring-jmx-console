// 用真实的 demo 检查概览、内存和线程页面。只检查数据是否合理，界面细节由使用模拟数据的测试检查
import { readFileSync } from 'node:fs'
import { BASE, dir, finish, isProblem, launch, ok, step } from './common.mjs'

const b = await launch()
const p = await b.newPage({ viewport: { width: 1280, height: 900 } })
p.setDefaultTimeout(8000)
const logs = []
p.on('pageerror', (e) => logs.push(String(e)))
p.on('console', (m) => isProblem(m) && logs.push(m.text()))
const chart = (n) => p.getByRole('region', { name: n, exact: true })
// 数值不变时曲线是水平线，高度为 0，会被当成不可见，所以只等它存在

/** 执行 demo:type=ThreadDemo 的操作 */
async function invoke(operation, signature = [], args = []) {
  const r = await p.request.post(BASE + 'api/mbeans/invoke', { data: { name: 'demo:type=ThreadDemo', operation, signature, args } })
  if (!r.ok()) throw new Error(await r.text())
}

await step('概览', async () => {
  await p.goto(BASE)
  for (const n of ['堆内存', '线程', '类']) await chart(n).locator('path').first().waitFor({ state: 'attached' })
  // 需要两次采样才有 CPU
  await p.waitForTimeout(5500)
  await p.getByRole('button', { name: '刷新', exact: true }).click()
  await chart('CPU').locator('path').first().waitFor({ state: 'attached' })
  ok('四张图都有数据', true)
  const card = p.getByRole('region', { name: 'VM 概要' })
  const text = await card.innerText()
  ok('VM 概要', /\d+@/.test(text) && text.includes('处理器') && !/undefined|NaN|null/.test(text), text)
  ok('VM 参数', (await card.getByLabel('VM 参数').inputValue()).includes('-Xmx256m'))
  await p.screenshot({ path: dir + 'overview.png', fullPage: true })
})
await step('内存', async () => {
  await p.goto(BASE + '#/memory')
  const row = (n) => p.locator('.data-table tr', { has: p.getByRole('button', { name: n, exact: true }) })
  await row('堆').waitFor()
  ok('堆的最大值', (await row('堆').innerText()).includes('256 MB'), await row('堆').innerText())
  ok('没有上限', (await row('Metaspace').innerText()).includes('无上限'))
  await row('G1 Old Gen').click()
  await chart('G1 Old Gen').locator('path').first().waitFor({ state: 'attached' })
  ok('内存池的曲线', true)
  await p.getByRole('button', { name: '执行 GC' }).click()
  await p.getByRole('button', { name: '确定' }).click()
  const notice = await p.locator('.ok-notice').innerText()
  ok('执行 GC', /已用 .+ → .+，耗时 \d+ ms/.test(notice), notice)
  await p.waitForFunction(() => [...document.querySelectorAll('tr')].some((r) => r.innerText.includes('G1 Old Generation') && Number(r.cells[1].innerText) > 0))
  ok('GC 次数增加', true)
  await p.screenshot({ path: dir + 'memory.png', fullPage: true })
})
await step('线程', async () => {
  await invoke('burnCpu', ['int'], ['30'])
  await p.goto(BASE + '#/threads')
  const rows = p.locator('.thread-table tbody tr')
  await rows.filter({ hasText: 'cpu-burner-' }).waitFor()
  await p.waitForFunction(() => parseFloat(document.querySelector('.thread-table tbody .cpu')?.innerText) > 50)
  ok('占用 CPU 的线程排在最前', (await rows.first().innerText()).includes('cpu-burner-'))
  await rows.first().getByRole('link').click()
  const detail = p.getByRole('region', { name: '线程详情' })
  ok('堆栈', (await detail.getByLabel('堆栈').inputValue()).includes('demo.mbean.ThreadDemo'))
  await p.goto(BASE + '#/threads?id=99999999')
  await detail.getByText('线程不存在或已结束').waitFor()
  ok('不存在的线程', true)
})
await step('死锁', async () => {
  const drawer = p.locator('.drawer')
  await p.getByRole('button', { name: '检测死锁' }).click()
  await drawer.getByText('没有发现死锁').waitFor()
  await drawer.getByRole('button', { name: '关闭' }).click()
  await invoke('monitorDeadlock')
  await invoke('lockDeadlock')
  // 等四个线程都进入等待
  await p.waitForTimeout(500)
  await p.getByRole('button', { name: '检测死锁' }).click()
  await drawer.getByText('发现 2 组死锁').waitFor()
  ok('两种锁都能检测', (await drawer.locator('li').count()) === 4)
  await p.screenshot({ path: dir + 'deadlock.png' })
  await drawer.getByRole('link', { name: /^order-worker-/ }).first().click()
  const detail = p.getByRole('region', { name: '线程详情' })
  await detail.getByRole('heading', { name: /^order-worker-/ }).waitFor()
  ok('显示锁和持有者', /StockLock@/.test(await detail.innerText()) && /stock-worker-/.test(await detail.innerText()))
  await drawer.getByRole('button', { name: '关闭' }).click()
  const [download] = await Promise.all([p.waitForEvent('download'), p.getByRole('button', { name: '导出堆栈' }).click()])
  const text = readFileSync(await download.path(), 'utf8')
  // Spring Boot 启动完成后 main 线程就结束了，所以检查控制台自己的线程
  ok('导出堆栈', /^"jmx-console-sampler" #\d+ daemon /m.test(text) && /已持有 <demo\.mbean\.ThreadDemo\$OrderLock@/.test(text))
})
ok('控制台无错误', !logs.length, logs[0])
await finish(b)
