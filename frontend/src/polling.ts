import { onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import type { Range } from './api/types'
import { messageOf } from './inputs'

function stored<T extends string | number>(key: string, options: readonly T[], fallback: T) {
  const saved = localStorage.getItem(key)
  const value = ref(options.find((o) => String(o) === saved) ?? fallback)
  watch(value, (v) => localStorage.setItem(key, String(v)))
  return value
}

export const RANGES: { value: Range; label: string; ms: number }[] = [
  { value: '10m', label: '10 分钟', ms: 600_000 },
  { value: '1h', label: '1 小时', ms: 3600_000 },
  { value: '6h', label: '6 小时', ms: 6 * 3600_000 },
  { value: '24h', label: '24 小时', ms: 24 * 3600_000 },
]
/** 各页共用，保存在浏览器中 */
export const range = stored<Range>('jmx-console.range', RANGES.map((r) => r.value), '10m')
export const rangeMs = () => RANGES.find((r) => r.value === range.value)!.ms

export const INTERVALS = [0, 5, 10, 30]
export const interval = stored<number>('jmx-console.interval', INTERVALS, 5)

/** 打开页面时读取一次，之后按共用的间隔自动刷新；浏览器标签页隐藏时暂停 */
export function usePolling<T>(load: () => Promise<T>) {
  const data = shallowRef<T>()
  const error = ref('')
  const readAt = ref<Date | null>(null)
  let latest = 0
  let pending = false
  let closed = false

  /** 只用最后一次请求的结果，避免慢的旧响应覆盖新数据 */
  async function refresh() {
    const id = ++latest
    pending = true
    try {
      const result = await load()
      if (closed || id !== latest) return
      data.value = result
      readAt.value = new Date()
      error.value = ''
    } catch (e) {
      if (!closed && id === latest) error.value = messageOf(e)
    } finally {
      if (id === latest) pending = false
    }
  }
  // 上一次还没有返回时跳过，否则响应比间隔慢时永远得不到结果
  const tick = () => {
    if (!document.hidden && !pending) refresh()
  }
  const onVisible = () => {
    if (interval.value) tick()
  }

  let timer: ReturnType<typeof setInterval> | undefined
  watch(
    interval,
    (seconds) => {
      clearInterval(timer)
      if (seconds) timer = setInterval(tick, seconds * 1000)
    },
    { immediate: true },
  )
  onMounted(() => {
    document.addEventListener('visibilitychange', onVisible)
    refresh()
  })
  onBeforeUnmount(() => {
    closed = true
    clearInterval(timer)
    document.removeEventListener('visibilitychange', onVisible)
  })
  return { data, error, readAt, refresh }
}
