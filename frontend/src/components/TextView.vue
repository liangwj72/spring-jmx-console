<script setup lang="ts">
import { useCopy } from '../clipboard'

/** 只读的长文本或 JSON，高度有上限，超出后在框内滚动 */
defineProps<{ text: string; label: string; wrap: boolean }>()
const { label: copyLabel, copy } = useCopy('复制')
</script>

<template>
  <div class="text-view">
    <textarea class="scroll" readonly spellcheck="false" rows="10" :aria-label="label" :wrap="wrap ? 'soft' : 'off'" :value="text" />
    <button type="button" @click="copy(text)">{{ copyLabel }}</button>
  </div>
</template>
