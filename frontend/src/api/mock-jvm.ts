/** 模拟的 JVM：打开页面时先生成过去 24 小时的采样，之后随时间继续变化 */
import type { Api, Deadlock, MemoryArea, Range, ThreadDetail, ThreadState, ThreadSummary } from './types'

const MB = 1024 * 1024
const SECOND = 1000
const MINUTE = 60 * SECOND
const HOUR = 60 * MINUTE
const FINE = 5 * SECOND
const HEAP_MAX = 6144 * MB
const PROCESSORS = 8
const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))

const loadedAt = Date.now()
const startTime = loadedAt - 26 * HOUR
/** 这段时间没有采样，例如容器被暂停，用来检查曲线会断开 */
const gap = [loadedAt - 3 * HOUR, loadedAt - 3 * HOUR + 25 * MINUTE]

// ---------- 内存、GC、CPU ----------

const state = {
  eden: 20 * MB,
  survivor: 6 * MB,
  old: 98 * MB,
  survivorAfterGc: 6 * MB,
  oldAfterGc: 98 * MB,
  young: { count: 0, timeMs: 0 },
  full: { count: 0, timeMs: 0 },
}
const EDEN_SIZE = 96 * MB
const heapUsed = () => state.eden + state.survivor + state.old
const metaspace = (t: number) => (58 + 6 * (1 - Math.exp(-(t - startTime) / HOUR))) * MB
const codeCache = (t: number) => (18 + 9 * (1 - Math.exp(-(t - startTime) / (3 * HOUR)))) * MB
const classes = (t: number) => Math.round(12304 - 2600 * Math.exp(-(t - startTime) / (2 * HOUR)))
const wave = (t: number, period: number) => Math.sin((t / period) * 2 * Math.PI)

function advance() {
  state.eden += (5 + 5 * Math.random()) * MB
  if (state.eden <= EDEN_SIZE) return
  state.eden = 2 * MB
  state.survivor = state.survivorAfterGc = (4 + 6 * Math.random()) * MB
  state.old += 0.8 * MB
  state.young.count++
  state.young.timeMs += Math.round(5 + 8 * Math.random())
  if (state.old > 170 * MB) state.old = state.oldAfterGc = (92 + 10 * Math.random()) * MB
}

function areas(t: number): MemoryArea[] {
  const pool = (name: string, kind: MemoryArea['kind'], used: number, committed: number, max: number | null, afterGc: number | null, threshold: number | null = null): MemoryArea => ({
    id: `pool:${name}`,
    name,
    kind,
    used: Math.round(used),
    committed: Math.max(Math.round(used), committed * MB),
    max,
    threshold,
    afterGc: afterGc === null ? null : Math.round(afterGc),
  })
  const total = (id: 'heap' | 'nonHeap', name: string, pools: MemoryArea[], max: number | null): MemoryArea => ({
    id,
    name,
    kind: id,
    used: pools.reduce((n, p) => n + p.used, 0),
    committed: pools.reduce((n, p) => n + p.committed, 0),
    max,
    threshold: null,
    afterGc: null,
  })
  const heap = [
    pool('G1 Eden Space', 'heap', state.eden, 104, null, 0),
    pool('G1 Survivor Space', 'heap', state.survivor, 12, null, state.survivorAfterGc),
    pool('G1 Old Gen', 'heap', state.old, 200, HEAP_MAX, state.oldAfterGc),
  ]
  const nonHeap = [
    // 唯一设置了阈值的内存池，已经超过
    pool('Metaspace', 'nonHeap', metaspace(t), 66, null, null, 60 * MB),
    pool('Compressed Class Space', 'nonHeap', metaspace(t) * 0.12, 9, 1024 * MB, null),
    pool('CodeCache', 'nonHeap', codeCache(t), 30, 240 * MB, null),
  ]
  return [total('heap', '堆', heap, HEAP_MAX), ...heap, total('nonHeap', '非堆', nonHeap, null), ...nonHeap]
}

// ---------- 线程 ----------

interface MockThread {
  id: number
  name: string
  state: ThreadState
  daemon: boolean
  /** 占用一个核心的比例 */
  load: number
  start: number
  waitingFor?: ThreadDetail['waitingFor']
  heldLocks?: string[]
  stack: string[]
}

const PARK = ['java.base@17.0.12/jdk.internal.misc.Unsafe.park(Native Method)', 'java.base@17.0.12/java.util.concurrent.locks.LockSupport.park(LockSupport.java:341)']
const POOL = ['java.base@17.0.12/java.util.concurrent.ThreadPoolExecutor.getTask(ThreadPoolExecutor.java:1062)', 'java.base@17.0.12/java.util.concurrent.ThreadPoolExecutor.runWorker(ThreadPoolExecutor.java:1122)', 'java.base@17.0.12/java.lang.Thread.run(Thread.java:840)']
const ORDER = 'demo.order.OrderLock@1a2b3c4d'
const STOCK = 'demo.stock.StockLock@5e6f7a8b'
const ORDER_WORKER = 41
const STOCK_WORKER = 42

const fixed: MockThread[] = []
function thread(id: number, name: string, state: ThreadState, stack: string[], more: Partial<MockThread> = {}) {
  fixed.push({ id, name, state, daemon: true, load: 0, start: startTime, stack, ...more })
}
thread(1, 'main', 'TIMED_WAITING', ['java.base@17.0.12/java.lang.Thread.sleep(Native Method)', 'org.apache.catalina.core.StandardServer.await(StandardServer.java:520)'], { daemon: false })
thread(9, 'Reference Handler', 'RUNNABLE', ['java.base@17.0.12/java.lang.ref.Reference.waitForReferencePendingList(Native Method)'])
thread(10, 'Finalizer', 'WAITING', ['java.base@17.0.12/java.lang.Object.wait(Native Method)', 'java.base@17.0.12/java.lang.ref.Finalizer$FinalizerThread.run(Finalizer.java:172)'])
thread(11, 'Signal Dispatcher', 'RUNNABLE', [])
for (let i = 1; i <= 10; i++) {
  const blocked = i === 3
  thread(20 + i, `http-nio-8080-exec-${i}`, blocked ? 'BLOCKED' : 'WAITING', blocked ? ['demo.order.OrderService.submit(OrderService.java:58)', `- 等待锁 <${ORDER}>`, 'demo.api.OrderController.create(OrderController.java:31)', ...POOL.slice(-1)] : [...PARK, ...POOL], {
    load: blocked ? 0 : 0.01 + i * 0.002,
    waitingFor: blocked ? { lock: ORDER, ownerId: ORDER_WORKER, ownerName: 'order-worker-1' } : { lock: 'java.util.concurrent.locks.AbstractQueuedSynchronizer$ConditionObject@7d2e1f90', ownerId: null, ownerName: null },
  })
}
thread(31, 'http-nio-8080-Poller', 'RUNNABLE', ['java.base@17.0.12/sun.nio.ch.KQueue.poll(Native Method)', 'org.apache.tomcat.util.net.NioEndpoint$Poller.run(NioEndpoint.java:758)'], { load: 0.004 })
thread(32, 'http-nio-8080-Acceptor', 'RUNNABLE', ['java.base@17.0.12/sun.nio.ch.Net.accept(Native Method)', 'org.apache.tomcat.util.net.Acceptor.run(Acceptor.java:129)'])
thread(ORDER_WORKER, 'order-worker-1', 'BLOCKED', ['demo.stock.StockService.reserve(StockService.java:44)', `- 等待锁 <${STOCK}>`, 'demo.order.OrderService.confirm(OrderService.java:73)', `- 已持有 <${ORDER}>`, ...POOL.slice(-2)], { daemon: false, heldLocks: [ORDER], waitingFor: { lock: STOCK, ownerId: STOCK_WORKER, ownerName: 'stock-worker-1' } })
thread(STOCK_WORKER, 'stock-worker-1', 'BLOCKED', ['demo.order.OrderService.cancel(OrderService.java:91)', `- 等待锁 <${ORDER}>`, 'demo.stock.StockService.release(StockService.java:60)', `- 已持有 <${STOCK}>`, ...POOL.slice(-2)], { daemon: false, heldLocks: [STOCK], waitingFor: { lock: ORDER, ownerId: ORDER_WORKER, ownerName: 'order-worker-1' } })
thread(43, 'report-generator', 'RUNNABLE', ['java.base@17.0.12/java.util.regex.Pattern$Loop.match(Pattern.java:4937)', 'java.base@17.0.12/java.util.regex.Matcher.matches(Matcher.java:712)', 'demo.report.ReportService.render(ReportService.java:120)', 'demo.report.ReportJob.run(ReportJob.java:27)'], { daemon: false, load: 0.92 })
for (let i = 1; i <= 8; i++) thread(50 + i, `scheduling-${i}`, 'TIMED_WAITING', [...PARK, ...POOL], { daemon: false, load: 0.001 * i })
for (let i = 1; i <= 10; i++) thread(60 + i, `HikariPool-1 connection adder ${i}`, 'TIMED_WAITING', [...PARK, ...POOL])

/** 短时间运行的线程：每 8 秒启动一个，运行 16 到 40 秒后结束 */
const TASK_EVERY = 8 * SECOND
function tasks(t: number): MockThread[] {
  const result: MockThread[] = []
  const latest = Math.floor((t - startTime) / TASK_EVERY)
  for (let k = latest - 5; k <= latest; k++) {
    const start = startTime + k * TASK_EVERY
    if (k < 0 || t >= start + (16 + ((k * 7) % 5) * 6) * SECOND) continue
    result.push({ id: 1000 + k, name: `async-task-${k}`, state: 'RUNNABLE', daemon: true, load: 0.03, start, stack: ['java.base@17.0.12/java.net.SocketInputStream.read(SocketInputStream.java:168)', 'demo.task.AsyncTask.run(AsyncTask.java:36)', ...POOL.slice(-1)] })
  }
  return result
}
const allThreads = (t: number) => [...fixed, ...tasks(t)]
const summaryOf = (x: MockThread, t: number): ThreadSummary => ({ id: x.id, name: x.name, state: x.state, daemon: x.daemon, cpuMs: (t - x.start) * x.load })
function detailOf(x: MockThread, t: number): ThreadDetail {
  const minutes = Math.floor((t - x.start) / MINUTE)
  return {
    ...summaryOf(x, t),
    time: t,
    blockedCount: x.state === 'BLOCKED' ? 12 : 0,
    waitedCount: x.state.endsWith('WAITING') ? minutes * 3 : 0,
    waitingFor: x.waitingFor ?? null,
    heldLocks: x.heldLocks ?? [],
    stack: x.stack.map((line) => (line.startsWith('- ') ? `    ${line}` : `at ${line}`)).join('\n'),
  }
}

// ---------- 采样：每 5 秒一个点保留 1 小时，每 1 分钟一个点保留 24 小时 ----------

interface Sample {
  time: number
  values: Record<string, number>
}
const fine: Sample[] = []
const coarse: Sample[] = []
let sampledAt = Math.floor((loadedAt - 24 * HOUR) / MINUTE) * MINUTE

function sample(time: number): Sample {
  const threads = allThreads(time)
  const process = Math.max(0.02, 0.16 + 0.05 * wave(time, 17 * MINUTE) + 0.05 * Math.random())
  const values: Record<string, number> = {
    'cpu.process': process,
    'cpu.system': Math.min(1, process + 0.14 + 0.06 * wave(time, 41 * MINUTE) + 0.05 * Math.random()),
    'threads.live': threads.length,
    'threads.daemon': threads.filter((x) => x.daemon).length,
    'classes.loaded': classes(time),
    'gc.G1 Young Generation.count': state.young.count,
    'gc.G1 Old Generation.count': state.full.count,
  }
  for (const a of areas(time)) {
    values[`memory.${a.id}.used`] = a.used
    values[`memory.${a.id}.committed`] = a.committed
  }
  return { time, values }
}

/** 补上从上次到现在的采样 */
function catchUp() {
  const now = Date.now()
  while (sampledAt + FINE <= now) {
    sampledAt += FINE
    advance()
    if (sampledAt >= gap[0] && sampledAt < gap[1]) continue
    const keepFine = sampledAt > now - HOUR
    const keepCoarse = sampledAt % MINUTE === 0
    if (!keepFine && !keepCoarse) continue
    const s = sample(sampledAt)
    if (keepFine) fine.push(s)
    if (keepCoarse) coarse.push(s)
  }
  while (fine.length && fine[0].time < now - HOUR) fine.shift()
  while (coarse.length && coarse[0].time < now - 24 * HOUR) coarse.shift()
  return now
}

const RANGES: Record<Range, number> = { '10m': 10 * MINUTE, '1h': HOUR, '6h': 6 * HOUR, '24h': 24 * HOUR }
const PEAK = 48

// ---------- 供 mock.ts 使用 ----------

export const jvm = {
  verbose: false,
  heapUsed() {
    catchUp()
    return Math.round(heapUsed())
  },
  classes: () => classes(Date.now()),
  gc() {
    catchUp()
    state.eden = 0
    state.survivor = state.survivorAfterGc = 0
    state.old = state.oldAfterGc = 88 * MB
    state.full.count++
    state.full.timeMs += 58
  },
}

export const jvmApi: Pick<Api, 'summary' | 'metrics' | 'memory' | 'threads' | 'thread' | 'deadlocks' | 'threadDump'> = {
  async summary() {
    await sleep(60)
    const now = catchUp()
    const threads = allThreads(now)
    return {
      runtime: {
        vm: 'OpenJDK 64-Bit Server VM 17.0.12+7-LTS',
        vendor: 'Eclipse Adoptium',
        javaVersion: '17.0.12',
        name: '1@demo-7c9f-x2x8k',
        startTime,
        uptimeMs: now - startTime,
        processCpuMs: Math.round((now - startTime) * 1.3),
        jit: 'HotSpot 64-Bit Tiered Compilers',
        jitTimeMs: 48210,
      },
      os: { name: 'Linux 5.15.0', arch: 'amd64', processors: PROCESSORS, physicalTotal: 16384 * MB, physicalFree: 3120 * MB, swapTotal: 0, swapFree: 0, committedVirtual: 9216 * MB },
      classes: { loaded: classes(now), totalLoaded: classes(now) + 37, unloaded: 37, verbose: jvm.verbose },
      threads: { live: threads.length, peak: PEAK, daemon: threads.filter((x) => x.daemon).length, totalStarted: fixed.length + Math.floor((now - startTime) / TASK_EVERY) + 1 },
      pendingFinalization: 0,
      vmArguments: ['-Xmx6g', '-XX:+UseG1GC', '-Dspring.profiles.active=prod', '-Ddb.password=******'],
      classPath: ['/app/demo-web-app.jar', ...Array.from({ length: 40 }, (_, i) => `/app/lib/library-${i + 1}-1.0.${i}.jar`)],
      libraryPath: ['/usr/java/packages/lib', '/usr/lib64', '/lib64', '/lib', '/usr/lib'],
    }
  },
  async metrics(range, series) {
    await sleep(60)
    const now = catchUp()
    const useFine = RANGES[range] <= HOUR
    const samples = (useFine ? fine : coarse).filter((s) => s.time >= now - RANGES[range])
    return {
      now,
      interval: useFine ? FINE : MINUTE,
      times: samples.map((s) => s.time),
      series: Object.fromEntries(series.map((name) => [name, samples.map((s) => s.values[name] ?? null)])),
    }
  },
  async memory() {
    await sleep(60)
    return {
      areas: areas(catchUp()),
      gcs: [
        { name: 'G1 Young Generation', ...state.young },
        { name: 'G1 Old Generation', ...state.full },
      ],
    }
  },
  async threads() {
    await sleep(60)
    const now = Date.now()
    return { time: now, peak: PEAK, threads: allThreads(now).map((x) => summaryOf(x, now)) }
  },
  async thread(id) {
    await sleep(60)
    const now = Date.now()
    const found = allThreads(now).find((x) => x.id === id)
    return found ? detailOf(found, now) : null
  },
  async deadlocks(): Promise<Deadlock[]> {
    await sleep(200)
    return [
      [
        { id: ORDER_WORKER, name: 'order-worker-1', lock: STOCK },
        { id: STOCK_WORKER, name: 'stock-worker-1', lock: ORDER },
      ],
    ]
  },
  async threadDump() {
    await sleep(150)
    const now = Date.now()
    return allThreads(now)
      .map((x) => `"${x.name}" #${x.id}${x.daemon ? ' daemon' : ''} ${x.state}\n${detailOf(x, now).stack.replace(/^/gm, '    ')}`)
      .join('\n\n')
  },
}
