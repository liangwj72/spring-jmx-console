import { ref } from 'vue'
import { ApiError, type Api } from './types'
import { httpApi } from './http'

// 用 --mode mock 启动时使用模拟后端。这个判断在构建时就能确定，所以模拟后端不会打包进 jar
const backend: Api = import.meta.env.MODE === 'mock' ? (await import('./mock')).mockApi : httpApi

/** 使用中登录过期，需要重新登录 */
export const loginRequired = ref(false)
let logins = 0
let waiting: (() => void)[] = []

/** 重新登录后调用，继续执行等待中的请求 */
export function loginDone() {
  logins++
  loginRequired.value = false
  for (const resume of waiting.splice(0)) resume()
}

/** 登录过期时请求没有被执行，所以等重新登录后再发一次是安全的 */
async function call(run: (...args: unknown[]) => Promise<unknown>, args: unknown[]) {
  for (;;) {
    if (loginRequired.value) await new Promise<void>((resolve) => waiting.push(resolve))
    const before = logins
    try {
      return await run(...args)
    } catch (e) {
      if (!(e instanceof ApiError) || e.code !== 'UNAUTHORIZED') throw e
      // 重新登录之前发出的请求，可能在登录之后才返回，这时直接重试
      if (before === logins) loginRequired.value = true
    }
  }
}

/** session 不等待登录：打开页面时用它判断是否已登录 */
const DIRECT = ['session', 'login', 'logout']
export const api = Object.fromEntries(
  Object.entries(backend).map(([name, run]) => [name, DIRECT.includes(name) ? run : (...args: unknown[]) => call(run, args)]),
) as unknown as Api
