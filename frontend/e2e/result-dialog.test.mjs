// 操作结果弹窗
import { BASE, dir, finish, launch, ok } from './common.mjs'

const b = await launch()

const c = await b.newContext({
  viewport: { width: 1440, height: 900 },
  permissions: ['clipboard-read', 'clipboard-write'],
})
const p = await c.newPage()
p.setDefaultTimeout(6000)
const logs = []
p.on('pageerror', (e) => logs.push(String(e)))
p.on('console', (m) => ['error', 'warning'].includes(m.type()) && logs.push(m.text()))
const hash = '#/mbeans?name=' + encodeURIComponent('demo:type=UserService')
const run = async (p, n, args = {}) => {
  const o = p.locator(`[data-op="${n}"]`)
  if (!(await o.locator('form').count())) await o.locator('.op-head').click()
  for (const k in args) await o.getByLabel(k).fill(args[k])
  await o.getByRole('button', { name: '执行', exact: true }).click()
  const y = o.getByRole('button', { name: '确定执行' })
  if (await y.count()) await y.click()
  return o
}
await p.goto(BASE + hash)
const d = p.locator('dialog[open]'),
  t = d.locator('textarea')
let o = p.locator('[data-op="updateUser(int,User)"]')
ok('折叠时标出不能执行', (await o.innerText()).includes('不能执行'))
await o.locator('.op-head').click()
ok(
  '说明参数和类型',
  (await o.innerText()).includes('user（User）') &&
    (await o.getByRole('button', { name: '执行', exact: true }).isDisabled()),
)
o = await run(p, 'getAdmin()')
await d.waitFor()
ok('返回 bean 可执行并弹窗', JSON.parse(await t.inputValue()).name === '李四')
const bx = await d.boundingBox()
ok('弹窗足够大', bx.width > 1300 && bx.height > 800)
await d.getByRole('button', { name: '关闭' }).click()
await d.waitFor({ state: 'detached' })
await o.getByRole('button', { name: '查看结果' }).click()
await d.waitFor()
ok('可再次打开', true)
await p.mouse.click(5, 5)
await d.waitFor({ state: 'detached' })
ok('点击空白关闭', true)
o = await run(p, 'exportOrders(int)', { count: '300' })
await d.waitFor()
const v = await t.inputValue()
ok('300 条完整', JSON.parse(v).length === 300 && (await d.locator('.notice').count()) === 0)
ok('long 精度', v.includes('9007199254740993,'))
await d.getByRole('button', { name: '复制全部' }).click()
ok('复制内容完整', (await p.evaluate(() => navigator.clipboard.readText())) === v)
await p.screenshot({ path: dir + 'r.png' })
await p.keyboard.press('Escape')
await run(p, 'exportOrders(int)', { count: '6000' })
await d.locator('.notice').waitFor()
ok('截断时提示', (await t.inputValue()).includes('共 6000 项'))
await p.keyboard.press('Escape')
await run(p, 'exportJson()')
await d.waitFor()
const j = await t.inputValue()
ok(
  'JSON 字符串格式化',
  j.includes('\n  "id": 9007199254740993,') &&
    j.includes('"a,b:{c}"') &&
    j.includes('"empty": []') &&
    j.includes('1.10'),
  j,
)
await p.keyboard.press('Escape')
o = await run(p, 'addUser(String)', { name: 'x' })
await o.getByText('执行成功').waitFor()
await p.waitForTimeout(200)
ok('简单值不弹窗', (await d.count()) === 0)
ok('控制台无错误', !logs.length, logs[0])
await finish(b)
