<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { api } from '../api'
import type { Deadlock, ThreadList, ThreadState, ThreadSummary } from '../api/types'
import { clock, messageOf } from '../inputs'
import { usePolling } from '../polling'
import RefreshControl from './RefreshControl.vue'
import SideDrawer from './SideDrawer.vue'
import ThreadChart from './ThreadChart.vue'
import ThreadDetailPanel from './ThreadDetailPanel.vue'

defineProps<{ selected: number | null }>()

const { data, error, readAt, refresh } = usePolling(() => api.threads())

// ---------- CPU：两次读取之间占用一个核心的比例 ----------

const cpu = shallowRef(new Map<number, number>())
watch(data, (now?: ThreadList, before?: ThreadList) => {
  if (!now || !before || now.time <= before.time) return
  const old = new Map(before.threads.map((t) => [t.id, t.cpuMs]))
  const result = new Map<number, number>()
  for (const t of now.threads) {
    const previous = old.get(t.id)
    if (t.cpuMs === null || previous === null || previous === undefined) continue
    // 保留一位小数，减少排序抖动
    result.set(t.id, Math.round(Math.max(0, (t.cpuMs - previous) / (now.time - before.time)) * 1000) / 10)
  }
  cpu.value = result
})
// 需要两次读取才能算出 CPU，所以打开页面 1 秒后再读一次
let second: ReturnType<typeof setTimeout> | undefined
onMounted(() => (second = setTimeout(refresh, 1000)))
onBeforeUnmount(() => clearTimeout(second))

// ---------- 过滤和排序 ----------

const STATES: ThreadState[] = ['RUNNABLE', 'BLOCKED', 'WAITING', 'TIMED_WAITING', 'NEW', 'TERMINATED']
type Column = 'name' | 'state' | 'cpu'
const COLUMNS: { key: Column; label: string }[] = [
  { key: 'name', label: '名称' },
  { key: 'state', label: '状态' },
  { key: 'cpu', label: 'CPU' },
]
const filter = ref('')
const stateFilter = ref<ThreadState | ''>('')
const sort = ref<{ key: Column; desc: boolean }>({ key: 'cpu', desc: true })
function sortBy(key: Column) {
  sort.value = sort.value.key === key ? { key, desc: !sort.value.desc } : { key, desc: key === 'cpu' }
}
const threads = computed(() => data.value?.threads ?? [])
const counts = computed(() => STATES.map((state) => ({ state, count: threads.value.filter((t) => t.state === state).length })).filter((c) => c.count || c.state === stateFilter.value))
const byName = (a: ThreadSummary, b: ThreadSummary) => a.name.localeCompare(b.name, 'en', { numeric: true }) || a.id - b.id
const rows = computed(() => {
  const key = filter.value.trim().toLowerCase()
  const direction = sort.value.desc ? -1 : 1
  const compare: Record<Column, (a: ThreadSummary, b: ThreadSummary) => number> = {
    name: byName,
    state: (a, b) => STATES.indexOf(a.state) - STATES.indexOf(b.state),
    cpu: (a, b) => (cpu.value.get(a.id) ?? -1) - (cpu.value.get(b.id) ?? -1),
  }
  return threads.value
    .filter((t) => (!key || t.name.toLowerCase().includes(key)) && (!stateFilter.value || t.state === stateFilter.value))
    .sort((a, b) => direction * compare[sort.value.key](a, b) || byName(a, b))
})

// ---------- 死锁和导出 ----------

const chartOpen = ref(false)
const drawer = ref(false)
const checking = ref(false)
const deadlocks = shallowRef<{ time: Date; groups: Deadlock[] } | null>(null)
const actionError = ref('')
async function detect() {
  checking.value = true
  actionError.value = ''
  try {
    deadlocks.value = { groups: await api.deadlocks(), time: new Date() }
    drawer.value = true
  } catch (e) {
    actionError.value = `检测死锁失败：${messageOf(e)}`
  } finally {
    checking.value = false
  }
}
async function exportDump() {
  actionError.value = ''
  try {
    const url = URL.createObjectURL(new Blob([await api.threadDump()], { type: 'text/plain;charset=utf-8' }))
    const link = document.createElement('a')
    link.href = url
    const d = new Date()
    const p = (n: number) => String(n).padStart(2, '0')
    link.download = `thread-dump-${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}-${p(d.getHours())}${p(d.getMinutes())}${p(d.getSeconds())}.txt`
    link.click()
    // 立即释放可能会中断下载
    setTimeout(() => URL.revokeObjectURL(url), 10_000)
  } catch (e) {
    actionError.value = `导出堆栈失败：${messageOf(e)}`
  }
}
</script>

<template>
  <div class="page thread-page">
    <header class="page-head">
      <h1>线程</h1>
      <span v-if="data" class="muted" title="ThreadMXBean 不提供 JDK 21 虚拟线程的信息">活动 {{ threads.length }} · 峰值 {{ data.peak }} · 守护 {{ threads.filter((t) => t.daemon).length }} · 不包含虚拟线程</span>
      <span class="spacer" />
      <button type="button" :aria-expanded="chartOpen" @click="chartOpen = !chartOpen">{{ chartOpen ? '收起曲线' : '显示曲线' }}</button>
      <button type="button" :disabled="checking" @click="detect">{{ checking ? '检测中…' : '检测死锁' }}</button>
      <button type="button" @click="exportDump">导出堆栈</button>
      <RefreshControl :read-at="readAt" @refresh="refresh" />
    </header>
    <p v-if="error" class="notice error-notice" role="alert">读取失败：{{ error }}</p>
    <p v-if="actionError" class="notice error-notice" role="alert">{{ actionError }}</p>
    <ThreadChart v-if="chartOpen" />
    <div class="thread-columns">
      <section class="panel" aria-label="线程列表">
        <header class="panel-head">
          <input v-model="filter" class="search" type="search" placeholder="过滤名称" aria-label="过滤线程名称" />
          <select v-model="stateFilter" aria-label="线程状态">
            <option value="">全部状态</option>
            <option v-for="c in counts" :key="c.state" :value="c.state">{{ c.state }}（{{ c.count }}）</option>
          </select>
          <span class="spacer" />
          <span class="count">{{ rows.length }} 个</span>
        </header>
        <div class="panel-body">
          <table class="data-table thread-table">
            <thead>
              <tr>
                <th v-for="c in COLUMNS" :key="c.key" :class="c.key" :aria-sort="sort.key === c.key ? (sort.desc ? 'descending' : 'ascending') : 'none'">
                  <button type="button" class="link" :title="c.key === 'cpu' ? '两次刷新之间的使用率，100% 表示占满一个核心' : ''" @click="sortBy(c.key)">{{ c.label }}{{ sort.key === c.key ? (sort.desc ? ' ↓' : ' ↑') : '' }}</button>
                </th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="t in rows" :key="t.id" :class="{ selected: t.id === selected }">
                <td class="name"><a :href="`#/threads?id=${t.id}`" :aria-current="t.id === selected || undefined">{{ t.name }}</a></td>
                <td class="state"><span class="thread-state" :class="t.state">{{ t.state }}</span></td>
                <td class="cpu">{{ cpu.has(t.id) ? cpu.get(t.id)!.toFixed(1) + '%' : '—' }}</td>
              </tr>
            </tbody>
          </table>
          <p v-if="!rows.length" class="empty">{{ data ? '没有匹配的线程' : '加载中…' }}</p>
        </div>
      </section>
      <ThreadDetailPanel v-if="selected !== null" :id="selected" :key="selected" :list="data" />
      <section v-else class="panel"><p class="empty">选择左侧的线程，查看锁和堆栈</p></section>
    </div>
    <SideDrawer :open="drawer" title="死锁" @close="drawer = false">
      <template v-if="deadlocks">
        <p class="muted">检测时间 {{ clock(deadlocks.time) }}</p>
        <p v-if="!deadlocks.groups.length" class="ok">✓ 没有发现死锁</p>
        <template v-else>
          <p class="error">⚠ 发现 {{ deadlocks.groups.length }} 组死锁，这些线程无法自行恢复</p>
          <section v-for="(group, i) in deadlocks.groups" :key="i" class="deadlock">
            <h3>第 {{ i + 1 }} 组 · {{ group.length }} 个线程</h3>
            <ol>
              <li v-for="(t, k) in group" :key="t.id">
                <a :href="`#/threads?id=${t.id}`">{{ t.name }}</a>
                <div>等待锁 <code>{{ t.lock }}</code></div>
                <div>被 <strong>{{ group[(k + 1) % group.length].name }}</strong> 持有</div>
              </li>
            </ol>
          </section>
        </template>
      </template>
    </SideDrawer>
  </div>
</template>
