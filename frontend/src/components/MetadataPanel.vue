<script setup lang="ts">
import type { MBeanDetail } from '../api/types'
import SideDrawer from './SideDrawer.vue'

defineProps<{ mbean: MBeanDetail; open: boolean }>()
const emit = defineEmits<{ close: [] }>()
const format = (d: Record<string, string>) => Object.entries(d).map(([k, v]) => `${k}=${v}`).join('\n') || '—'
</script>

<template>
  <SideDrawer :open="open" title="元数据" @close="emit('close')">
    <h3>MBean</h3>
    <table class="value-table">
      <tbody>
        <tr><th scope="row">ObjectName</th><td>{{ mbean.name }}</td></tr>
        <tr><th scope="row">类名</th><td>{{ mbean.className }}</td></tr>
        <tr><th scope="row">说明</th><td>{{ mbean.description }}</td></tr>
        <tr><th scope="row">Descriptor</th><td class="descriptor">{{ format(mbean.descriptor) }}</td></tr>
      </tbody>
    </table>
    <template v-if="mbean.attributes.length">
      <h3>属性</h3>
      <table class="value-table">
        <thead><tr><th>名称</th><th>类型</th><th>访问</th><th>Descriptor</th></tr></thead>
        <tbody>
          <tr v-for="a in mbean.attributes" :key="a.name">
            <td>{{ a.name }}</td>
            <td>{{ a.type }}</td>
            <td>{{ a.readable ? (a.writable ? '读写' : '只读') : '只写' }}</td>
            <td class="descriptor">{{ format(a.descriptor) }}</td>
          </tr>
        </tbody>
      </table>
    </template>
    <template v-if="mbean.operations.length">
      <h3>操作</h3>
      <table class="value-table">
        <thead><tr><th>签名</th><th>返回</th><th>影响</th><th>Descriptor</th></tr></thead>
        <tbody>
          <tr v-for="(o, i) in mbean.operations" :key="i">
            <td>{{ o.name }}({{ o.parameters.map((p) => `${p.type} ${p.name}`).join(', ') }})</td>
            <td>{{ o.returnType }}</td>
            <td>{{ o.impact }}</td>
            <td class="descriptor">{{ format(o.descriptor) }}</td>
          </tr>
        </tbody>
      </table>
    </template>
  </SideDrawer>
</template>
