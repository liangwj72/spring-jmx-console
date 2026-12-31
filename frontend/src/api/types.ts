/** MBean 的值。text 是一行摘要，总是存在；没有下级内容表示后端没有继续展开 */
export type Value =
  | { kind: 'null'; text: string }
  /** length 只在 text 被截断时存在，表示完整长度 */
  | { kind: 'simple'; type: string; text: string; length?: number }
  /** 不展开字段的对象，text 是 toString() */
  | { kind: 'object'; type: string; text: string }
  | { kind: 'error'; text: string }
  | { kind: 'list'; type: string; text: string; size: number; items?: Value[] }
  | { kind: 'bean'; type: string; text: string; fields?: [string, Value][]; /** 上级中已出现过同一个对象，不再展开 */ cycle?: boolean }
  | { kind: 'map'; type: string; text: string; size: number; entries?: [Value, Value][] }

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

export interface Session {
  application: string
  host: string
  pid: number
  readOnly: boolean
  /** 主项目是否设置了 spring.jmx.enabled=true */
  springJmxEnabled: boolean
}

export interface Api {
  session(): Promise<Session>
  listMBeans(): Promise<MBeanSummary[]>
  getMBean(name: string): Promise<MBeanDetail>
  /** 所有可读属性的摘要，文本最多 200 个字符 */
  readAttributes(name: string): Promise<Record<string, Value>>
  /** 某个属性的完整值。和操作返回值的限制相同：最多 10 层，每个集合最多 5000 项 */
  readValue(name: string, attribute: string): Promise<Value>
  setAttribute(name: string, attribute: string, input: Input): Promise<void>
  /** signature 是参数类型列表，用于区分重载 */
  invoke(name: string, operation: string, signature: string[], args: Input[]): Promise<InvokeResult>
  /** 返回订阅 id */
  subscribe(name: string): Promise<string>
  /** 读取编号大于 after 的通知，按编号升序 */
  pollNotifications(subscription: string, after: number): Promise<NotificationRecord[]>
  unsubscribe(subscription: string): Promise<void>
}

/** 摘要中文本的最大长度 */
export const SUMMARY_LENGTH = 200
