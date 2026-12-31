import { ref } from 'vue'

/** 复制按钮的状态：label 用作按钮文字。navigator.clipboard 只在 HTTPS 或 localhost 下可用 */
export function useCopy(text: string) {
  const label = ref(text)
  let timer: ReturnType<typeof setTimeout> | undefined
  async function copy(content: string) {
    try {
      await navigator.clipboard.writeText(content)
      label.value = '已复制'
    } catch {
      label.value = '复制失败，请手动选择'
    }
    clearTimeout(timer)
    timer = setTimeout(() => (label.value = text), 1500)
  }
  return { label, copy }
}
