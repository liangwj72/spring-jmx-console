/** 模拟的接口记录：打开页面时先生成 1000 条，之后陆续增加 */
import type { RequestLog, RequestRecord } from './types'

const MAX_SIZE = 1000
const EVERY = 1500
const APIS: { method: string; path: () => string; params?: () => [string, string][]; ms: number; status?: number }[] = [
  { method: 'GET', path: () => '/api/orders', params: () => [['page', String(1 + Math.floor(Math.random() * 9))], ['size', '20']], ms: 12 },
  { method: 'GET', path: () => `/api/users/${100 + Math.floor(Math.random() * 50)}`, ms: 4 },
  { method: 'GET', path: () => '/actuator/health', ms: 2 },
  { method: 'GET', path: () => '/static/app.js', ms: 1 },
  { method: 'POST', path: () => '/api/orders', ms: 60 },
  { method: 'PUT', path: () => '/api/users/101', ms: 30 },
  { method: 'GET', path: () => '/api/users/9999', ms: 5, status: 404 },
  { method: 'GET', path: () => '/api/search', params: () => [['q', '无线 键盘'], ['tag', '办公'], ['tag', '<b>新品</b>']], ms: 140 },
]

let records: RequestRecord[] = []
let nextId = 1
let generatedAt = Date.now() - MAX_SIZE * EVERY

function add(time: number, method: string, path: string, params: [string, string][], status: number, durationMs: number) {
  records.push({ id: nextId++, time, method, path, params, status, durationMs })
  if (records.length > MAX_SIZE) records.shift()
}
function catchUp() {
  while (generatedAt + EVERY <= Date.now()) {
    generatedAt += EVERY
    // 固定出现的慢请求和失败的请求
    if (nextId % 150 === 0) {
      add(generatedAt, 'GET', '/api/report', [['from', '2026-01-01'], ['token', '******']], 200, 5200 + (nextId % 7) * 300)
    } else if (nextId % 97 === 0) {
      add(generatedAt, 'POST', '/api/orders', [], 500, 1830)
    } else {
      const x = APIS[Math.floor(Math.random() * APIS.length)]
      add(generatedAt, x.method, x.path(), x.params?.() ?? [], x.status ?? 200, Math.round(x.ms * (0.5 + 2 * Math.random() ** 3)))
    }
  }
}

export function readRequests(after: number): RequestLog {
  catchUp()
  return { maxSize: MAX_SIZE, firstId: records[0]?.id ?? nextId, records: structuredClone(records.filter((r) => r.id > after)) }
}
export function clearRequests() {
  catchUp()
  records = []
}
