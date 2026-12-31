<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { api } from '../api'
import type { MBeanDetail, NotificationRecord } from '../api/types'
import { clock, messageOf } from '../inputs'
import SideDrawer from './SideDrawer.vue'
import ValueView from './ValueView.vue'

const props = defineProps<{ mbean: MBeanDetail; open: boolean }>()
const emit = defineEmits<{ close: [] }>()
/** 抽屉关闭时收到、还没看过的数量 */
const unread = defineModel<number>('unread', { required: true })
const subscribed = defineModel<boolean>('subscribed', { required: true })

const MAX = 200
const records = ref<NotificationRecord[]>([])
const opened = ref<number | null>(null)
const error = ref('')
/** 请求期间不禁用按钮：禁用会让它失去焦点，之后按 Esc 就不能关闭抽屉 */
const busy = ref(false)

let id = ''
let last = 0
let closed = false
let timer: ReturnType<typeof setTimeout> | undefined

async function poll() {
  const current = id
  try {
    const list = await api.pollNotifications(current, last)
    if (closed || current !== id) return
    error.value = ''
    if (list.length) {
      last = list[list.length - 1].id
      records.value = [...list.reverse(), ...records.value].slice(0, MAX)
      if (!props.open) unread.value += list.length
    }
  } catch (e) {
    if (closed || current !== id) return
    // 订阅可能因为主项目重启或长时间没有读取而失效
    id = ''
    subscribed.value = false
    error.value = `订阅已中断：${messageOf(e)}`
    return
  }
  timer = setTimeout(poll, 2000)
}
async function toggle() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    if (subscribed.value) {
      clearTimeout(timer)
      const old = id
      id = ''
      subscribed.value = false
      await api.unsubscribe(old)
    } else {
      const created = await api.subscribe(props.mbean.name)
      if (closed) return void api.unsubscribe(created)
      id = created
      last = 0
      subscribed.value = true
      poll()
    }
  } catch (e) {
    error.value = messageOf(e)
  } finally {
    busy.value = false
  }
}
watch(
  () => props.open,
  (open) => open && (unread.value = 0),
)
onBeforeUnmount(() => {
  closed = true
  clearTimeout(timer)
  if (id) api.unsubscribe(id).catch(() => {})
})
</script>

<template>
  <SideDrawer :open="open" title="通知" @close="emit('close')">
    <template #actions>
      <button type="button" :disabled="!records.length" @click="records = []">清空</button>
      <button type="button" :class="{ primary: !subscribed }" :aria-disabled="busy" @click="toggle">{{ subscribed ? '取消订阅' : '订阅' }}</button>
    </template>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="!records.length" class="muted">
      {{ subscribed ? '已订阅，等待通知。关闭这个窗口后仍会继续接收。' : '订阅后才会收到通知，之前发出的看不到。' }}
    </p>
    <div v-for="r in records" :key="r.id" class="notification">
      <button type="button" class="op-head" :aria-expanded="opened === r.id" @click="opened = opened === r.id ? null : r.id">
        <span class="arrow">{{ opened === r.id ? '▼' : '▶' }}</span>
        <span>{{ r.message || '（无内容）' }}<small>{{ r.type }}</small></span>
        <span class="muted">{{ clock(new Date(r.time)) }}</span>
      </button>
      <div v-if="opened === r.id" class="notification-detail">
        <p><span class="muted">序号</span> {{ r.sequence }}</p>
        <p><span class="muted">来源</span> {{ r.source }}</p>
        <p v-if="!r.userData" class="muted">没有附加数据</p>
        <template v-else>
          <p class="muted">附加数据</p>
          <ValueView :value="r.userData" />
        </template>
      </div>
    </div>
    <details>
      <summary>可能收到的通知类型</summary>
      <table class="value-table">
        <thead><tr><th>类型</th><th>说明</th></tr></thead>
        <tbody>
          <tr v-for="n in mbean.notifications" :key="n.types.join()"><td>{{ n.types.join('、') }}</td><td>{{ n.description }}</td></tr>
        </tbody>
      </table>
    </details>
  </SideDrawer>
</template>
