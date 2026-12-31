<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { api } from '../api'
import { bytes, duration, integer, percent } from '../format'
import { messageOf } from '../inputs'
import { range, rangeMs, usePolling } from '../polling'
import ConfirmButton from './ConfirmButton.vue'
import LineChart from './LineChart.vue'
import RangePicker from './RangePicker.vue'
import RefreshControl from './RefreshControl.vue'
import TextView from './TextView.vue'

defineProps<{ readOnly: boolean }>()

const CHARTS = [
  { title: '堆内存', href: '#/memory', format: bytes, binary: true, lines: [{ key: 'memory.heap.used', label: '已用' }, { key: 'memory.heap.committed', label: '已提交' }] },
  { title: 'CPU', format: percent, minTop: 0.1, lines: [{ key: 'cpu.process', label: '进程' }, { key: 'cpu.system', label: '系统' }] },
  { title: '线程', href: '#/threads', format: integer, minTop: 4, lines: [{ key: 'threads.live', label: '活动' }, { key: 'threads.daemon', label: '守护' }] },
  { title: '类', format: integer, minTop: 4, lines: [{ key: 'classes.loaded', label: '已加载' }] },
]
const SERIES = CHARTS.flatMap((c) => c.lines.map((l) => l.key))

const { data, error, readAt, refresh } = usePolling(async () => {
  const ms = rangeMs()
  const [metrics, summary] = await Promise.all([api.metrics(range.value, SERIES), api.summary()])
  return { ms, metrics, summary }
})
watch(range, refresh)

const free = (total: number | null, left: number | null) => (total === null ? '—' : `${bytes(total)}${left === null ? '' : `，空闲 ${bytes(left)}`}`)
const groups = computed(() => {
  const s = data.value?.summary
  if (!s) return []
  const { runtime: r, os, threads: t, classes: c } = s
  return [
    {
      title: '运行时',
      rows: [
        ['虚拟机', r.vm],
        ['供应商', r.vendor],
        ['Java 版本', r.javaVersion],
        ['进程名', r.name],
        ['启动时间', new Date(r.startTime).toLocaleString('zh-CN', { hour12: false })],
        ['运行时长', duration(r.uptimeMs)],
        ['进程 CPU 时间', duration(r.processCpuMs)],
        ['JIT 编译', `${r.jit ?? '—'}，总编译时间 ${duration(r.jitTimeMs)}`],
      ],
    },
    {
      title: '系统',
      rows: [
        ['操作系统', os.name],
        ['体系结构', os.arch],
        ['处理器', `${os.processors} 个`],
        ['物理内存', free(os.physicalTotal, os.physicalFree)],
        ['交换空间', os.swapTotal === 0 ? '无' : free(os.swapTotal, os.swapFree)],
        ['已提交虚拟内存', bytes(os.committedVirtual)],
      ],
    },
    {
      title: '线程和类',
      rows: [
        ['活动线程', `${t.live}，其中守护线程 ${t.daemon}`],
        ['线程峰值', integer(t.peak)],
        ['累计启动线程', integer(t.totalStarted)],
        ['当前加载的类', integer(c.loaded)],
        ['累计加载的类', integer(c.totalLoaded)],
        ['已卸载的类', integer(c.unloaded)],
        ['待终结对象', integer(s.pendingFinalization)],
      ],
    },
  ]
})
const texts = computed(() => {
  const s = data.value?.summary
  return s ? [{ title: 'VM 参数', items: s.vmArguments }, { title: '类路径', items: s.classPath }, { title: '库路径', items: s.libraryPath }] : []
})

const verboseError = ref('')
async function setVerbose(on: boolean) {
  verboseError.value = ''
  try {
    await api.setAttribute('java.lang:type=ClassLoading', 'Verbose', String(on))
  } catch (e) {
    verboseError.value = messageOf(e)
  }
  await refresh()
}
</script>

<template>
  <div class="page">
    <header class="page-head">
      <h1>概览</h1>
      <RangePicker />
      <span class="spacer" />
      <RefreshControl :read-at="readAt" @refresh="refresh" />
    </header>
    <p v-if="error" class="notice error-notice" role="alert">读取失败：{{ error }}</p>
    <div class="chart-grid">
      <LineChart v-for="c in CHARTS" :key="c.title" v-bind="c" :metrics="data?.metrics" :range-ms="data?.ms ?? rangeMs()" />
    </div>
    <section v-if="data" class="card" aria-label="VM 概要">
      <h2>VM 概要</h2>
      <div class="summary-grid">
        <div v-for="g in groups" :key="g.title">
          <h3>{{ g.title }}</h3>
          <dl>
            <template v-for="[k, v] in g.rows" :key="k"><dt>{{ k }}</dt><dd>{{ v }}</dd></template>
          </dl>
        </div>
      </div>
      <div class="actions verbose">
        <span>类加载详细输出：<strong>{{ data.summary.classes.verbose ? '已开启' : '已关闭' }}</strong></span>
        <ConfirmButton
          :key="String(data.summary.classes.verbose)"
          :label="data.summary.classes.verbose ? '关闭' : '开启'"
          :question="data.summary.classes.verbose ? '确定关闭？' : '会向主项目的标准输出打印大量内容，确定开启？'"
          :disabled="readOnly"
          :title="readOnly ? '当前是只读模式' : ''"
          @confirm="setVerbose(!data.summary.classes.verbose)"
        />
        <span v-if="verboseError" class="error" role="alert">{{ verboseError }}</span>
      </div>
      <details v-for="t in texts" :key="t.title">
        <summary>{{ t.title }} <span class="count">{{ t.items.length }} 项</span></summary>
        <TextView :text="t.items.join('\n')" :label="t.title" :wrap="false" />
      </details>
    </section>
  </div>
</template>
