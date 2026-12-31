import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// base 用相对路径，产物放在 jar 的任意目录下都能访问
export default defineConfig({ base: './', plugins: [vue()] })
