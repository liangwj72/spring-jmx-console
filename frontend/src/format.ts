const UNITS = ['B', 'KB', 'MB', 'GB', 'TB']

export function bytes(n: number | null): string {
  if (n === null) return '—'
  let i = 0
  while (Math.abs(n) >= 1024 && i < UNITS.length - 1) {
    n /= 1024
    i++
  }
  return `${n >= 100 || i === 0 ? Math.round(n) : Number(n.toFixed(1))} ${UNITS[i]}`
}

export const integer = (n: number) => Math.round(n).toLocaleString('en-US')

/** n 是比例，1 表示 100% */
export const percent = (n: number) => `${Number((n * 100).toFixed(n < 0.1 ? 1 : 0))}%`

export function duration(ms: number | null): string {
  if (ms === null) return '—'
  if (ms < 1000) return `${Math.round(ms)} ms`
  if (ms < 60_000) return `${Number((ms / 1000).toFixed(1))} 秒`
  const minutes = Math.floor(ms / 60_000)
  const d = Math.floor(minutes / 1440)
  const h = Math.floor(minutes / 60) % 24
  const m = minutes % 60
  if (d) return `${d} 天 ${h} 小时`
  if (h) return `${h} 小时 ${m} 分`
  return `${m} 分 ${Math.floor(ms / 1000) % 60} 秒`
}

/** 去掉类型中的包名：java.util.List 显示为 List */
export const shortType = (type: string) => type.replace(/(?:[\w$]+\.)+/g, '')
