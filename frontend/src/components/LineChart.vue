<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import type { Metrics } from '../api/types'

/** 折线图。没有采样的时段断开，不连线 */
const props = defineProps<{
  title: string
  /** 标题的链接 */
  href?: string
  metrics?: Metrics
  /** key 是 metrics.series 中的名字，最多两条线 */
  lines: { key: string; label: string }[]
  rangeMs: number
  format: (n: number) => string
  /** 字节的刻度按 1024 取整 */
  binary?: boolean
  /** 纵轴的上限至少是这个值，避免很小的波动被放大 */
  minTop?: number
  height?: number
}>()

const COLORS = ['var(--series-1)', 'var(--series-2)']
const LEFT = 64
const RIGHT = 12
const TOP = 8
const BOTTOM = 22

const box = ref<HTMLElement>()
const width = ref(600)
const height = computed(() => props.height ?? 170)
let observer: ResizeObserver | undefined
onMounted(() => {
  observer = new ResizeObserver(([entry]) => (width.value = Math.max(200, entry.contentRect.width)))
  observer.observe(box.value!)
})
onBeforeUnmount(() => observer?.disconnect())

const times = computed(() => props.metrics?.times ?? [])
const series = computed(() => props.lines.map((l, i) => ({ ...l, color: COLORS[i], values: props.metrics?.series[l.key] ?? [] })))
const empty = computed(() => !series.value.some((s) => s.values.some((v) => v !== null)))

// ---------- 刻度 ----------

const max = computed(() => {
  let result = props.minTop ?? 0
  for (const s of series.value) for (const v of s.values) if (v !== null && v > result) result = v
  return result
})
const step = computed(() => {
  const target = (max.value || 1) / 4
  if (props.binary) return Math.max(1, 2 ** Math.ceil(Math.log2(target)))
  const unit = 10 ** Math.floor(Math.log10(target))
  return unit * [1, 2, 5, 10].find((m) => unit * m >= target * 0.999)!
})
const top = computed(() => Math.max(1, Math.ceil((max.value / step.value) * 0.999)) * step.value)
const yTicks = computed(() => Array.from({ length: Math.round(top.value / step.value) + 1 }, (_, i) => i * step.value))

const end = computed(() => props.metrics?.now ?? 0)
const x = (t: number) => LEFT + (1 - (end.value - t) / props.rangeMs) * (width.value - LEFT - RIGHT)
const y = (v: number) => TOP + (1 - v / top.value) * (height.value - TOP - BOTTOM)

const timeText = (t: number, seconds = false) => new Date(t).toLocaleTimeString('zh-CN', { hour12: false, hour: '2-digit', minute: '2-digit', ...(seconds && { second: '2-digit' }) })
const xTicks = computed(() => {
  const size = props.rangeMs / (width.value < 480 ? 3 : 6)
  // 对齐到当地时间的整点
  const offset = new Date(end.value).getTimezoneOffset() * 60_000
  const unit = [2, 5, 10, 20, 60, 120, 240, 480].map((m) => m * 60_000).find((m) => m >= size * 0.99) ?? 480 * 60_000
  const result: number[] = []
  for (let t = Math.floor((end.value - offset) / unit) * unit + offset; t > end.value - props.rangeMs; t -= unit) {
    // 太靠边的文字会被裁掉
    if (x(t) > LEFT + 16 && x(t) < width.value - 18) result.push(t)
  }
  return result
})

function path(values: (number | null)[]) {
  let d = ''
  let previous: number | null = null
  values.forEach((v, i) => {
    const t = times.value[i]
    if (v === null) return (previous = null)
    const joined = previous !== null && t - previous <= props.metrics!.interval * 2.5
    // h0 让孤立的一个点也能显示出来
    d += joined ? `L${x(t).toFixed(1)} ${y(v).toFixed(1)}` : `M${x(t).toFixed(1)} ${y(v).toFixed(1)}h0`
    previous = t
  })
  return d
}

// ---------- 查看某个时刻 ----------

/** 记录时间而不是序号，刷新后仍指向同一时刻 */
const cursor = ref<number | null>(null)
const nearest = (t: number) => {
  let best = -1
  times.value.forEach((v, i) => {
    if (best < 0 || Math.abs(v - t) < Math.abs(times.value[best] - t)) best = i
  })
  return best
}
const active = computed(() => (cursor.value === null || empty.value ? -1 : nearest(cursor.value)))
function move(e: PointerEvent) {
  const left = (e.currentTarget as Element).getBoundingClientRect().left
  cursor.value = end.value - (1 - (e.clientX - left - LEFT) / (width.value - LEFT - RIGHT)) * props.rangeMs
}
function shift(n: number) {
  if (!times.value.length) return
  const last = times.value.length - 1
  const i = active.value < 0 ? last : Math.min(last, Math.max(0, active.value + n))
  cursor.value = times.value[i]
}
const show = (v: number | null | undefined) => (v === null || v === undefined ? '—' : props.format(v))
const activeX = computed(() => (active.value < 0 ? 0 : x(times.value[active.value])))
</script>

<template>
  <section class="chart" :aria-label="title">
    <header>
      <h2><a v-if="href" :href="href">{{ title }}</a><template v-else>{{ title }}</template></h2>
      <span v-for="s in series" :key="s.key" class="legend"><i v-if="series.length > 1" :style="{ background: s.color }" />{{ s.label }} <strong>{{ show(s.values.at(-1)) }}</strong></span>
      <slot />
    </header>
    <div
      ref="box"
      class="plot"
      tabindex="0"
      role="img"
      :aria-label="`${title}曲线图，用左右方向键查看各时刻的数值`"
      @pointermove="move"
      @pointerleave="cursor = null"
      @blur="cursor = null"
      @keydown.left.prevent="shift(-1)"
      @keydown.right.prevent="shift(1)"
      @keydown.esc="cursor = null"
    >
      <svg :width="width" :height="height" aria-hidden="true">
        <g v-if="metrics">
          <g v-for="t in yTicks" :key="t">
            <line class="grid" :x1="LEFT" :x2="width - RIGHT" :y1="y(t)" :y2="y(t)" />
            <text v-if="!empty" :x="LEFT - 8" :y="y(t) + 4" text-anchor="end">{{ format(t) }}</text>
          </g>
          <text v-for="t in xTicks" :key="t" :x="x(t)" :y="height - 5" text-anchor="middle">{{ timeText(t) }}</text>
          <path v-for="s in series" :key="s.key" :d="path(s.values)" :stroke="s.color" />
          <g v-if="active >= 0">
            <line class="crosshair" :x1="activeX" :x2="activeX" :y1="TOP" :y2="height - BOTTOM" />
            <template v-for="s in series" :key="s.key">
              <circle v-if="s.values[active] !== null && s.values[active] !== undefined" :cx="activeX" :cy="y(s.values[active]!)" r="4" :fill="s.color" />
            </template>
          </g>
        </g>
      </svg>
      <p v-if="!metrics || empty" class="chart-empty muted">{{ metrics ? '这段时间没有数据' : '加载中…' }}</p>
      <div v-if="active >= 0" class="tooltip" role="status" :style="activeX > width / 2 ? { right: width - activeX + 10 + 'px' } : { left: activeX + 10 + 'px' }">
        <span class="muted">{{ timeText(times[active], true) }}</span>
        <div v-for="s in series" :key="s.key"><i :style="{ background: s.color }" /><strong>{{ show(s.values[active]) }}</strong> {{ s.label }}</div>
      </div>
    </div>
  </section>
</template>
