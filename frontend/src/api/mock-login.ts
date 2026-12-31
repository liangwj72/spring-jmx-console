/** 模拟的登录会话。真实后端用 HttpOnly 的 Cookie，这里存在 localStorage 中，刷新页面后仍然有效 */
import { ApiError, type Api } from './types'

export const MOCK_USER = 'admin'
export const MOCK_PASSWORD = 'admin'
const KEY = 'jmx-console.mock-login'
const IDLE = 30 * 60_000
const LONGEST = 12 * 3600_000
const MAX_FAILURES = 5
const LOCK = 30_000

let failures = 0
let lockedUntil = 0
const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))

/** 仅用于演示：让登录立即过期 */
export const expireLogin = () => localStorage.removeItem(KEY)

function check() {
  const saved = JSON.parse(localStorage.getItem(KEY) ?? 'null') as { loginAt: number; lastAccess: number } | null
  const now = Date.now()
  if (!saved || now - saved.lastAccess > IDLE || now - saved.loginAt > LONGEST) {
    expireLogin()
    throw new ApiError('UNAUTHORIZED', '没有登录或登录已过期')
  }
  localStorage.setItem(KEY, JSON.stringify({ ...saved, lastAccess: now }))
}

const loginApi: Pick<Api, 'login' | 'logout'> = {
  async login(username, password) {
    await sleep(150)
    const now = Date.now()
    if (now < lockedUntil) throw new ApiError('TOO_MANY_ATTEMPTS', '登录失败次数太多', Math.ceil((lockedUntil - now) / 1000))
    if (username !== MOCK_USER || password !== MOCK_PASSWORD) {
      if (++failures >= MAX_FAILURES) {
        failures = 0
        lockedUntil = now + LOCK
        throw new ApiError('TOO_MANY_ATTEMPTS', '登录失败次数太多', LOCK / 1000)
      }
      throw new ApiError('LOGIN_FAILED', '账号或密码错误')
    }
    failures = 0
    localStorage.setItem(KEY, JSON.stringify({ loginAt: now, lastAccess: now }))
  },
  async logout() {
    expireLogin()
  },
}

/** 除登录和退出外，每个接口都先检查是否已登录 */
export function withLogin(handlers: Omit<Api, 'login' | 'logout'>): Api {
  const guarded = Object.fromEntries(
    Object.entries(handlers).map(([name, run]) => [
      name,
      async (...args: unknown[]) => {
        check()
        return (run as (...args: unknown[]) => unknown)(...args)
      },
    ]),
  )
  return { ...guarded, ...loginApi } as Api
}
