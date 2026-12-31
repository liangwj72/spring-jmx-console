<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { api, loginRequired } from '../api'
import type { AttributeInfo, Input, MBeanDetail, Value } from '../api/types'
import { shortType } from '../format'
import { clock, inputFromValue, messageOf, validate } from '../inputs'
import { isIncomplete } from '../json'
import ValueInput from './ValueInput.vue'
import ValueText from './ValueText.vue'
import ValueView from './ValueView.vue'

const props = defineProps<{ mbean: MBeanDetail; readOnly: boolean }>()

interface Expanded {
  value?: Value
  error?: string
}
interface Editing {
  input: Input
  /** 开始编辑时服务器上的值，用于发现冲突 */
  original: string
  busy: boolean
  error?: string
  conflict?: boolean
}

const values = ref<Record<string, Value>>({})
/** 比较基准：用户执行操作、修改属性或手动刷新前的值 */
const baseline = ref<{ time: Date; values: Record<string, Value> } | null>(null)
const readAt = ref<Date | null>(null)
const loadError = ref('')
const expanded = reactive<Record<string, Expanded>>({})
const editing = reactive<Record<string, Editing>>({})
const filter = ref('')
const onlyChanged = ref(false)
const interval = ref(0)

let closed = false
let latest = 0

/** 读取所有属性。只用最后一次请求的结果，避免慢的旧响应覆盖新数据 */
async function read() {
  const id = ++latest
  try {
    const result = await api.readAttributes(props.mbean.name)
    if (closed || id !== latest) return
    values.value = result
    readAt.value = new Date()
    loadError.value = ''
  } catch (e) {
    if (!closed && id === latest) loadError.value = messageOf(e)
  }
  await Promise.all(Object.keys(expanded).map(load))
}

/** 把当前显示的值作为基准，之后的刷新都和它比较 */
function markBaseline() {
  if (readAt.value) baseline.value = { time: readAt.value, values: values.value }
}
/** 先取一次最新值作为基准，避免把很久以前的变化算进来 */
async function snapshot() {
  await read()
  markBaseline()
}
async function manualRefresh() {
  markBaseline()
  await read()
}
defineExpose({ read, snapshot })

const lengthOf = (v: Value) => (v.kind === 'simple' ? v.length : undefined)
const changed = computed(() => {
  const names = new Set<string>()
  if (baseline.value) {
    for (const [name, v] of Object.entries(values.value)) {
      const old = baseline.value.values[name]
      if (old && (old.kind !== v.kind || old.text !== v.text || lengthOf(old) !== lengthOf(v))) names.add(name)
    }
  }
  return names
})
const rows = computed(() => {
  const key = filter.value.trim().toLowerCase()
  return props.mbean.attributes.filter(
    (a) =>
      (!key || a.name.toLowerCase().includes(key) || a.description.toLowerCase().includes(key)) &&
      (!onlyChanged.value || changed.value.has(a.name) || editing[a.name]),
  )
})

// ---------- 展开 ----------

const canExpand = (v?: Value) => !!v && (v.kind === 'list' || v.kind === 'map' || v.kind === 'bean' || v.text.length > 60 || v.text.includes('\n'))

async function load(name: string) {
  const state = expanded[name]
  if (!state) return
  try {
    state.value = await api.readValue(props.mbean.name, name)
    state.error = undefined
  } catch (e) {
    state.error = messageOf(e)
  }
}
function toggle(name: string) {
  if (expanded[name]) delete expanded[name]
  else {
    expanded[name] = {}
    load(name)
  }
}

// ---------- 编辑 ----------

async function startEdit(a: AttributeInfo) {
  try {
    const value = await api.readValue(props.mbean.name, a.name)
    // 提交不完整的内容会丢失其余部分
    if (isIncomplete(value)) {
      loadError.value = `${a.name} 的内容太多，没有完整读取，不能在页面上编辑`
      return
    }
    editing[a.name] = { input: inputFromValue(value), original: JSON.stringify(value), busy: false }
  } catch (e) {
    loadError.value = messageOf(e)
  }
}
async function submit(a: AttributeInfo) {
  const state = editing[a.name]
  if (!state || state.busy) return
  state.error = validate(state.input, a.editor!) ?? undefined
  if (state.error) return
  state.busy = true
  try {
    if (a.readable && !state.conflict) {
      const current = await api.readValue(props.mbean.name, a.name)
      if (JSON.stringify(current) !== state.original) {
        state.conflict = true
        state.error = `编辑期间服务器上的值已变成 ${current.text}，再次提交会覆盖它`
        return
      }
    }
    await snapshot()
    await api.setAttribute(props.mbean.name, a.name, JSON.parse(JSON.stringify(state.input)))
    delete editing[a.name]
    await read()
  } catch (e) {
    state.error = messageOf(e)
  } finally {
    state.busy = false
  }
}
function editWriteOnly(a: AttributeInfo) {
  editing[a.name] = { input: '', original: '', busy: false }
}

// ---------- 自动刷新 ----------

let timer: ReturnType<typeof setInterval> | undefined
watch(interval, (seconds) => {
  clearInterval(timer)
  if (seconds) timer = setInterval(() => loginRequired.value || read(), seconds * 1000)
})
onBeforeUnmount(() => {
  closed = true
  clearInterval(timer)
})
read()
</script>

<template>
  <section class="panel" aria-label="属性">
    <header class="panel-head">
      <h2>属性 <span class="count">{{ mbean.attributes.length }}</span></h2>
      <input v-model="filter" class="search" type="search" placeholder="过滤属性" aria-label="过滤属性" />
      <span class="spacer" />
      <span class="muted time">{{ readAt ? clock(readAt) : '' }}</span>
      <select v-model.number="interval" aria-label="自动刷新">
        <option :value="0">自动刷新：关</option>
        <option :value="2">每 2 秒</option>
        <option :value="10">每 10 秒</option>
      </select>
      <button type="button" @click="manualRefresh">刷新</button>
    </header>
    <div v-if="changed.size || onlyChanged" class="notice changed-notice">
      与 {{ baseline ? clock(baseline.time) : '' }} 相比，{{ changed.size }} 个属性有变化
      <label><input v-model="onlyChanged" type="checkbox" />只看变化</label>
    </div>
    <div v-if="loadError" class="notice error-notice">{{ loadError }} <button type="button" class="link" @click="loadError = ''; read()">重新读取</button></div>

    <div class="panel-body">
      <p v-if="!mbean.attributes.length" class="empty">这个 MBean 没有属性</p>
      <p v-else-if="!rows.length" class="empty">没有匹配的属性</p>
      <div v-for="a in rows" :key="a.name" class="attr" :class="{ changed: changed.has(a.name) }" :data-attr="a.name">
        <div class="attr-row">
          <div class="attr-name" :title="a.description">
            <strong>{{ a.name }}</strong>
            <small :title="a.type">{{ shortType(a.type) }}<template v-if="a.description"> · {{ a.description }}</template></small>
          </div>
          <div class="attr-value">
            <template v-if="!a.readable"><span class="muted">只写，不可读</span></template>
            <template v-else-if="values[a.name]">
              <button v-if="canExpand(values[a.name])" type="button" class="link summary" :aria-expanded="!!expanded[a.name]" @click="toggle(a.name)">
                <span class="arrow">{{ expanded[a.name] ? '▼' : '▶' }}</span><span v-if="lengthOf(values[a.name])" class="muted">共 {{ lengthOf(values[a.name]) }} 个字符 · </span>{{ values[a.name].text }}
              </button>
              <ValueText v-else :value="values[a.name]" />
              <div v-if="changed.has(a.name)" class="old-value">原值：{{ baseline!.values[a.name].text || '""' }}</div>
            </template>
            <span v-else class="muted">…</span>
          </div>
          <div class="attr-action">
            <span v-if="!a.writable" class="muted">只读</span>
            <button v-else-if="a.editor" type="button" :disabled="readOnly || !!editing[a.name]" :title="readOnly ? '当前是只读模式' : ''" @click="a.readable ? startEdit(a) : editWriteOnly(a)">编辑</button>
            <span v-else class="muted help" tabindex="0" :title="a.notEditableReason">不可编辑 ⓘ</span>
          </div>
        </div>

        <form v-if="editing[a.name]" class="attr-detail" @submit.prevent="submit(a)">
          <ValueInput v-model="editing[a.name].input" :editor="a.editor!" :label="a.name" />
          <p v-if="editing[a.name].error" class="error" role="alert">{{ editing[a.name].error }}</p>
          <div class="actions">
            <button type="submit" class="primary" :disabled="editing[a.name].busy">{{ editing[a.name].conflict ? '仍然提交' : '提交' }}</button>
            <button type="button" :disabled="editing[a.name].busy" @click="delete editing[a.name]">取消</button>
          </div>
        </form>

        <div v-if="expanded[a.name]" class="attr-detail">
          <p v-if="expanded[a.name].error" class="error">{{ expanded[a.name].error }}</p>
          <ValueView v-else-if="expanded[a.name].value" :value="expanded[a.name].value!" />
          <p v-if="a.notEditableReason" class="muted reason">可写，但{{ a.notEditableReason }}</p>
        </div>
      </div>
    </div>
  </section>
</template>
