<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { api } from '../api'
import type { ThreadDetail, ThreadList } from '../api/types'
import { duration, integer } from '../format'
import { clock, messageOf } from '../inputs'
import TextView from './TextView.vue'

/** 不跟随列表自动刷新，避免看堆栈时内容突然变化 */
const props = defineProps<{ id: number; list?: ThreadList }>()

const detail = ref<ThreadDetail>()
const missing = ref(false)
const error = ref('')
let latest = 0
async function load() {
  const id = ++latest
  try {
    const result = await api.thread(props.id)
    if (id !== latest) return
    error.value = ''
    missing.value = !result
    // 结束后保留最后一次的内容
    if (result) detail.value = result
  } catch (e) {
    if (id === latest) error.value = messageOf(e)
  }
}
load()

// 列表比详情新，并且其中已经没有这个线程
const ended = computed(() => missing.value || (!!detail.value && !!props.list && props.list.time > detail.value.time && !props.list.threads.some((t) => t.id === props.id)))
watch(() => props.id, load)
</script>

<template>
  <section class="panel" aria-label="线程详情">
    <header class="panel-head">
      <h2 class="ellipsis" :title="detail?.name">{{ detail?.name ?? `线程 ${id}` }}</h2>
      <span class="spacer" />
      <span v-if="detail" class="muted time">{{ clock(new Date(detail.time)) }}</span>
      <button type="button" :disabled="ended" @click="load">刷新详情</button>
    </header>
    <p v-if="error" class="notice error-notice" role="alert">读取失败：{{ error }}</p>
    <p v-if="ended" class="notice warn-notice" role="status">{{ detail ? '线程已结束，下面是最后一次读取的内容' : '线程不存在或已结束' }}</p>
    <div v-if="detail" class="panel-body thread-detail">
      <dl>
        <dt>状态</dt>
        <dd><span class="thread-state" :class="detail.state">{{ detail.state }}</span>{{ detail.daemon ? ' · 守护线程' : '' }} · 编号 {{ detail.id }}</dd>
        <template v-if="detail.waitingFor">
          <dt>等待</dt>
          <dd>{{ detail.waitingFor.lock }}</dd>
          <template v-if="detail.waitingFor.ownerId !== null">
            <dt>持有者</dt>
            <dd><a :href="`#/threads?id=${detail.waitingFor.ownerId}`">{{ detail.waitingFor.ownerName }}</a></dd>
          </template>
        </template>
        <dt>已持有的锁</dt>
        <dd>{{ detail.heldLocks.join('\n') || '无' }}</dd>
        <dt>次数</dt>
        <dd>阻塞 {{ integer(detail.blockedCount) }} 次 · 等待 {{ integer(detail.waitedCount) }} 次</dd>
        <dt>累计 CPU 时间</dt>
        <dd>{{ duration(detail.cpuMs) }}</dd>
      </dl>
      <h3>堆栈</h3>
      <TextView v-if="detail.stack" :text="detail.stack" label="堆栈" :wrap="false" />
      <p v-else class="muted">这个线程没有 Java 堆栈</p>
    </div>
  </section>
</template>
