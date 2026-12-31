<script setup lang="ts">
import type { Value } from '../api/types'
defineProps<{ value: Value }>()
</script>

<template>
  <span v-if="value.kind === 'null'" class="muted">null</span>
  <span v-else-if="value.kind === 'error'" class="error">读取失败：{{ value.text }}</span>
  <span v-else-if="value.text === ''" class="muted">""（空字符串）</span>
  <span v-else>{{ value.text }}</span>
</template>
