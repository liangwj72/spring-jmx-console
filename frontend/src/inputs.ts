import type { Editor, Input, Value } from './api/types'
import { shortType } from './format'

const EMPTY: Record<Exclude<Editor['kind'], 'enum' | 'list'>, string> = { text: '', number: '', boolean: 'false', datetime: '' }

/** 新建一个输入值，用于操作参数和列表中新增的项 */
export function emptyInput(editor: Editor): Input {
  if (editor.kind === 'list') return []
  if (editor.kind === 'enum') return editor.options[0] ?? null
  return EMPTY[editor.kind]
}

/** 用当前值填充输入框 */
export function inputFromValue(value: Value): Input {
  if (value.kind === 'null') return null
  if (value.kind === 'list') return (value.items ?? []).map(inputFromValue)
  return value.text
}

/** 提交前检查，返回错误信息；后端仍会再检查一次 */
export function validate(input: Input, editor: Editor): string | null {
  if (input === null) return editor.nullable ? null : `${shortType(editor.type)} 不能是 null`
  if (editor.kind === 'list') {
    for (const [i, item] of (input as Input[]).entries()) {
      const error = validate(item, editor.element)
      if (error) return `第 ${i} 项：${error}`
    }
    return null
  }
  const text = input as string
  if (editor.kind === 'number') {
    const decimal = /^(double|float|java\.lang\.(Double|Float)|java\.math\.BigDecimal)$/.test(editor.type)
    const ok = decimal ? text.trim() !== '' && !Number.isNaN(Number(text)) : /^[+-]?\d+$/.test(text)
    if (!ok) return text === '' ? '请输入数字' : `“${text}” 不是有效的 ${shortType(editor.type)}`
  }
  if (editor.kind === 'datetime' && text === '') return '请选择时间'
  return null
}

export const messageOf = (e: unknown) => (e instanceof Error ? e.message : String(e))
export const clock = (d: Date) => d.toLocaleTimeString('zh-CN', { hour12: false })
