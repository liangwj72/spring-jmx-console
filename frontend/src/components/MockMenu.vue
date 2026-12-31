<script setup lang="ts">
import { mockSession } from '../api/mock'
import { expireLogin } from '../api/mock-login'

/** 切换模拟后端的状态。只在使用模拟数据时加载，不会打包进 jar */
const emit = defineEmits<{ change: [] }>()

function toggle(key: 'readOnly' | 'springJmxEnabled') {
  mockSession[key] = !mockSession[key]
  emit('change')
}
function toggleRequestLog() {
  mockSession.requestLogUnavailable = mockSession.requestLogUnavailable ? null : '配置中已关闭接口记录（spring-jmx-console.request-log.enabled=false）'
  emit('change')
}
</script>

<template>
  <details class="demo">
    <summary>模拟数据</summary>
    <label><input type="checkbox" :checked="mockSession.readOnly" @change="toggle('readOnly')" />只读模式</label>
    <label><input type="checkbox" :checked="!mockSession.springJmxEnabled" @change="toggle('springJmxEnabled')" />未开启 JMX</label>
    <label><input type="checkbox" :checked="!!mockSession.requestLogUnavailable" @change="toggleRequestLog" />关闭接口记录</label>
    <button type="button" @click="expireLogin">让登录过期</button>
  </details>
</template>
