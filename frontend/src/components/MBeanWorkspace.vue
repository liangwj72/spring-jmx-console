<script setup lang="ts">
import { onBeforeUnmount, ref } from 'vue'
import { api } from '../api'
import type { MBeanDetail } from '../api/types'
import { useCopy } from '../clipboard'
import { messageOf } from '../inputs'
import AttributePanel from './AttributePanel.vue'
import MetadataPanel from './MetadataPanel.vue'
import NotificationPanel from './NotificationPanel.vue'
import OperationPanel from './OperationPanel.vue'

const props = defineProps<{ name: string; readOnly: boolean; backHref: string }>()

const mbean = ref<MBeanDetail>()
const error = ref('')
const attributes = ref<InstanceType<typeof AttributePanel>>()
const { label: copyLabel, copy } = useCopy('复制名称')
const drawer = ref<'' | 'notifications' | 'metadata'>('')
const unread = ref(0)
const subscribed = ref(false)
const toggleDrawer = (name: 'notifications' | 'metadata') => (drawer.value = drawer.value === name ? '' : name)

async function load() {
  error.value = ''
  try {
    mbean.value = await api.getMBean(props.name)
  } catch (e) {
    error.value = messageOf(e)
  }
}
load()

// ---------- 操作前后刷新属性 ----------

let timer: ReturnType<typeof setTimeout> | undefined
async function before() {
  clearTimeout(timer)
  await attributes.value?.snapshot()
}
function done() {
  attributes.value?.read()
  // 异步操作可能稍后才生效，所以再读一次
  clearTimeout(timer)
  timer = setTimeout(() => attributes.value?.read(), 2000)
}
onBeforeUnmount(() => clearTimeout(timer))

// ---------- 拖动分隔线 ----------

const KEY = 'jmx-console.split'
const clamp = (n: number) => Math.min(75, Math.max(25, n))
const split = ref(clamp(Number(localStorage.getItem(KEY)) || 55))
const container = ref<HTMLElement>()
function setSplit(n: number) {
  split.value = clamp(n)
  localStorage.setItem(KEY, String(split.value))
}
function drag(e: PointerEvent) {
  const target = e.currentTarget as HTMLElement
  target.setPointerCapture(e.pointerId)
  target.onpointermove = (m) => {
    const box = container.value!.getBoundingClientRect()
    setSplit(((m.clientX - box.left) / box.width) * 100)
  }
  target.onpointerup = target.onpointercancel = () => (target.onpointermove = null)
}
</script>

<template>
  <div class="workspace">
    <a class="back" :href="backHref">‹ MBean 列表</a>
    <p v-if="error" class="empty error">{{ error }} <button type="button" @click="load">重试</button></p>
    <template v-else-if="mbean">
      <header class="mbean-head">
        <h1>{{ mbean.name }}</h1>
        <button type="button" @click="copy(name)">{{ copyLabel }}</button>
        <span class="spacer" />
        <button
          type="button"
          :disabled="!mbean.notifications.length"
          :title="mbean.notifications.length ? '' : '这个 MBean 不支持通知'"
          :aria-expanded="drawer === 'notifications'"
          @click="toggleDrawer('notifications')"
        >
          通知<template v-if="subscribed"> · 已订阅</template><span v-if="unread" class="badge">{{ unread }}</span>
        </button>
        <button type="button" :aria-expanded="drawer === 'metadata'" @click="toggleDrawer('metadata')">元数据</button>
        <p class="muted">{{ mbean.description }} · {{ mbean.className }}</p>
      </header>
      <div ref="container" class="columns">
        <AttributePanel ref="attributes" :mbean="mbean" :read-only="readOnly" :style="mbean.operations.length ? { flex: `0 0 ${split}%` } : { flex: 1 }" />
        <template v-if="mbean.operations.length">
          <div
            class="splitter"
            role="separator"
            aria-orientation="vertical"
            aria-label="调整属性和操作的宽度"
            :aria-valuenow="Math.round(split)"
            tabindex="0"
            @pointerdown="drag"
            @keydown.left.prevent="setSplit(split - 2)"
            @keydown.right.prevent="setSplit(split + 2)"
          />
          <OperationPanel :mbean="mbean" :read-only="readOnly" :before="before" @done="done" />
        </template>
      </div>
      <!-- 抽屉关闭后仍保持订阅，离开这个 MBean 时才取消 -->
      <NotificationPanel v-if="mbean.notifications.length" v-model:unread="unread" v-model:subscribed="subscribed" :mbean="mbean" :open="drawer === 'notifications'" @close="drawer = ''" />
      <MetadataPanel :mbean="mbean" :open="drawer === 'metadata'" @close="drawer = ''" />
    </template>
  </div>
</template>
