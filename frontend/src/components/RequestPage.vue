<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { api } from '../api'
import type { RequestRecord } from '../api/types'
import { integer, percent } from '../format'
import { messageOf } from '../inputs'
import { usePolling } from '../polling'
import ConfirmButton from './ConfirmButton.vue'
import RefreshControl from './RefreshControl.vue'

defineProps<{ readOnly: boolean }>()

// ---------- 数据：每次只取新增的记录 ----------

let records: RequestRecord[] = []
let firstId = 0
const { data, error, readAt, refresh } = usePolling(async () => {
  const result = await api.requests(records.at(-1)?.id ?? 0)
  // 清空后，之前发出的请求可能才返回，所以 firstId 只增不减
  firstId = Math.max(firstId, result.firstId)
  const known = records.at(-1)?.id ?? 0
  records = [...records, ...result.records.filter((r) => r.id > known)].filter((r) => r.id >= firstId)
  return { maxSize: result.maxSize, records }
})

const clearError = ref('')
async function clear() {
  clearError.value = ''
  try {
    await api.clearRequests()
  } catch (e) {
    clearError.value = `清空失败：${messageOf(e)}`
  }
  refresh()
}

// ---------- 过滤条件保存在地址中 ----------

const BUCKETS = [
  { label: '< 10 ms', from: 0, to: 10 },
  { label: '10 – 50 ms', from: 10, to: 50 },
  { label: '50 – 200 ms', from: 50, to: 200 },
  { label: '200 ms – 1 秒', from: 200, to: 1000 },
  { label: '1 – 5 秒', from: 1000, to: 5000 },
  { label: '≥ 5 秒', from: 5000, to: Infinity },
]
const STATUSES = ['2xx', '3xx', '4xx', '5xx']
const filter = reactive({ q: '', method: '', status: '', min: '', bucket: '' })
const KEYS = Object.keys(filter) as (keyof typeof filter)[]
function readHash() {
  const [path, search] = location.hash.split('?')
  if (path !== '#/requests') return
  const query = new URLSearchParams(search ?? '')
  for (const k of KEYS) filter[k] = query.get(k) ?? ''
  if (!STATUSES.includes(filter.status)) filter.status = ''
  if (!/^\d+$/.test(filter.min)) filter.min = ''
  if (!/^\d$/.test(filter.bucket) || !BUCKETS[Number(filter.bucket)]) filter.bucket = ''
}
readHash()
onMounted(() => window.addEventListener('hashchange', readHash))
onBeforeUnmount(() => window.removeEventListener('hashchange', readHash))

const PAGE = 200
const limit = ref(PAGE)
watch(filter, () => {
  limit.value = PAGE
  const query = new URLSearchParams(KEYS.filter((k) => filter[k]).map((k) => [k, filter[k]]))
  history.replaceState(null, '', '#/requests' + (query.size ? `?${query}` : ''))
})
const filtering = computed(() => KEYS.some((k) => filter[k]))
const reset = () => KEYS.forEach((k) => (filter[k] = ''))

const all = computed(() => data.value?.records ?? [])
const methods = computed(() => [...new Set([...all.value.map((r) => r.method), ...(filter.method ? [filter.method] : [])])].sort())
const inBucket = (r: RequestRecord, i: number) => r.durationMs >= BUCKETS[i].from && r.durationMs < BUCKETS[i].to
/** 除耗时分段以外的条件，分布按它统计 */
const matched = computed(() => {
  const words = filter.q.toLowerCase().split(/\s+/).filter(Boolean)
  const min = Number(filter.min || 0)
  return all.value.filter((r) => {
    if (filter.method && r.method !== filter.method) return false
    if (filter.status && String(r.status)[0] !== filter.status[0]) return false
    if (r.durationMs < min) return false
    if (!words.length) return true
    const text = `${r.path}\n${r.params.map((p) => p.join('=')).join('\n')}`.toLowerCase()
    return words.every((w) => text.includes(w))
  })
})
const buckets = computed(() => {
  const counts = BUCKETS.map((_, i) => matched.value.filter((r) => inBucket(r, i)).length)
  const max = Math.max(1, ...counts)
  return BUCKETS.map((b, i) => ({ label: b.label, count: counts[i], share: matched.value.length ? counts[i] / matched.value.length : 0, width: (counts[i] / max) * 100 }))
})
const toggleBucket = (i: number) => (filter.bucket = filter.bucket === String(i) ? '' : String(i))

// ---------- 列表 ----------

type Column = 'time' | 'durationMs'
const sort = ref<{ key: Column; desc: boolean }>({ key: 'time', desc: true })
const sortBy = (key: Column) => (sort.value = { key, desc: sort.value.key === key ? !sort.value.desc : true })
const arrow = (key: Column) => (sort.value.key === key ? (sort.value.desc ? ' ↓' : ' ↑') : '')
const ariaSort = (key: Column) => (sort.value.key === key ? (sort.value.desc ? 'descending' : 'ascending') : 'none')
const rows = computed(() => {
  const { key, desc } = sort.value
  const list = filter.bucket ? matched.value.filter((r) => inBucket(r, Number(filter.bucket))) : [...matched.value]
  return list.sort((a, b) => (desc ? b[key] - a[key] : a[key] - b[key]) || b.id - a.id)
})

const opened = reactive(new Set<number>())
const toggle = (id: number) => opened.delete(id) || opened.add(id)
const address = (r: RequestRecord) => r.path + (r.params.length ? '?' + r.params.map(([k, v]) => `${k}=${v}`).join('&') : '')
const timeText = (t: number) => {
  const d = new Date(t)
  return `${d.toLocaleTimeString('zh-CN', { hour12: false })}.${String(d.getMilliseconds()).padStart(3, '0')}`
}
const dateText = (t: number) => new Date(t).toLocaleString('zh-CN', { hour12: false })
</script>

<template>
  <div class="page">
    <header class="page-head">
      <h1>接口记录</h1>
      <span v-if="data" class="muted">保留最近 {{ data.maxSize }} 条，当前 {{ all.length }} 条 · 请求完成后才会显示</span>
      <span class="spacer" />
      <ConfirmButton label="清空" question="确定清空全部接口记录？" :disabled="readOnly" :title="readOnly ? '当前是只读模式' : ''" @confirm="clear" />
      <RefreshControl :read-at="readAt" @refresh="refresh" />
    </header>
    <p v-if="error" class="notice error-notice" role="alert">读取失败：{{ error }}</p>
    <p v-if="clearError" class="notice error-notice" role="alert">{{ clearError }}</p>

    <section class="card" aria-label="耗时分布">
      <h2>耗时分布 <span class="count">{{ filtering ? '按当前的过滤条件统计' : '点击某一段，只看这一段的请求' }}</span></h2>
      <div class="buckets">
        <button v-for="(b, i) in buckets" :key="i" type="button" class="bucket" :aria-pressed="filter.bucket === String(i)" @click="toggleBucket(i)">
          <span>{{ b.label }}</span>
          <span class="bar"><i :style="{ width: b.width + '%' }" /></span>
          <span class="num">{{ integer(b.count) }}</span>
          <span class="num muted">{{ percent(b.share) }}</span>
        </button>
      </div>
    </section>

    <section class="card" aria-label="请求列表">
      <div class="actions request-filter">
        <input v-model="filter.q" class="search" type="search" placeholder="搜索地址、参数，空格分隔多个词" aria-label="搜索接口记录" />
        <select v-model="filter.method" aria-label="请求方法">
          <option value="">全部方法</option>
          <option v-for="m in methods" :key="m">{{ m }}</option>
        </select>
        <select v-model="filter.status" aria-label="状态码">
          <option value="">全部状态</option>
          <option v-for="s in STATUSES" :key="s">{{ s }}</option>
        </select>
        <label>最小耗时 <input :value="filter.min" type="number" min="0" step="1" aria-label="最小耗时，毫秒" @input="filter.min = ($event.target as HTMLInputElement).value.replace(/\D/g, '')" /> ms</label>
        <button v-if="filtering" type="button" class="link" @click="reset">清除条件</button>
        <span class="spacer" />
        <span v-if="data" class="muted">{{ filtering ? `找到 ${rows.length} 条` : `共 ${rows.length} 条` }}</span>
      </div>
      <table v-if="rows.length" class="data-table request-table">
        <thead>
          <tr>
            <th class="time" :aria-sort="ariaSort('time')"><button type="button" class="link" @click="sortBy('time')">时间{{ arrow('time') }}</button></th>
            <th class="method">方法</th>
            <th>地址</th>
            <th class="num status">状态</th>
            <th class="num cost" :aria-sort="ariaSort('durationMs')"><button type="button" class="link" @click="sortBy('durationMs')">耗时{{ arrow('durationMs') }}</button></th>
          </tr>
        </thead>
        <tbody>
          <template v-for="r in rows.slice(0, limit)" :key="r.id">
            <tr class="request" @click="toggle(r.id)">
              <td class="time">
                <button type="button" class="link" :aria-expanded="opened.has(r.id)" :title="dateText(r.time)"><span class="arrow">{{ opened.has(r.id) ? '▼' : '▶' }}</span>{{ timeText(r.time) }}</button>
              </td>
              <td>{{ r.method }}</td>
              <td class="ellipsis">{{ address(r) }}</td>
              <td class="num"><span class="status-code" :class="`s${String(r.status)[0]}`">{{ r.status }}</span></td>
              <td class="num">{{ integer(r.durationMs) }} ms</td>
            </tr>
            <tr v-if="opened.has(r.id)" class="request-detail">
              <td colspan="5">
                <dl>
                  <dt>请求时间</dt>
                  <dd>{{ dateText(r.time) }}</dd>
                  <dt>地址</dt>
                  <dd>{{ r.path }}</dd>
                  <dt>查询参数</dt>
                  <dd>
                    <template v-if="!r.params.length">无</template>
                    <dl v-else>
                      <template v-for="([k, v], i) in r.params" :key="i"><dt>{{ k }}</dt><dd>{{ v || '""' }}</dd></template>
                    </dl>
                    <span v-if="r.truncated" class="muted">参数太长，后面的内容没有记录</span>
                  </dd>
                </dl>
              </td>
            </tr>
          </template>
        </tbody>
      </table>
      <p v-else class="empty">{{ !data ? '加载中…' : filtering ? '没有匹配的请求' : '还没有接口记录' }}</p>
      <button v-if="rows.length > limit" type="button" class="more" @click="limit += PAGE">再显示 {{ Math.min(PAGE, rows.length - limit) }} 条，还有 {{ rows.length - limit }} 条</button>
    </section>
  </div>
</template>
