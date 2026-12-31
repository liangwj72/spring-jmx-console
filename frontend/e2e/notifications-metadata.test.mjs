// 通知和元数据抽屉
import { BASE, dir, finish, isProblem, launch, ok } from './common.mjs'

const b = await launch()
const p = await b.newPage({ viewport: { width: 1440, height: 900 } })
p.setDefaultTimeout(5000)
const logs = []
p.on('pageerror', (e) => logs.push(String(e)))
p.on('console', (m) => isProblem(m) && logs.push(m.text()))

await p.goto(BASE + '#/mbeans?name=' + encodeURIComponent('demo:type=UserService'))
const btn = p.locator('.mbean-head').getByRole('button', { name: /^通知/ }),
  dr = p.locator('.drawer:visible')
await btn.click()
await dr.getByRole('button', { name: '订阅', exact: true }).click()
await dr.getByText('已订阅，等待通知').waitFor()
await p.keyboard.press('Escape')
await dr.waitFor({ state: 'hidden' })
ok('Esc 关闭', true)
ok('按钮显示已订阅', (await btn.innerText()).includes('已订阅'))
const o = p.locator('[data-op="addUser(String,int)"]')
await o.locator('.op-head').click()
await o.getByLabel('name').first().fill('张三')
await o.getByLabel('age').fill('8')
await o.getByRole('button', { name: '执行', exact: true }).click()
await o.getByRole('button', { name: '确定执行' }).click()
await btn.locator('.badge').waitFor()
ok('关闭后仍接收，显示未读数', (await btn.locator('.badge').innerText()) === '1')
await btn.click()
ok('打开后清除未读', (await btn.locator('.badge').count()) === 0)
await dr.getByText('添加了用户 张三').click()
await dr.locator('textarea').waitFor()
if (JSON.parse(await dr.locator('textarea').inputValue()).name !== '张三') throw 1
ok('附加数据展开', true)
await p.screenshot({ path: dir + 'n1.png' })
await dr.getByRole('button', { name: '清空' }).click()
ok('清空', (await dr.locator('.notification').count()) === 0)
await dr.getByRole('button', { name: '取消订阅' }).click()
await dr.getByRole('button', { name: '订阅', exact: true }).waitFor()
ok('取消订阅', true)
await dr.getByRole('button', { name: '关闭' }).click()
await p.getByRole('button', { name: '元数据' }).click()
// 真实后端返回完整类名
ok(
  '元数据含 ObjectName 和重载签名',
  (await dr.innerText()).includes('demo:type=UserService') &&
    (await dr.innerText()).replaceAll('java.lang.', '').includes('addUser(String name, int age)'),
)
await p.screenshot({ path: dir + 'n2.png' })
ok('一次只开一个抽屉', (await dr.count()) === 1)
await p.goto(BASE + '#/mbeans?name=' + encodeURIComponent('java.lang:type=Runtime'))
await p.locator('[data-attr="VmName"]').waitFor()
ok('不支持通知时禁用', await btn.isDisabled())
ok('控制台无错误', !logs.length, logs[0])
await finish(b)
