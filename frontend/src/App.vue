<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { api, loginRequired } from './api'
import { mockSession } from './api/mock'
import { MOCK_PASSWORD, MOCK_USER, expireLogin } from './api/mock-login'
import { ApiError, type MBeanSummary, type Session } from './api/types'
import { messageOf } from './inputs'
import LoginDialog from './components/LoginDialog.vue'
import LoginForm from './components/LoginForm.vue'
import MBeanList from './components/MBeanList.vue'
import MBeanWorkspace from './components/MBeanWorkspace.vue'
import MemoryPage from './components/MemoryPage.vue'
import OverviewPage from './components/OverviewPage.vue'
import RequestPage from './components/RequestPage.vue'
import ThreadPage from './components/ThreadPage.vue'

const session = ref<Session>()
/** 没有登录。地址不变，登录后直接显示原来要打开的页面 */
const signedOut = ref(false)
const mbeans = ref<MBeanSummary[]>([])
const error = ref('')
const loading = ref(false)

// 地址：#/ 概览，#/memory 内存，#/threads?id=编号 线程，
// #/requests 接口记录，过滤条件由页面自己读写，
// #/mbeans?q=搜索词 是 MBean 列表，#/mbeans?name=名称 是详情
type Page = 'overview' | 'memory' | 'threads' | 'mbeans' | 'requests'
const page = ref<Page>('overview')
const thread = ref<number | null>(null)
const selected = ref('')
const filter = ref('')
const listHref = computed(() => '#/mbeans' + (filter.value ? '?q=' + encodeURIComponent(filter.value) : ''))
const nav = computed<{ page: Page; label: string; href: string }[]>(() => [
  { page: 'overview', label: '概览', href: '#/' },
  { page: 'memory', label: '内存', href: '#/memory' },
  { page: 'threads', label: '线程', href: '#/threads' },
  { page: 'mbeans', label: 'MBean', href: listHref.value },
  ...(session.value?.requestLogUnavailable === null ? [{ page: 'requests' as const, label: '接口记录', href: '#/requests' }] : []),
])

function readHash() {
  const [path, search] = location.hash.split('?')
  const query = new URLSearchParams(search ?? '')
  const name = path.replace(/^#\/?/, '')
  page.value = name === 'memory' || name === 'threads' || name === 'mbeans' || name === 'requests' ? name : 'overview'
  const id = query.get('id')
  thread.value = page.value === 'threads' && id && /^\d+$/.test(id) ? Number(id) : null
  // 离开 MBean 页面时保留搜索词，返回列表时还能用
  if (page.value !== 'mbeans') return
  selected.value = query.get('name') ?? ''
  if (!selected.value) filter.value = query.get('q') ?? ''
}
// 输入时只替换当前地址，不为每个字符增加一条浏览历史
watch(filter, () => {
  if (page.value === 'mbeans' && !selected.value) history.replaceState(null, '', listHref.value)
})

async function load() {
  error.value = ''
  loading.value = true
  try {
    // 先确认已登录，再读取其他数据
    session.value = await api.session()
    signedOut.value = false
    mbeans.value = await api.listMBeans()
  } catch (e) {
    if (e instanceof ApiError && e.code === 'UNAUTHORIZED') signedOut.value = true
    else error.value = messageOf(e)
  } finally {
    loading.value = false
  }
}
readHash()
onMounted(() => {
  window.addEventListener('hashchange', readHash)
  load()
})

async function logout() {
  try {
    await api.logout()
    // 重新加载，清除页面中的全部数据
    history.replaceState(null, '', '#/')
    location.reload()
  } catch (e) {
    error.value = `退出失败：${messageOf(e)}`
  }
}

function demoRequestLog() {
  mockSession.requestLogUnavailable = mockSession.requestLogUnavailable ? null : '配置中已关闭接口记录（spring-jmx-console.request-log.enabled=false）'
  load()
}
// 仅用于演示：切换模拟后端的状态
function demoToggle(key: 'readOnly' | 'springJmxEnabled') {
  mockSession[key] = !mockSession[key]
  load()
}
</script>

<template>
  <header class="top">
    <strong>JMX Console</strong>
    <nav v-if="session" aria-label="页面">
      <a v-for="n in nav" :key="n.page" :href="n.href" :aria-current="page === n.page ? 'page' : undefined">{{ n.label }}</a>
    </nav>
    <template v-if="session">
      <span>{{ session.application }}</span>
      <span class="muted">{{ session.host }} · 进程 {{ session.pid }}</span>
      <span v-if="session.readOnly" class="tag">只读模式</span>
    </template>
    <span class="spacer" />
    <details v-if="session" class="demo">
      <summary>模拟数据</summary>
      <label><input type="checkbox" :checked="session.readOnly" @change="demoToggle('readOnly')" />只读模式</label>
      <label><input type="checkbox" :checked="!session.springJmxEnabled" @change="demoToggle('springJmxEnabled')" />未开启 JMX</label>
      <label><input type="checkbox" :checked="!!session.requestLogUnavailable" @change="demoRequestLog" />关闭接口记录</label>
      <button type="button" @click="expireLogin">让登录过期</button>
    </details>
    <template v-if="session">
      <span class="muted">{{ session.user }}</span>
      <button type="button" @click="logout">退出</button>
    </template>
  </header>
  <div v-if="page === 'mbeans' && session && !session.springJmxEnabled" class="notice warn-notice">
    看不到项目自己的 MBean？主项目没有开启 JMX，请在 application.yml 中设置 <code>spring.jmx.enabled=true</code> 后重启。
  </div>
  <div v-if="error" class="notice error-notice">{{ error }} <button type="button" class="link" @click="load">重试</button></div>
  <main v-if="signedOut" class="login-page">
    <section class="card">
      <h1>登录</h1>
      <LoginForm @done="load" />
      <p class="muted">模拟数据的账号和密码：{{ MOCK_USER }} / {{ MOCK_PASSWORD }}</p>
    </section>
  </main>
  <main v-else-if="session">
    <!-- 列表保留状态；详情的 key 变化时重建，避免上一个 MBean 的状态残留。注释不能写在 KeepAlive 里面 -->
    <KeepAlive include="MBeanList">
      <OverviewPage v-if="page === 'overview'" :read-only="session.readOnly" />
      <MemoryPage v-else-if="page === 'memory'" :read-only="session.readOnly" />
      <ThreadPage v-else-if="page === 'threads'" :selected="thread" />
      <p v-else-if="page === 'requests' && session.requestLogUnavailable" class="empty">接口记录不可用：{{ session.requestLogUnavailable }}</p>
      <RequestPage v-else-if="page === 'requests'" :read-only="session.readOnly" />
      <MBeanWorkspace v-else-if="selected" :key="selected + session.springJmxEnabled" :name="selected" :read-only="session.readOnly" :back-href="listHref" />
      <MBeanList v-else v-model:filter="filter" :mbeans="mbeans" :loading="loading" />
    </KeepAlive>
  </main>
  <LoginDialog v-if="loginRequired && session" :user="session.user" />
</template>
