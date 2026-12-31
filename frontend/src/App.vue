<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { api } from './api'
import { mockSession } from './api/mock'
import type { MBeanSummary, Session } from './api/types'
import { messageOf } from './inputs'
import MBeanList from './components/MBeanList.vue'
import MBeanWorkspace from './components/MBeanWorkspace.vue'

const session = ref<Session>()
const mbeans = ref<MBeanSummary[]>([])
const error = ref('')
const loading = ref(false)

// 地址：#/mbeans?q=搜索词 是列表，#/mbeans?name=名称 是详情
const selected = ref('')
const filter = ref('')
const listHref = computed(() => '#/mbeans' + (filter.value ? '?q=' + encodeURIComponent(filter.value) : ''))

function readHash() {
  const query = new URLSearchParams(location.hash.split('?')[1] ?? '')
  selected.value = query.get('name') ?? ''
  // 进入详情时保留搜索词，返回列表时还能用
  if (!selected.value) filter.value = query.get('q') ?? ''
}
// 输入时只替换当前地址，不为每个字符增加一条浏览历史
watch(filter, () => {
  if (!selected.value) history.replaceState(null, '', listHref.value)
})

async function load() {
  error.value = ''
  loading.value = true
  try {
    ;[session.value, mbeans.value] = await Promise.all([api.session(), api.listMBeans()])
  } catch (e) {
    error.value = messageOf(e)
  } finally {
    loading.value = false
  }
}
readHash()
onMounted(() => {
  window.addEventListener('hashchange', readHash)
  load()
})

// 仅用于演示：切换模拟后端的状态
function demoToggle(key: 'readOnly' | 'springJmxEnabled') {
  mockSession[key] = !mockSession[key]
  load()
}
</script>

<template>
  <header class="top">
    <strong>JMX Console</strong>
    <template v-if="session">
      <span>{{ session.application }}</span>
      <span class="muted">{{ session.host }} · 进程 {{ session.pid }}</span>
      <span v-if="session.readOnly" class="tag">只读模式</span>
    </template>
    <span class="spacer" />
    <span v-if="session" class="demo">
      模拟数据：
      <label><input type="checkbox" :checked="session.readOnly" @change="demoToggle('readOnly')" />只读模式</label>
      <label><input type="checkbox" :checked="!session.springJmxEnabled" @change="demoToggle('springJmxEnabled')" />未开启 JMX</label>
    </span>
  </header>
  <div v-if="session && !session.springJmxEnabled" class="notice warn-notice">
    看不到项目自己的 MBean？主项目没有开启 JMX，请在 application.yml 中设置 <code>spring.jmx.enabled=true</code> 后重启。
  </div>
  <div v-if="error" class="notice error-notice">{{ error }} <button type="button" class="link" @click="load">重试</button></div>
  <main v-if="session">
    <!-- 列表保留状态；详情的 key 变化时重建，避免上一个 MBean 的状态残留。注释不能写在 KeepAlive 里面 -->
    <KeepAlive include="MBeanList">
      <MBeanWorkspace v-if="selected" :key="selected + session.springJmxEnabled" :name="selected" :read-only="session.readOnly" :back-href="listHref" />
      <MBeanList v-else v-model:filter="filter" :mbeans="mbeans" :loading="loading" />
    </KeepAlive>
  </main>
</template>
