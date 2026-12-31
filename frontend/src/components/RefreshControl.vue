<script setup lang="ts">
import { clock } from '../inputs'
import { INTERVALS, interval } from '../polling'

defineProps<{ readAt: Date | null }>()
const emit = defineEmits<{ refresh: [] }>()
</script>

<template>
  <span class="muted time">{{ readAt ? clock(readAt) : '' }}</span>
  <select v-model.number="interval" aria-label="自动刷新">
    <option v-for="s in INTERVALS" :key="s" :value="s">{{ s ? `每 ${s} 秒` : '自动刷新：关' }}</option>
  </select>
  <button type="button" @click="emit('refresh')">刷新</button>
</template>
