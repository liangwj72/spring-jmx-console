import type { Value } from './api/types'

const NUMBER = /^(byte|short|int|long|float|double|java\.lang\.(Byte|Short|Integer|Long|Float|Double)|java\.math\.Big(Integer|Decimal))$/
const JSON_NUMBER = /^-?(0|[1-9]\d*)(\.\d+)?([eE][+-]?\d+)?$/

/**
 * 把值转换成格式化的 JSON 文本，仅用于显示。
 * 不用 JSON.stringify：数字要原样输出，否则 long 会丢失精度。
 * 没有展开的内容用“（…）”开头的字符串说明原因。
 */
export function toJson(value: Value, indent = ''): string {
  const inner = indent + '  '
  const wrap = (open: string, lines: string[], close: string) =>
    lines.length ? `${open}\n${lines.map((l) => inner + l).join(',\n')}\n${indent}${close}` : open + close
  const note = (text: string) => JSON.stringify(text)

  switch (value.kind) {
    case 'null':
      return 'null'
    case 'error':
      return note(`（读取失败）${value.text}`)
    case 'simple':
      if (value.length !== undefined) return note(`${value.text}（共 ${value.length} 个字符，未显示完）`)
      if (NUMBER.test(value.type) && JSON_NUMBER.test(value.text)) return value.text
      if (/^(boolean|java\.lang\.Boolean)$/.test(value.type)) return value.text
      return note(value.text)
    case 'object':
      return note(value.text)
    case 'bean':
      if (value.cycle) return note(`（循环引用）${value.text}`)
      if (!value.fields) return note(`（${value.omitted ?? '层级太深，未展开'}）${value.text}`)
      return wrap('{', value.fields.map(([k, v]) => `${note(k)}: ${toJson(v, inner)}`), '}')
    case 'list': {
      if (!value.items) return note(`（${value.omitted ?? '层级太深，未展开'}）${value.text}`)
      const lines = value.items.map((v) => toJson(v, inner))
      if (value.size > lines.length) lines.push(note(`（共 ${value.size} 项，只显示前 ${lines.length} 项）`))
      return wrap('[', lines, ']')
    }
    case 'map': {
      if (!value.entries) return note(`（${value.omitted ?? '层级太深，未展开'}）${value.text}`)
      const lines = value.entries.map(([k, v]) => `${note(k.text)}: ${toJson(v, inner)}`)
      if (value.size > lines.length) lines.push(`${note('（未显示完）')}: ${note(`共 ${value.size} 项，只显示前 ${lines.length} 项`)}`)
      return wrap('{', lines, '}')
    }
  }
}

/** 是否有内容因为数量或层级限制没有返回 */
export function isIncomplete(value: Value): boolean {
  switch (value.kind) {
    case 'simple':
      return value.length !== undefined
    case 'bean':
      return !value.cycle && (!value.fields || value.fields.some(([, v]) => isIncomplete(v)))
    case 'list':
      return !value.items || value.items.length < value.size || value.items.some(isIncomplete)
    case 'map':
      return !value.entries || value.entries.length < value.size || value.entries.some(([, v]) => isIncomplete(v))
    default:
      return false
  }
}

/** 文本是 JSON 对象或数组时返回格式化后的文本，否则返回 null。逐个记号处理，不改变数字的写法 */
export function formatJsonText(text: string): string | null {
  if (!/^\s*[[{]/.test(text)) return null
  try {
    JSON.parse(text)
  } catch {
    return null
  }
  let out = ''
  let indent = ''
  const tokens = text.match(/"(?:[^"\\]|\\.)*"|[[\]{}:,]|[^\s[\]{}:,"]+/g) ?? []
  tokens.forEach((t, i) => {
    if (t === '{' || t === '[') {
      const empty = tokens[i + 1] === '}' || tokens[i + 1] === ']'
      indent += '  '
      out += empty ? t : `${t}\n${indent}`
    } else if (t === '}' || t === ']') {
      indent = indent.slice(2)
      const empty = tokens[i - 1] === '{' || tokens[i - 1] === '['
      out += empty ? t : `\n${indent}${t}`
    } else if (t === ',') out += `,\n${indent}`
    else if (t === ':') out += ': '
    else out += t
  })
  return out
}

/** 操作返回值的显示方式：短的直接显示，长的或结构化的用弹窗 */
export function describeResult(value: Value): { text: string; large: boolean; incomplete: boolean } {
  if (value.kind === 'list' || value.kind === 'map' || value.kind === 'bean') return { text: toJson(value), large: true, incomplete: isIncomplete(value) }
  const formatted = value.kind === 'simple' ? formatJsonText(value.text) : null
  const text = formatted ?? value.text
  return { text, large: formatted !== null || text.length > 200 || text.includes('\n'), incomplete: isIncomplete(value) }
}
