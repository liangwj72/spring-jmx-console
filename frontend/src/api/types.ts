/**
 * MBean 的值。text 是一行摘要，总是存在；没有下级内容表示后端没有继续展开。
 * omitted 是没有完整展开的原因，例如超过大小上限；因层级太深而没有展开时没有这个字段
 */
export type Value =
  | { kind: 'null'; text: string }
  /** length 只在 text 被截断时存在，表示完整长度 */
  | { kind: 'simple'; type: string; text: string; length?: number }
  /** 不展开字段的对象，text 是 toString() */
  | { kind: 'object'; type: string; text: string }
  | { kind: 'error'; text: string }
  | { kind: 'list'; type: string; text: string; size: number; items?: Value[]; omitted?: string }
  | { kind: 'bean'; type: string; text: string; fields?: [string, Value][]; /** 上级中已出现过同一个对象，不再展开 */ cycle?: boolean; omitted?: string }
  | { kind: 'map'; type: string; text: string; size: number; entries?: [Value, Value][]; omitted?: string }

/** 输入控件，由后端根据类型给出 */
export type Editor =
  | { kind: 'text' | 'number' | 'boolean' | 'datetime'; type: string; nullable: boolean }
  | { kind: 'enum'; type: string; nullable: boolean; options: string[] }
  | { kind: 'list'; type: string; nullable: boolean; element: Editor }

/** 提交的值：统一用字符串，由后端转换成目标类型，避免丢失精度 */
export type Input = string | null | Input[]

export interface MBeanSummary {
  name: string
  className: string
  attributeCount: number
  operationCount: number
  description: string
  /** JVM、Tomcat 等自带的 MBean，默认折叠 */
  builtin: boolean
}

export interface AttributeInfo {
  name: string
  /** 完整类名，数组写成 java.lang.String[]。显示时用 shortType 去掉包名 */
  type: string
  description: string
  readable: boolean
  writable: boolean
  editor?: Editor
  descriptor: Record<string, string>
  /** 可写但不能编辑的原因 */
  notEditableReason?: string
}

export interface ParameterInfo {
  name: string
  type: string
  description: string
  editor?: Editor
}

export interface OperationInfo {
  name: string
  description: string
  returnType: string
  parameters: ParameterInfo[]
  impact: 'ACTION' | 'INFO' | 'ACTION_INFO' | 'UNKNOWN'
  descriptor: Record<string, string>
}

export interface NotificationInfo {
  types: string[]
  description: string
}

export interface NotificationRecord {
  /** 后端分配的递增编号，用于增量读取 */
  id: number
  /** MBean 自己给出的序号，不保证递增 */
  sequence: string
  /** 毫秒时间戳 */
  time: number
  type: string
  message: string
  source: string
  userData?: Value
}

export interface MBeanDetail {
  name: string
  className: string
  description: string
  attributes: AttributeInfo[]
  operations: OperationInfo[]
  /** 为空表示不支持订阅通知 */
  notifications: NotificationInfo[]
  descriptor: Record<string, string>
}

export interface InvokeResult {
  durationMs: number
  /** 返回类型是 void 时没有 */
  value?: Value
}

// ---------- JVM 状态 ----------
// 字节数和毫秒数不会超过 JavaScript 的安全整数，直接用数字

export type Range = '10m' | '1h' | '6h' | '24h'

/**
 * 曲线的名字：
 * memory.<id>.used、memory.<id>.committed（id 见 MemoryArea）、cpu.process、cpu.system（0 到 1）、
 * threads.live、threads.daemon、classes.loaded、gc.<名称>.count
 */
export interface Metrics {
  /** 后端的当前时间，图表的右边界 */
  now: number
  /** 采样间隔，毫秒。相邻两点相差明显更大时，说明中间没有采样 */
  interval: number
  times: number[]
  /** 与 times 一一对应，null 表示当时没有取到 */
  series: Record<string, (number | null)[]>
}

/** 可能取不到的数值为 null */
export interface Summary {
  runtime: {
    vm: string
    vendor: string
    javaVersion: string
    /** 进程名，格式一般是 进程号@主机名 */
    name: string
    startTime: number
    uptimeMs: number
    processCpuMs: number | null
    jit: string | null
    jitTimeMs: number | null
  }
  os: {
    name: string
    arch: string
    processors: number
    physicalTotal: number | null
    physicalFree: number | null
    swapTotal: number | null
    swapFree: number | null
    committedVirtual: number | null
  }
  classes: { loaded: number; totalLoaded: number; unloaded: number; verbose: boolean }
  threads: { live: number; peak: number; daemon: number; totalStarted: number }
  pendingFinalization: number
  /** 敏感内容已由后端脱敏 */
  vmArguments: string[]
  classPath: string[]
  libraryPath: string[]
}

export interface MemoryArea {
  /** heap、nonHeap，或 pool:<内存池名称> */
  id: string
  name: string
  kind: 'heap' | 'nonHeap'
  used: number
  committed: number
  /** 没有上限时为 null */
  max: number | null
  /** 使用量阈值，不支持或没有设置时为 null */
  threshold: number | null
  /** 上次 GC 后的已用量，不支持时为 null */
  afterGc: number | null
}

export interface GcInfo {
  name: string
  count: number
  timeMs: number
}

export interface MemoryInfo {
  /** 依次为堆、堆的内存池、非堆、非堆的内存池 */
  areas: MemoryArea[]
  gcs: GcInfo[]
}

export type ThreadState = 'NEW' | 'RUNNABLE' | 'BLOCKED' | 'WAITING' | 'TIMED_WAITING' | 'TERMINATED'

export interface ThreadSummary {
  id: number
  name: string
  state: ThreadState
  daemon: boolean
  /** 累计 CPU 时间，可以有小数；JVM 不支持时为 null */
  cpuMs: number | null
}

export interface ThreadList {
  /** 读取时间，用于计算两次读取之间的 CPU 使用率 */
  time: number
  peak: number
  threads: ThreadSummary[]
}

export interface ThreadDetail extends ThreadSummary {
  time: number
  blockedCount: number
  waitedCount: number
  /** 正在等待的锁。没有持有者时 ownerId 为 null */
  waitingFor: { lock: string; ownerId: number | null; ownerName: string | null } | null
  heldLocks: string[]
  /** 每行一个栈帧，没有堆栈时为空字符串 */
  stack: string
}

/** 一个死锁环：每个线程等待的锁由下一个线程持有，最后一个等待第一个 */
export type Deadlock = { id: number; name: string; lock: string }[]

export interface RequestRecord {
  /** 后端按完成顺序分配的递增编号，用于增量读取 */
  id: number
  /** 请求开始的时间，毫秒时间戳 */
  time: number
  method: string
  path: string
  /** 已解码的查询参数，敏感内容已由后端脱敏。同名参数会出现多次 */
  params: [string, string][]
  /** 参数超过长度上限，只记录了前面一部分 */
  truncated?: boolean
  status: number
  durationMs: number
}

export interface RequestLog {
  maxSize: number
  /** 仍然保留的最小编号，更早的已被清空或挤掉。没有记录时是下一个编号 */
  firstId: number
  /** 按编号升序 */
  records: RequestRecord[]
}

/** 接口返回的错误。其他错误没有特殊处理，直接显示 message */
export class ApiError extends Error {
  constructor(
    /** UNAUTHORIZED 没有登录或已过期；LOGIN_FAILED 账号或密码错误；TOO_MANY_ATTEMPTS 登录失败太多次 */
    public code: string,
    message: string,
    /** 只用于 TOO_MANY_ATTEMPTS：还要等待的秒数 */
    public retryAfter?: number,
  ) {
    super(message)
  }
}

export interface Session {
  user: string
  application: string
  host: string
  pid: number
  readOnly: boolean
  /** 主项目是否设置了 spring.jmx.enabled=true */
  springJmxEnabled: boolean
  /** 接口记录不可用的原因，可用时为 null */
  requestLogUnavailable: string | null
}

export interface Api {
  /** 失败时抛出 ApiError */
  login(username: string, password: string): Promise<void>
  logout(): Promise<void>
  session(): Promise<Session>
  listMBeans(): Promise<MBeanSummary[]>
  getMBean(name: string): Promise<MBeanDetail>
  /** 所有可读属性的摘要，文本最多 200 个字符 */
  readAttributes(name: string): Promise<Record<string, Value>>
  /** 某个属性的完整值。和操作返回值的限制相同：最多 10 层，每个集合最多 5000 项 */
  readValue(name: string, attribute: string): Promise<Value>
  setAttribute(name: string, attribute: string, input: Input): Promise<void>
  /** signature 是参数类型列表，与 ParameterInfo.type 相同，用于区分重载 */
  invoke(name: string, operation: string, signature: string[], args: Input[]): Promise<InvokeResult>
  /** 返回订阅 id */
  subscribe(name: string): Promise<string>
  /** 读取编号大于 after 的通知，按编号升序 */
  pollNotifications(subscription: string, after: number): Promise<NotificationRecord[]>
  unsubscribe(subscription: string): Promise<void>

  summary(): Promise<Summary>
  /** 只返回指定的曲线，避免每次刷新都传输全部指标 */
  metrics(range: Range, series: string[]): Promise<Metrics>
  memory(): Promise<MemoryInfo>
  threads(): Promise<ThreadList>
  /** 线程不存在或已结束时返回 null */
  thread(id: number): Promise<ThreadDetail | null>
  deadlocks(): Promise<Deadlock[]>
  /** 全部线程的堆栈，纯文本 */
  threadDump(): Promise<string>

  /** 读取编号大于 after 的接口记录 */
  requests(after: number): Promise<RequestLog>
  clearRequests(): Promise<void>
}

/** 摘要中文本的最大长度 */
export const SUMMARY_LENGTH = 200
