/**
 * 模拟后端：数据是活的，执行操作会真正改变属性。
 * demo 开头的 MBean 与演示项目 demo/src/main/java/demo/mbean 中的相同，两边运行同样的浏览器测试，修改时要一起改
 */
import {
  SUMMARY_LENGTH,
  type AttributeInfo,
  type Editor,
  type Input,
  type MBeanDetail,
  type NotificationRecord,
  type OperationInfo,
  type ParameterInfo,
  type Session,
  type Value,
} from './types'
import { jvm, jvmApi } from './mock-jvm'
import { MOCK_USER, withLogin } from './mock-login'
import { clearRequests, readRequests } from './mock-requests'

// ---------- 模拟的 Java 对象 ----------

class Bean {
  constructor(
    public type: string,
    public fields: Record<string, unknown>,
  ) {}
}
class Simple {
  constructor(
    public type: string,
    public text: string,
  ) {}
}
class Opaque {
  constructor(
    public type: string,
    public text: string,
  ) {}
}
class Failure {
  constructor(public message: string) {}
}

const int = (n: number | string) => new Simple('int', String(n))
const long = (n: number | string) => new Simple('long', String(n))
const user = (name: string, age: number, friend: Bean | null = null) => new Bean('User', { name, age: int(age), friend })

/** 内容要能完整复制出去检查，所以限制比较宽 */
const MAX_ITEMS = 5000
const MAX_DEPTH = 10

// ---------- 把对象转换成接口返回的 Value ----------

const isComposite = (v: unknown) => v instanceof Bean || v instanceof Map || Array.isArray(v)

/** 嵌套在摘要里的值，只写类名或数量，不再深入 */
function brief(v: unknown): string {
  if (v === null || v === undefined) return 'null'
  if (v instanceof Bean) return `${v.type} {…}`
  if (Array.isArray(v)) return `[${v.length} 项]`
  if (v instanceof Map) return `{${v.size} 项}`
  if (v instanceof Failure) return '读取失败'
  return typeof v === 'object' ? (v as Simple).text : String(v)
}

function toValue(v: unknown, depth: number, parents: unknown[] = []): Value {
  const child = (x: unknown) => toValue(x, depth - 1, [...parents, v])
  if (v === null || v === undefined) return { kind: 'null', text: 'null' }
  if (v instanceof Failure) return { kind: 'error', text: v.message }
  if (v instanceof Simple) return { kind: 'simple', type: v.type, text: v.text }
  if (v instanceof Opaque) return { kind: 'object', type: v.type, text: v.text }
  if (Array.isArray(v)) {
    const more = v.length > 3 ? ', …' : ''
    const elementType = v[0] instanceof Bean ? ` ${v[0].type}` : ''
    const preview = v.length && !isComposite(v[0]) ? `：${v.slice(0, 3).map(brief).join(', ')}${more}` : ''
    const value: Value = { kind: 'list', type: 'List', text: `列表 · ${v.length} 项${elementType}${preview}`, size: v.length }
    if (depth > 0) {
      value.items = v.slice(0, MAX_ITEMS).map(child)
    }
    return value
  }
  if (v instanceof Map) {
    const value: Value = { kind: 'map', type: 'Map', text: `Map · ${v.size} 项`, size: v.size }
    if (depth > 0) {
      value.entries = [...v].slice(0, MAX_ITEMS).map(([k, x]) => [toValue(k, 0), child(x)])
    }
    return value
  }
  if (v instanceof Bean) {
    const fields = Object.entries(v.fields)
    const text = `${v.type} {${fields.map(([k, x]) => `${k}=${brief(x)}`).join(', ')}}`
    if (parents.includes(v)) return { kind: 'bean', type: v.type, text, cycle: true }
    return { kind: 'bean', type: v.type, text, fields: depth > 0 ? fields.map(([k, x]) => [k, child(x)]) : undefined }
  }
  return { kind: 'simple', type: typeof v === 'boolean' ? 'boolean' : 'String', text: String(v) }
}

/** 属性列表只返回长文本的开头，避免每次刷新都传输全文 */
function shorten(v: Value): Value {
  if (v.kind !== 'simple' || v.text.length <= SUMMARY_LENGTH) return v
  return { ...v, text: v.text.slice(0, SUMMARY_LENGTH) + '…', length: v.text.length }
}

// ---------- 类型和输入控件 ----------

const RANGES: Record<string, [bigint, bigint]> = {
  int: [-(2n ** 31n), 2n ** 31n - 1n],
  long: [-(2n ** 63n), 2n ** 63n - 1n],
}
const ENUMS: Record<string, string[]> = { Level: ['LOW', 'NORMAL', 'HIGH'] }

function editorOf(type: string): Editor | undefined {
  if (type === 'boolean') return { kind: 'boolean', type, nullable: false }
  if (type in RANGES || type === 'double') return { kind: 'number', type, nullable: false }
  if (type === 'String') return { kind: 'text', type, nullable: true }
  if (type === 'Date') return { kind: 'datetime', type, nullable: true }
  if (ENUMS[type]) return { kind: 'enum', type, nullable: true, options: ENUMS[type] }
  const element = type.match(/^(.+)\[\]$/)?.[1] ?? type.match(/^List<(.+)>$/)?.[1]
  const elementEditor = element && editorOf(element)
  if (elementEditor && elementEditor.kind !== 'list') return { kind: 'list', type, nullable: true, element: elementEditor }
  return undefined
}

function reasonOf(type: string): string {
  if (type === 'List') return '元素类型未知，写错类型会导致业务代码出错，因此不能在页面上编辑'
  if (type.startsWith('Map')) return 'Map 只能查看，不能在页面上编辑'
  return `${type} 是复杂对象，不能在页面上编辑`
}

function parse(input: Input, editor: Editor): unknown {
  if (input === null) {
    if (!editor.nullable) throw new Error(`${editor.type} 不能是 null`)
    return null
  }
  if (editor.kind === 'list') return (input as Input[]).map((x) => parse(x, editor.element))
  const text = input as string
  if (editor.kind === 'number') {
    if (editor.type === 'double') {
      if (text.trim() === '' || Number.isNaN(Number(text))) throw new Error(`“${text}” 不是有效的 double`)
      return new Simple('double', text)
    }
    if (!/^[+-]?\d+$/.test(text)) throw new Error(`“${text}” 不是有效的 ${editor.type}`)
    const [min, max] = RANGES[editor.type]
    const n = BigInt(text)
    if (n < min || n > max) throw new Error(`${text} 超出 ${editor.type} 的范围`)
    return new Simple(editor.type, String(n))
  }
  if (editor.kind === 'boolean') return text === 'true'
  if (editor.kind === 'text') return text
  return new Simple(editor.type, text)
}

// ---------- 模拟的 MBean ----------

interface MockBean {
  detail: MBeanDetail
  builtin: boolean
  values: Record<string, () => unknown>
  setters: Record<string, (v: unknown) => void>
  handlers: ((...args: any[]) => unknown)[]
}

const beans = new Map<string, MockBean>()

function define(name: string, className: string, description: string, builtin = false) {
  const bean: MockBean = {
    detail: { name, className, description, attributes: [], operations: [], notifications: [], descriptor: { name } },
    builtin,
    values: {},
    setters: {},
    handlers: [],
  }
  beans.set(name, bean)
  const builder = {
    attr(attr: string, type: string, desc: string, get: (() => unknown) | null, set?: (v: any) => void) {
      const info: AttributeInfo = { name: attr, type, description: desc, readable: !!get, writable: !!set, descriptor: { getMethod: `get${attr}`, ...(set && { setMethod: `set${attr}` }) } }
      if (set) {
        info.editor = editorOf(type)
        if (!info.editor) info.notEditableReason = reasonOf(type)
        bean.setters[attr] = set
      }
      if (get) bean.values[attr] = get
      bean.detail.attributes.push(info)
      return builder
    },
    notifies(type: string, desc: string) {
      bean.detail.notifications.push({ types: [type], description: desc })
      return builder
    },
    /** 参数写成 "名字:类型:说明" */
    op(op: string, returnType: string, desc: string, params: string[], run: (...args: any[]) => unknown) {
      const parameters: ParameterInfo[] = params.map((p) => {
        const [n, type, d = ''] = p.split(':')
        return { name: n, type, description: d, editor: editorOf(type) }
      })
      const info: OperationInfo = { name: op, description: desc, returnType, parameters, impact: 'UNKNOWN', descriptor: { role: 'operation' } }
      bean.detail.operations.push(info)
      bean.handlers.push(run)
      return builder
    },
  }
  return builder
}

// ---------- 通知 ----------

const subscriptions = new Map<string, { name: string; records: NotificationRecord[] }>()
let recordId = 0
let sequence = 0
function notify(name: string, type: string, message: string, userData?: unknown) {
  sequence++
  for (const sub of subscriptions.values()) {
    if (sub.name !== name) continue
    sub.records.push({
      id: ++recordId,
      sequence: String(sequence),
      time: Date.now(),
      type,
      message,
      source: name,
      userData: userData === undefined ? undefined : toValue(userData, MAX_DEPTH),
    })
    if (sub.records.length > 200) sub.records.shift()
  }
}

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))
const now = () => {
  const d = new Date()
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

const lisi = user('李四', 9)
const wangwu = user('王五', 7, lisi)
lisi.fields.friend = wangwu // 循环引用
const s = {
  users: [lisi, wangwu] as Bean[],
  maxAge: int(60) as unknown,
  title: '用户服务' as unknown,
  enabled: true as unknown,
  level: new Simple('Level', 'LOW') as unknown,
  resetAt: new Simple('Date', '2026-12-31T08:00:00') as unknown,
  ports: [int(8080), int(8081)] as unknown,
  tags: ['内部', '测试'] as unknown,
  ids: [long(1), long(2)] as unknown,
  scores: new Map<string, unknown>([['语文', int(90)], ['数学', int(100)]]),
}
const team = new Bean('Team', { name: '研发', members: Array.from({ length: 80 }, (_, i) => user(`成员${i + 1}`, 20 + (i % 30))) })
const removeUser = (name: string) => {
  const before = s.users.length
  s.users = s.users.filter((u) => u.fields.name !== name)
  return s.users.length < before
}

define('demo:type=UserService', 'demo.mbean.UserService', '用户服务，包含各种类型的属性')
  .notifies('demo.user.added', '用 addUser(String, int) 添加用户后发出')
  .attr('UserCount', 'int', '用户数量', () => int(s.users.length))
  .attr('Users', 'List', '所有用户', () => s.users)
  .attr('MaxAge', 'int', '最大年龄', () => s.maxAge, (v) => (s.maxAge = v))
  .attr('Title', 'String', '标题', () => s.title, (v) => (s.title = v))
  .attr('Enabled', 'boolean', '是否启用', () => s.enabled, (v) => (s.enabled = v))
  .attr('Level', 'Level', '级别', () => s.level, (v) => (s.level = v))
  .attr('ResetAt', 'Date', '上次重置时间', () => s.resetAt, (v) => (s.resetAt = v))
  .attr('Ports', 'int[]', '端口，数组', () => s.ports, (v) => (s.ports = v))
  .attr('Tags', 'String[]', '标签，数组', () => s.tags, (v) => (s.tags = v))
  .attr('Ids', 'List', 'Spring 暴露的 List<Long>，元素类型未知', () => s.ids, (v) => (s.ids = v))
  .attr('Admin', 'User', '管理员', () => s.users[0] ?? null, () => {})
  .attr('Scores', 'Map', '成绩', () => s.scores, () => {})
  .attr('UsersByCity', 'Map', '值是 bean 的 Map', () => new Map([['北京', lisi], ['上海', wangwu]]))
  .attr('History', 'List<String>', '250 条记录', () => Array.from({ length: 250 }, (_, i) => `记录 ${i + 1}`))
  .attr('TotalBytes', 'long', '超过 JavaScript 安全整数的 long', () => long('9007199254740993'))
  .attr('Timeout', 'Duration', '只能显示 toString() 的对象', () => new Opaque('java.time.Duration', 'PT3S'))
  .attr('Notes', 'String', '很长的文本', () => '这是一段很长的说明文字，用来查看单元格放不下时的显示效果。'.repeat(12) + '\n第二行：<b>不会当作 HTML</b>')
  .attr('LongLog', 'String', '3000 行的文本', () => Array.from({ length: 3000 }, (_, i) => `${i + 1}  INFO  处理第 ${i + 1} 条数据`).join('\n'))
  .attr('LongLine', 'String', '没有换行的超长文本', () => 'abcdefghij'.repeat(2000))
  .attr('Team', 'Team', '包含 80 个用户的对象，JSON 很长', () => team)
  .attr('Members', 'List', '80 个用户的列表', () => team.fields.members)
  .attr('LongItems', 'List<String>', '每一项都很长的列表', () => ['短的一项', '很长的一项。'.repeat(200)])
  .attr('Remark', 'String', '空字符串', () => '')
  .attr('LastError', 'String', '值为 null', () => null)
  .attr('Blacklist', 'List', '空列表', () => [])
  .attr('Broken', 'long', 'getter 抛出异常', () => new Failure('java.lang.IllegalStateException: 数据库连接已关闭'))
  .attr('Password', 'String', '只写属性', null, () => {})
  .op('addUser', 'boolean', '添加用户', ['name:String:姓名', 'age:int:年龄'], (name: string | null, age: Simple) => {
    const added = user(name ?? 'null', Number(age.text))
    s.users = [...s.users, added]
    notify('demo:type=UserService', 'demo.user.added', `添加了用户 ${name}`, added)
    return true
  })
  .op('addUser', 'boolean', '添加用户，年龄默认为 18', ['name:String:姓名'], (name: string | null) => {
    s.users = [...s.users, user(name ?? 'null', 18)]
    return true
  })
  .op('removeUser', 'boolean', '按姓名删除用户，返回是否找到', ['name:String:姓名'], removeUser)
  .op('findUsers', 'List', '查询年龄不小于指定值的用户', ['minAge:int:最小年龄', 'level:Level:级别'], (min: Simple) =>
    s.users.filter((u) => Number((u.fields.age as Simple).text) >= Number(min.text)),
  )
  .op('findAdmin', 'User', '返回一个对象', [], () => s.users[0] ?? null)
  .op('exportOrders', 'List', '返回很长的列表，超过 5000 条时会被截断', ['count:int:数量'], (count: Simple) =>
    Array.from({ length: Math.min(Number(count.text), 20000) }, (_, i) =>
      new Bean('Order', {
        id: long(String(9007199254740993n + BigInt(i))),
        user: user(`用户${i + 1}`, 20 + (i % 40)),
        items: [new Bean('Item', { name: '商品 A', count: int(1) }), new Bean('Item', { name: '商品 B', count: int(2) })],
      }),
    ),
  )
  .op('exportJson', 'String', '返回内容是 JSON 的字符串', [], () => '{"id":9007199254740993,"names":["李四","a,b:{c}"],"empty":[],"nested":{"price":1.10}}')
  .op('importAsync', 'void', '异步导入：立即返回，1 秒后才生效', ['count:int:数量'], (count: Simple) => {
    setTimeout(() => {
      s.users = [...s.users, ...Array.from({ length: Math.min(Number(count.text), 500) }, (_, i) => user(`导入${i + 1}`, 20))]
    }, 1000)
  })
  .op('replaceTags', 'void', '参数是列表', ['tags:String[]:标签'], (v) => {
    s.tags = v
  })
  .op('reset', 'void', '清空用户并记录时间', [], () => {
    s.users = []
    s.resetAt = new Simple('Date', now())
  })
  .op('slow', 'String', '3 秒后返回', [], async () => {
    await sleep(3000)
    return '完成'
  })
  .op('fail', 'void', '总是抛出异常', [], () => {
    throw new Error('java.lang.IllegalArgumentException: 演示用的异常')
  })
  .op('saveUsers', 'void', '参数类型无法输入', ['users:List:用户列表'], () => {})
  .op('updateUser', 'boolean', '参数是对象', ['id:int:编号', 'user:User:用户'], () => true)

const settings = { names: ['北京', '上海'] as unknown, level: new Simple('Level', 'NORMAL') as unknown, ratio: new Simple('double', '0.5') as unknown }
define('demo:type=Settings', 'demo.mbean.Settings', '')
  .attr('Names', 'String[]', '', () => settings.names, (v) => (settings.names = v))
  .attr('Level', 'Level', '', () => settings.level, (v) => (settings.level = v))
  .attr('Ratio', 'double', '', () => settings.ratio, (v) => (settings.ratio = v))
  .attr('Limits', 'Map', '', () => new Map([['max', int(5)]]), () => {})

const cache = { size: 128, hits: 1024 }
const manager = define('demo:type=CacheManager,name=main', 'demo.mbean.CacheManager', '有 30 多个操作的 MBean')
  .attr('Size', 'int', '缓存数量', () => int(cache.size))
  .attr('Hits', 'long', '命中次数，每次读取都会变化', () => long((cache.hits += 7)))
  .op('clearAll', 'void', '清空缓存', [], () => {
    cache.size = 0
  })
for (let i = 1; i <= 32; i++) {
  manager.op(`warmUpRegion${i}`, 'int', `预热分区 ${i}`, ['size:int:数量'], (n: Simple) => int((cache.size += Number(n.text))))
}

define('demo:type=ThreadDemo', 'demo.mbean.ThreadDemo', '制造死锁和 CPU 占用，用来查看线程页面')
  .op('monitorDeadlock', 'void', '用 synchronized 制造一组死锁，重启后才能恢复', [], () => {})
  .op('lockDeadlock', 'void', '用 ReentrantLock 制造一组死锁，重启后才能恢复', [], () => {})
  .op('burnCpu', 'void', '启动一个占满一个核心的线程', ['seconds:int:持续的秒数，最多 60'], () => {})

const usage = (used: number, max = 6442450944) =>
  new Bean('MemoryUsage', { init: long(402653184), used: long(used), committed: long(83886080), max: long(max) })
define('java.lang:type=Memory', 'sun.management.MemoryImpl', 'JVM 内存', true)
  .attr('HeapMemoryUsage', 'CompositeData', '堆内存', () => usage(jvm.heapUsed()))
  .attr('NonHeapMemoryUsage', 'CompositeData', '非堆内存', () => usage(52751568, -1))
  .attr('ObjectPendingFinalizationCount', 'int', '待终结对象数', () => int(0))
  .attr('Verbose', 'boolean', '是否输出 GC 日志', () => false, () => {})
  .op('gc', 'void', '执行垃圾回收', [], () => {
    jvm.gc()
  })
define('java.lang:type=Runtime', 'sun.management.RuntimeImpl', '运行时信息，没有操作', true)
  .attr('VmName', 'String', '虚拟机', () => 'OpenJDK 64-Bit Server VM')
  .attr('Uptime', 'long', '运行时长，毫秒', () => long(Math.round(performance.now())))
  .attr('InputArguments', 'String[]', 'VM 参数', () => ['-Xmx512m', '-Ddb.password=******'])
  .attr('BootClassPath', 'String', '引导类路径', () => new Failure('java.lang.UnsupportedOperationException: Boot class path mechanism is not supported'))
define('java.lang:type=ClassLoading', 'sun.management.ClassLoadingImpl', '类加载', true)
  .attr('LoadedClassCount', 'int', '已加载的类', () => int(jvm.classes()))
  .attr('Verbose', 'boolean', '是否输出类加载日志', () => jvm.verbose, (v) => (jvm.verbose = v))
define('java.lang:type=MemoryPool,name=Metaspace', 'sun.management.MemoryPoolImpl', '元空间', true).attr('Usage', 'CompositeData', '使用量', () => usage(37448368, -1))
define('java.lang:type=MemoryPool,name=G1 Eden Space', 'sun.management.MemoryPoolImpl', '新生代', true).attr('Usage', 'CompositeData', '使用量', () => usage(4194304, -1))
define('java.nio:type=BufferPool,name=direct', 'sun.management.ManagementFactoryHelper$1', '直接内存', true).attr('Count', 'long', '缓冲区数量', () => long(3))

// ---------- 接口 ----------

export const mockSession: Session = {
  user: MOCK_USER,
  application: 'demo-web-app',
  host: 'demo-7c9f-x2x8k',
  pid: 1,
  readOnly: false,
  springJmxEnabled: true,
  requestLogUnavailable: null,
}

function find(name: string): MockBean {
  const bean = beans.get(name)
  if (!bean || (!bean.builtin && !mockSession.springJmxEnabled)) throw new Error(`MBean 不存在：${name}`)
  return bean
}
const checkWritable = () => {
  if (mockSession.readOnly) throw new Error('当前是只读模式')
}

export const mockApi = withLogin({
  ...jvmApi,
  async requests(after) {
    await sleep(60)
    return readRequests(after)
  },
  async clearRequests() {
    await sleep(60)
    checkWritable()
    clearRequests()
  },
  async session() {
    return { ...mockSession }
  },
  async listMBeans() {
    await sleep(100)
    return [...beans.values()]
      .filter((b) => b.builtin || mockSession.springJmxEnabled)
      .map(({ detail, builtin }) => ({
        name: detail.name,
        className: detail.className,
        description: detail.description,
        attributeCount: detail.attributes.length,
        operationCount: detail.operations.length,
        builtin,
      }))
  },
  async getMBean(name) {
    await sleep(80)
    return structuredClone(find(name).detail)
  },
  async readAttributes(name) {
    await sleep(80)
    return Object.fromEntries(Object.entries(find(name).values).map(([k, get]) => [k, shorten(toValue(get(), 0))]))
  },
  async readValue(name, attribute) {
    await sleep(60)
    return toValue(find(name).values[attribute](), MAX_DEPTH)
  },
  async setAttribute(name, attribute, input) {
    await sleep(150)
    checkWritable()
    const bean = find(name)
    const editor = bean.detail.attributes.find((a) => a.name === attribute)?.editor
    if (!editor) throw new Error(`属性 ${attribute} 不能编辑`)
    bean.setters[attribute](parse(input, editor))
  },
  async invoke(name, operation, signature, args) {
    checkWritable()
    const bean = find(name)
    const i = bean.detail.operations.findIndex(
      (o) => o.name === operation && o.parameters.map((p) => p.type).join() === signature.join(),
    )
    if (i < 0) throw new Error(`操作不存在：${operation}(${signature.join(', ')})`)
    const info = bean.detail.operations[i]
    const values = info.parameters.map((p, k) => {
      try {
        return parse(args[k], p.editor!)
      } catch (e) {
        throw new Error(`参数 ${p.name}：${(e as Error).message}`)
      }
    })
    const start = performance.now()
    await sleep(60)
    const result = await bean.handlers[i](...values)
    return {
      durationMs: Math.round(performance.now() - start),
      value: info.returnType === 'void' ? undefined : toValue(result, MAX_DEPTH),
    }
  },
  async subscribe(name) {
    find(name)
    const id = crypto.randomUUID()
    subscriptions.set(id, { name, records: [] })
    return id
  },
  async pollNotifications(subscription, after) {
    const sub = subscriptions.get(subscription)
    if (!sub) throw new Error('订阅不存在或已过期')
    return structuredClone(sub.records.filter((r) => r.id > after))
  },
  async unsubscribe(subscription) {
    subscriptions.delete(subscription)
  },
})
