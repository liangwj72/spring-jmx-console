<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { api } from '../api'
import type { MemoryArea } from '../api/types'
import { bytes, duration, integer, percent } from '../format'
import { messageOf } from '../inputs'
import { RANGES, range, rangeMs, usePolling } from '../polling'
import ConfirmButton from './ConfirmButton.vue'
import LineChart from './LineChart.vue'
import RangePicker from './RangePicker.vue'
import RefreshControl from './RefreshControl.vue'

defineProps<{ readOnly: boolean }>()

const selected = ref('heap')
const { data, error, readAt, refresh } = usePolling(async () => {
  const ms = rangeMs()
  const label = RANGES.find((r) => r.value === range.value)!.label
  const id = selected.value
  const info = await api.memory()
  const gcKeys = info.gcs.map((g) => `gc.${g.name}.count`)
  const metrics = await api.metrics(range.value, [`memory.${id}.used`, `memory.${id}.committed`, ...gcKeys])
  return { ms, label, id, info, metrics }
})
watch([range, selected], refresh)

const area = computed(() => data.value?.info.areas.find((a) => a.id === data.value!.id))
const exceeded = (a: MemoryArea) => a.threshold !== null && a.used > a.threshold
const ratio = (a: MemoryArea) => (a.max === null ? (a.committed ? a.used / a.committed : 0) : a.used / a.max)
const gcs = computed(() =>
  (data.value?.info.gcs ?? []).map((g) => {
    const first = data.value!.metrics.series[`gc.${g.name}.count`]?.find((v) => v !== null)
    return { ...g, recent: first === undefined || first === null ? null : Math.max(0, g.count - first) }
  }),
)

const running = ref(false)
const result = ref<{ text: string; failed: boolean } | null>(null)
async function gc() {
  running.value = true
  result.value = null
  const heap = async () => (await api.memory()).areas.find((a) => a.id === 'heap')!.used
  try {
    const before = await heap()
    const { durationMs } = await api.invoke('java.lang:type=Memory', 'gc', [], [])
    result.value = { text: `GC 完成：堆内存已用 ${bytes(before)} → ${bytes(await heap())}，耗时 ${durationMs} ms`, failed: false }
  } catch (e) {
    result.value = { text: `执行 GC 失败：${messageOf(e)}`, failed: true }
  } finally {
    running.value = false
    refresh()
  }
}
</script>

<template>
  <div class="page">
    <header class="page-head">
      <h1>内存</h1>
      <RangePicker />
      <span class="spacer" />
      <ConfirmButton
        :label="running ? '执行中…' : '执行 GC'"
        question="GC 会使主项目短暂停顿，确定执行？"
        :disabled="readOnly || running"
        :title="readOnly ? '当前是只读模式' : ''"
        @confirm="gc"
      />
      <RefreshControl :read-at="readAt" @refresh="refresh" />
    </header>
    <p v-if="error" class="notice error-notice" role="alert">读取失败：{{ error }}</p>
    <p v-if="result" class="notice" :class="result.failed ? 'error-notice' : 'ok-notice'" role="status">
      {{ result.text }} <button type="button" class="link" @click="result = null">关闭</button>
    </p>
    <LineChart
      :title="area?.name ?? '堆'"
      :metrics="data?.metrics"
      :lines="[{ key: `memory.${data?.id ?? 'heap'}.used`, label: '已用' }, { key: `memory.${data?.id ?? 'heap'}.committed`, label: '已提交' }]"
      :range-ms="data?.ms ?? rangeMs()"
      :format="bytes"
      binary
      :height="260"
    >
      <span v-if="area" class="legend">最大 <strong>{{ area.max === null ? '无上限' : bytes(area.max) }}</strong></span>
    </LineChart>

    <section v-if="data" class="card" aria-label="内存区域">
      <table class="data-table">
        <thead>
          <tr><th>名称</th><th class="usage">使用率</th><th class="num">已用</th><th class="num">已提交</th><th class="num">最大</th><th class="num" title="上次 GC 后仍在使用的内存，持续上涨可能是内存泄漏">上次 GC 后 ⓘ</th></tr>
        </thead>
        <tbody>
          <tr v-for="a in data.info.areas" :key="a.id" :class="{ selected: a.id === selected }" @click="selected = a.id">
            <td :class="{ child: a.id.startsWith('pool:') }"><button type="button" class="link" :aria-pressed="a.id === selected">{{ a.name }}</button></td>
            <td class="usage" :title="a.max === null ? `没有上限，灰色条是已用占已提交的比例：${percent(ratio(a))}` : ''">
              <span class="meter" :class="{ unlimited: a.max === null, exceeded: exceeded(a) }"><i :style="{ width: Math.min(100, ratio(a) * 100) + '%' }" /></span>
              <span>{{ a.max === null ? '' : percent(ratio(a)) }}</span>
              <span v-if="exceeded(a)" class="error">⚠ 超过阈值 {{ bytes(a.threshold) }}</span>
            </td>
            <td class="num">{{ bytes(a.used) }}</td>
            <td class="num">{{ bytes(a.committed) }}</td>
            <td class="num">{{ a.max === null ? '无上限' : bytes(a.max) }}</td>
            <td class="num">{{ bytes(a.afterGc) }}</td>
          </tr>
        </tbody>
      </table>
    </section>

    <section v-if="data" class="card" aria-label="GC">
      <table class="data-table">
        <thead>
          <tr><th>GC</th><th class="num">次数</th><th class="num">总耗时</th><th class="num">平均耗时</th><th class="num">最近 {{ data.label }}</th></tr>
        </thead>
        <tbody>
          <tr v-for="g in gcs" :key="g.name">
            <td>{{ g.name }}</td>
            <td class="num">{{ integer(g.count) }}</td>
            <td class="num">{{ duration(g.timeMs) }}</td>
            <td class="num">{{ g.count ? duration(g.timeMs / g.count) : '—' }}</td>
            <td class="num">{{ g.recent === null ? '—' : `${integer(g.recent)} 次` }}</td>
          </tr>
        </tbody>
      </table>
    </section>
  </div>
</template>
