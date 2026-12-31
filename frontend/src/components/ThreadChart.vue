<script setup lang="ts">
import { watch } from 'vue'
import { api } from '../api'
import { integer } from '../format'
import { range, rangeMs, usePolling } from '../polling'
import LineChart from './LineChart.vue'
import RangePicker from './RangePicker.vue'

const LINES = [
  { key: 'threads.live', label: '活动' },
  { key: 'threads.daemon', label: '守护' },
]
const { data, error, refresh } = usePolling(async () => {
  const ms = rangeMs()
  return { ms, metrics: await api.metrics(range.value, LINES.map((l) => l.key)) }
})
watch(range, refresh)
</script>

<template>
  <LineChart title="线程数" :metrics="data?.metrics" :lines="LINES" :range-ms="data?.ms ?? rangeMs()" :format="integer" :min-top="4" :height="130">
    <span v-if="error" class="error">读取失败：{{ error }}</span>
    <span class="spacer" />
    <RangePicker />
  </LineChart>
</template>
