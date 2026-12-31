import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// base 用相对路径，产物放在 jar 的任意目录下都能访问
export default defineConfig({
  base: './',
  plugins: [vue()],
  // 只用于 npm run dev:demo，连接正在运行的演示项目
  server: { proxy: { '/api': process.env.JMX_CONSOLE_URL ?? 'http://127.0.0.1:60080' } },
})
