// 超长内容的滚动条
import { BASE, dir, finish, launch, ok } from './common.mjs'

const b = await launch({ ignoreDefaultArgs: ['--hide-scrollbars'] })
const p = await b.newPage({ viewport: { width: 1440, height: 900 } })
p.setDefaultTimeout(5000)
const logs = []
p.on('pageerror', (e) => logs.push(String(e)))
p.on('console', (m) => ['error', 'warning'].includes(m.type()) && logs.push(m.text()))
const at = (n) => p.locator(`[data-attr="${n}"]`)
await p.goto(BASE + '#/mbeans?name=' + encodeURIComponent('demo:type=UserService'))
await at('LongLog').waitFor()
const m = (l) => l.evaluate((e) => ({ h: e.clientHeight, s: e.scrollHeight, bar: e.offsetWidth - e.clientWidth }))
for (const n of ['LongLog', 'LongLine', 'Team', 'Members']) {
  await at(n).locator('button.summary').first().click()
  const x = at(n).locator('.scroll')
  await x.waitFor()
  const r = await m(x)
  ok(n + ' 限高、可滚动、滚动条可见', r.h <= 362 && r.s > r.h && r.bar >= 11, JSON.stringify(r))
  if (n === 'LongLog' || n === 'Members') {
    await at(n).scrollIntoViewIfNeeded()
    await p.screenshot({ path: dir + n + '.png' })
  }
}
ok('全文完整', (await at('LongLog').locator('textarea').inputValue()).endsWith('处理第 3000 条数据'))
ok('摘要显示总长度', (await at('LongLine').locator('button.summary').innerText()).includes('共 20000 个字符'))
await at('LongItems').locator('button.summary').first().click()
await at('LongItems').locator('textarea').waitFor()
ok('列表长项完整', JSON.parse(await at('LongItems').locator('textarea').inputValue())[1].length === 1200)
await at('Notes').locator('button.summary').click()
const nt = at('Notes').locator('textarea')
await nt.waitFor()
const r = await m(nt)
ok('较短文本按内容高度', r.h < 300, JSON.stringify(r))
ok(
  '页面无横向溢出',
  (await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth)) &&
    (await p
      .locator('.panel-body')
      .first()
      .evaluate((e) => e.scrollWidth <= e.clientWidth)),
)
ok('控制台无错误', !logs.length, logs[0])
await finish(b)
