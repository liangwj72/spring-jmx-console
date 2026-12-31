/** 真实后端。接口列表见 docs/功能设计.md 第 6 节 */
import { ApiError, type Api } from './types'

type Query = Record<string, string | number | string[]>

async function send(method: string, path: string, query: Query = {}, body?: unknown): Promise<Response> {
  const search = new URLSearchParams()
  for (const [name, value] of Object.entries(query)) {
    for (const v of Array.isArray(value) ? value : [value]) search.append(name, String(v))
  }
  let response: Response
  try {
    response = await fetch(`api/${path}${search.size ? `?${search}` : ''}`, {
      method,
      // 后端只接受 JSON，没有请求体时也要写明，防止跨站请求
      headers: method === 'GET' ? {} : { 'Content-Type': 'application/json' },
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch {
    throw new ApiError('NETWORK', '无法连接控制台，主项目可能已停止或正在重启')
  }
  if (response.ok) return response
  const error = await response.json().catch(() => null)
  throw new ApiError(error?.code ?? 'UNKNOWN', error?.message ?? `请求失败，状态码 ${response.status}`, error?.retryAfter)
}

const get = async (path: string, query?: Query) => (await send('GET', path, query)).json()
const post = async (path: string, body?: unknown) => {
  const response = await send('POST', path, {}, body)
  return response.status === 204 ? undefined : response.json()
}
const subscriptions = 'notifications/subscriptions'

export const httpApi: Api = {
  login: (username, password) => post('login', { username, password }),
  logout: () => post('logout'),
  session: () => get('session'),

  listMBeans: () => get('mbeans'),
  getMBean: (name) => get('mbeans/detail', { name }),
  readAttributes: (name) => get('mbeans/attributes', { name }),
  readValue: (name, attr) => get('mbeans/value', { name, attr }),
  async setAttribute(name, attr, value) {
    await send('PUT', 'mbeans/attributes', {}, { name, attr, value })
  },
  invoke: (name, operation, signature, args) => post('mbeans/invoke', { name, operation, signature, args }),
  subscribe: (name) => post(subscriptions, { name }),
  pollNotifications: (id, after) => get(`${subscriptions}/${id}`, { after }),
  async unsubscribe(id) {
    await send('DELETE', `${subscriptions}/${id}`)
  },

  summary: () => get('summary'),
  metrics: (range, series) => get('metrics', { range, series }),
  memory: () => get('memory'),
  threads: () => get('threads'),
  async thread(id) {
    try {
      return await get(`threads/${id}`)
    } catch (e) {
      if (e instanceof ApiError && e.code === 'THREAD_NOT_FOUND') return null
      throw e
    }
  },
  deadlocks: () => get('threads/deadlocks'),
  threadDump: async () => (await send('GET', 'threads/dump')).text(),

  requests: (after) => get('requests', { after }),
  async clearRequests() {
    await send('DELETE', 'requests')
  },
}
