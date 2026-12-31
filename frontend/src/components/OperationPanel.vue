<script setup lang="ts">
import { computed, ref } from 'vue'
import type { MBeanDetail, OperationInfo } from '../api/types'
import OperationItem from './OperationItem.vue'

const props = defineProps<{ mbean: MBeanDetail; readOnly: boolean; before: () => Promise<void> }>()
const emit = defineEmits<{ done: [] }>()

const filter = ref('')
const matches = (o: OperationInfo) => {
  const key = filter.value.trim().toLowerCase()
  return !key || o.name.toLowerCase().includes(key) || o.description.toLowerCase().includes(key)
}
const none = computed(() => !props.mbean.operations.some(matches))
</script>

<template>
  <section class="panel" aria-label="操作">
    <header class="panel-head">
      <h2>操作 <span class="count">{{ mbean.operations.length }}</span></h2>
      <input v-model="filter" class="search" type="search" placeholder="过滤操作" aria-label="过滤操作" />
    </header>
    <div class="panel-body">
      <p v-if="none" class="empty">没有匹配的操作</p>
      <!-- 用 v-show：过滤时不丢失已填的参数和结果 -->
      <OperationItem
        v-for="(o, i) in mbean.operations"
        v-show="matches(o)"
        :key="i"
        :mbean="mbean.name"
        :operation="o"
        :read-only="readOnly"
        :before="before"
        @done="emit('done')"
      />
    </div>
  </section>
</template>
