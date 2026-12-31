<script setup lang="ts">
import { computed, nextTick, onActivated, reactive, ref } from 'vue'
import type { MBeanSummary } from '../api/types'

defineOptions({ name: 'MBeanList' })
const props = defineProps<{ mbeans: MBeanSummary[]; loading: boolean }>()
/** 搜索条件保存在地址中，刷新和分享后仍然有效 */
const filter = defineModel<string>('filter', { required: true })

const toggled = reactive<Record<string, boolean>>({})
const searching = computed(() => !!filter.value.trim())

const groups = computed(() => {
  // 空格分隔的多个词要同时满足
  const words = filter.value.toLowerCase().split(/\s+/).filter(Boolean)
  const map = new Map<string, { domain: string; builtin: boolean; items: (MBeanSummary & { label: string })[] }>()
  for (const m of props.mbeans) {
    const text = `${m.name}\n${m.description}\n${m.className}`.toLowerCase()
    if (!words.every((w) => text.includes(w))) continue
    const at = m.name.indexOf(':')
    const domain = m.name.slice(0, at)
    if (!map.has(domain)) map.set(domain, { domain, builtin: m.builtin, items: [] })
    map.get(domain)!.items.push({ ...m, label: m.name.slice(at + 1) })
  }
  return [...map.values()].sort((a, b) => Number(a.builtin) - Number(b.builtin) || a.domain.localeCompare(b.domain))
})
const total = computed(() => groups.value.reduce((n, g) => n + g.items.length, 0))
const isOpen = (g: { domain: string; builtin: boolean }) => searching.value || (toggled[g.domain] ?? !g.builtin)

// 从详情返回时恢复滚动位置
const root = ref<HTMLElement>()
let scrollTop = 0
onActivated(async () => {
  await nextTick()
  if (root.value) root.value.scrollTop = scrollTop
})
</script>

<template>
  <div ref="root" class="list-page" @scroll="scrollTop = root!.scrollTop">
    <header class="list-head">
      <h1>MBean</h1>
      <input v-model="filter" class="search" type="search" placeholder="搜索名称、说明、类名，空格分隔多个词" aria-label="搜索 MBean" />
      <span class="muted">{{ searching ? `找到 ${total} 个，共 ${mbeans.length} 个` : `共 ${mbeans.length} 个` }}</span>
    </header>
    <p v-if="loading && !mbeans.length" class="empty">加载中…</p>
    <p v-else-if="!total" class="empty">没有匹配的 MBean</p>
    <section v-for="g in groups" :key="g.domain" class="group">
      <button type="button" class="domain" :aria-expanded="isOpen(g)" :disabled="searching" @click="toggled[g.domain] = !isOpen(g)">
        <span class="arrow">{{ isOpen(g) ? '▼' : '▶' }}</span>{{ g.domain }} <span class="count">{{ g.items.length }}</span>
      </button>
      <table v-if="isOpen(g)" class="mbean-table">
        <thead>
          <tr><th>名称</th><th>说明</th><th class="num">属性</th><th class="num">操作</th></tr>
        </thead>
        <tbody>
          <tr v-for="m in g.items" :key="m.name">
            <td><a :href="'#/mbeans?name=' + encodeURIComponent(m.name)" :title="m.name">{{ m.label }}</a></td>
            <td>{{ m.description }}<small>{{ m.className }}</small></td>
            <td class="num">{{ m.attributeCount }}</td>
            <td class="num">{{ m.operationCount }}</td>
          </tr>
        </tbody>
      </table>
    </section>
  </div>
</template>
