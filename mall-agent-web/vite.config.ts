import { fileURLToPath, URL } from 'node:url'
import vue from '@vitejs/plugin-vue'
import { defineConfig, loadEnv } from 'vite'
import { configDefaults } from 'vitest/config'

export default defineConfig(({ mode }) => {
  const environment = loadEnv(mode, process.cwd(), 'VITE_')
  const proxyTarget = environment.VITE_AGENT_DEV_PROXY || 'http://localhost:8085'
  if (!/^https?:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/u.test(proxyTarget)) {
    throw new Error('VITE_AGENT_DEV_PROXY must be an HTTP(S) loopback URL')
  }
  return {
    base: '/agent-ui/',
    plugins: [vue()],
    resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
    server: {
      proxy: {
        '/agent/': { target: proxyTarget, changeOrigin: false },
        '/local/products/': { target: proxyTarget, changeOrigin: false },
        '/local/catalog/': { target: proxyTarget, changeOrigin: false },
      },
    },
    test: {
      environment: 'jsdom',
      restoreMocks: true,
      exclude: [...configDefaults.exclude, 'e2e/**'],
      coverage: {
        include: ['src/api/**/*.ts', 'src/stores/**/*.ts', 'src/config/**/*.ts', 'src/components/**/*.vue', 'src/layouts/**/*.vue'],
        exclude: ['src/**/*.spec.ts'],
        thresholds: { statements: 80, branches: 80, functions: 80, lines: 80 },
      },
    },
  }
})
