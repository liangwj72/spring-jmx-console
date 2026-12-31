<script setup lang="ts">
import { RANGES, range } from '../polling'
</script>

<template>
  <div class="segmented" role="group" aria-label="时间范围">
    <button v-for="r in RANGES" :key="r.value" type="button" :aria-pressed="range === r.value" @click="range = r.value">{{ r.label }}</button>
  </div>
</template>
