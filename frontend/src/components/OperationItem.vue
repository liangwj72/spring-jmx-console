<script setup lang="ts">
import { computed, ref, shallowRef } from 'vue'
import { api } from '../api'
import type { Input, OperationInfo, Value } from '../api/types'
import { shortType } from '../format'
import { clock, emptyInput, messageOf, validate } from '../inputs'
import { describeResult } from '../json'
import { useCopy } from '../clipboard'
import ResultDialog from './ResultDialog.vue'
import ValueInput from './ValueInput.vue'
import ValueText from './ValueText.vue'

const props = defineProps<{ mbean: string; operation: OperationInfo; readOnly: boolean; before: () => Promise<void> }>()
const emit = defineEmits<{ done: [] }>()

const open = ref(false)
const args = shallowRef<Input[]>(props.operation.parameters.map((p) => (p.editor ? emptyInput(p.editor) : null)))
const setArg = (i: number, v: Input) => (args.value = args.value.map((x, k) => (k === i ? v : x)))
const errors = ref<(string | null)[]>([])
const running = ref(false)
/** 每个操作第一次执行时确认，之后可以连续测试 */
const confirming = ref(false)
const confirmed = ref(false)
const result = shallowRef<{ time: Date; durationMs?: number; value?: Value; error?: string } | null>(null)

const unsupported = props.operation.parameters.filter((p) => !p.editor)
const blocked = computed(() => {
  if (unsupported.length) return `不能执行：参数 ${unsupported.map((p) => `${p.name}（${shortType(p.type)}）`).join('、')} 的类型无法在页面上输入`
  return props.readOnly ? '当前是只读模式，不能执行操作' : ''
})

const shortTypes = props.operation.parameters.map((p) => shortType(p.type))
const signature = `${props.operation.name}(${shortTypes.join(', ')})`
const output = computed(() => (result.value?.value ? describeResult(result.value.value) : null))
const dialogOpen = ref(false)
const { label: copyLabel, copy } = useCopy('复制')

async function submit() {
  if (running.value || blocked.value) return
  errors.value = props.operation.parameters.map((p, i) => validate(args.value[i], p.editor!))
  if (errors.value.some(Boolean)) return
  if (!confirmed.value && !confirming.value) {
    confirming.value = true
    return
  }
  confirming.value = false
  confirmed.value = true
  running.value = true
  try {
    await props.before()
    const types = props.operation.parameters.map((p) => p.type)
    const r = await api.invoke(props.mbean, props.operation.name, types, args.value)
    result.value = { time: new Date(), ...r }
    dialogOpen.value = !!output.value?.large
  } catch (e) {
    result.value = { time: new Date(), error: messageOf(e) }
  } finally {
    running.value = false
    emit('done') // 失败的操作也可能已经改变了一部分数据
  }
}
</script>

<template>
  <div class="op" :data-op="operation.name + '(' + shortTypes.join() + ')'">
    <button type="button" class="op-head" :aria-expanded="open" @click="open = !open">
      <span class="arrow">{{ open ? '▼' : '▶' }}</span>
      <span>
        <strong>{{ operation.name }}</strong><span class="muted">({{ shortTypes.join(', ') }}) : {{ shortType(operation.returnType) }}</span>
        <small v-if="operation.description">{{ operation.description }}</small>
      </span>
      <span v-if="unsupported.length" class="muted">不能执行</span>
      <span v-else-if="running" class="muted">执行中…</span>
      <span v-else-if="!open && result" :class="result.error ? 'error' : 'ok'">{{ result.error ? '✕' : '✓' }}</span>
    </button>
    <form v-if="open" class="op-body" @submit.prevent="submit">
      <div v-for="(p, i) in operation.parameters" :key="i" class="param">
        <div class="param-name">
          <strong>{{ p.name }}</strong>
          <small :title="p.type">{{ shortType(p.type) }}<template v-if="p.description"> · {{ p.description }}</template></small>
        </div>
        <div>
          <ValueInput v-if="p.editor" :model-value="args[i]" :editor="p.editor" :label="p.name" @update:model-value="setArg(i, $event)" />
          <span v-else class="muted">{{ shortType(p.type) }} 类型无法输入</span>
          <p v-if="errors[i]" class="error" role="alert">{{ errors[i] }}</p>
        </div>
      </div>
      <p v-if="blocked" class="blocked">{{ blocked }}</p>
      <div class="actions">
        <template v-if="confirming">
          <span>会直接作用于正在运行的应用，确定执行？</span>
          <button type="submit" class="primary">确定执行</button>
          <button type="button" @click="confirming = false">取消</button>
        </template>
        <button v-else type="submit" class="primary" :disabled="!!blocked || running">{{ running ? '执行中…' : '执行' }}</button>
      </div>
      <div v-if="result" class="result" :class="{ failed: result.error }" aria-live="polite">
        <div class="result-head">
          <strong>{{ result.error ? '✕ 执行失败' : result.value ? '✓ 执行成功' : '✓ 执行成功，无返回值' }}</strong>
          <span class="muted">{{ clock(result.time) }}<template v-if="result.durationMs !== undefined"> · {{ result.durationMs }} ms</template></span>
        </div>
        <p v-if="result.error" class="error full-text">{{ result.error }}</p>
        <template v-else-if="output">
          <p v-if="output.large" class="ellipsis">{{ result.value!.text }}</p>
          <p v-else class="full-text"><ValueText :value="result.value!" /></p>
          <div class="actions">
            <button v-if="output.large" type="button" @click="dialogOpen = true">查看结果</button>
            <button type="button" @click="copy(output.text)">{{ copyLabel }}</button>
          </div>
        </template>
      </div>
    </form>
    <ResultDialog
      v-if="dialogOpen && output && result"
      :title="signature"
      :subtitle="`${clock(result.time)} · ${result.durationMs} ms`"
      :text="output.text"
      :incomplete="output.incomplete"
      @close="dialogOpen = false"
    />
  </div>
</template>
