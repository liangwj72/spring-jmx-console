// 启动真实的演示项目，供浏览器测试使用
import { spawn } from 'node:child_process'
import { existsSync } from 'node:fs'
import { createServer } from 'node:net'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'

const jar = fileURLToPath(new URL('../../demo/target/spring-jmx-console-demo-0.0.1-SNAPSHOT.jar', import.meta.url))
const java = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, 'bin', 'java') : 'java'
export const PASSWORD = 'e2e-password'

export function checkJar() {
  if (existsSync(jar)) return
  console.error('没有找到演示项目的 jar，请先在根目录执行 mvn clean package')
  process.exit(1)
}

/** 取一个空闲端口 */
const freePort = () =>
  new Promise((resolve, reject) => {
    const server = createServer().on('error', reject)
    server.listen(0, () => {
      const { port } = server.address()
      server.close(() => resolve(port))
    })
  })

/** 每个测试使用单独的进程，数据互不影响。控制台的端口由系统分配，从日志中读取；app 是演示项目自己的地址 */
export async function startDemo() {
  const httpPort = await freePort()
  // 固定使用 G1，不同机器上默认的垃圾回收器可能不同，内存池的名字也不同
  const child = spawn(java, ['-XX:+UseG1GC', '-Xmx256m', '-Dstdout.encoding=UTF-8', '-Dfile.encoding=UTF-8', '-jar', jar], {
    env: { ...process.env, HTTP_PORT: String(httpPort), JMX_CONSOLE_PORT: '0', JMX_CONSOLE_PASSWORD: PASSWORD },
  })
  let log = ''
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => fail('30 秒内没有启动'), 30_000)
    const fail = (reason) => {
      clearTimeout(timer)
      child.kill()
      reject(new Error(`演示项目${reason}：\n${log.slice(-3000)}`))
    }
    const read = (data) => {
      log += data
      const port = log.match(/JMX 控制台已启动，监听 127\.0\.0\.1:(\d+)/)?.[1]
      if (!port) return
      clearTimeout(timer)
      resolve({ url: `http://127.0.0.1:${port}/`, app: `http://127.0.0.1:${httpPort}/`, stop: () => child.kill() })
    }
    child.stdout.setEncoding('utf8').on('data', read)
    child.stderr.setEncoding('utf8').on('data', read)
    child.on('error', (e) => fail(`无法启动（${e.message}）`))
    child.on('exit', (code) => fail(`已退出，退出码 ${code}`))
  })
}
