// JSON 显示和复制
import { BASE, dir, finish, launch, ok } from './common.mjs'

const b = await launch()
const c = await b.newContext({
  viewport: { width: 1440, height: 900 },
  permissions: ['clipboard-read', 'clipboard-write'],
})
const p = await c.newPage()
p.setDefaultTimeout(5000)
const logs = []
p.on('pageerror', (e) => logs.push(String(e)))
p.on('console', (m) => ['error', 'warning'].includes(m.type()) && logs.push(m.text()))
const at = (n) => p.locator(`[data-attr="${n}"]`)
const open = async (n) => {
  await at(n).locator('button.summary').first().click()
  const t = at(n).locator('textarea')
  await t.waitFor()
  return t
}
await p.goto(BASE + '#/mbeans?name=' + encodeURIComponent('demo:type=UserService'))
const t = await open('Admin'),
  v = await t.inputValue(),
  j = JSON.parse(v)
ok('bean 是合法 JSON', j.name === '李四' && j.age === 9 && j.friend.name === '王五')
ok('循环引用', String(j.friend.friend).startsWith('（循环引用）'), v)
ok('只读', (await t.getAttribute('readonly')) !== null)
ok('没有编辑按钮', (await at('Admin').getByRole('button', { name: '编辑' }).count()) === 0)
await at('Admin').getByRole('button', { name: '复制' }).click()
ok('复制', (await p.evaluate(() => navigator.clipboard.readText())) === v)
await at('Admin').scrollIntoViewIfNeeded()
await p.screenshot({ path: dir + 'j.png' })
ok('map', JSON.parse(await (await open('Scores')).inputValue())['语文'] === 90)
ok('map 的值是 bean', JSON.parse(await (await open('UsersByCity')).inputValue())['上海'].name === '王五')
ok('简单列表 JSON', JSON.stringify(JSON.parse(await (await open('Ports')).inputValue())) === '[8080,8081]')
await p.goto(BASE + '#/mbeans?name=' + encodeURIComponent('java.lang:type=Memory'))
const m = await open('NonHeapMemoryUsage')
ok('CompositeData 数字', /"max": -1\b/.test(await m.inputValue()))
ok('控制台无错误', !logs.length, logs[0])
await finish(b)
