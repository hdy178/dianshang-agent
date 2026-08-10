import { defineConfig } from 'vite'
import uni from '@dcloudio/vite-plugin-uni'

// https://vitejs.dev/config/
export default defineConfig({
  build: {
    // 开发阶段启用源码映射：https://uniapp.dcloud.net.cn/tutorial/migration-to-vue3.html#需主动开启-sourcemap
    sourcemap: process.env.NODE_ENV === 'development',
  },
  plugins: [uni()],
  server: {
    proxy: {
      '/agent-ui': { target: 'http://127.0.0.1:4174', changeOrigin: true },
      '/agent': { target: 'http://127.0.0.1:8085', changeOrigin: true },
      '/local': { target: 'http://127.0.0.1:8085', changeOrigin: true },
      '/sso': { target: 'http://127.0.0.1:8085', changeOrigin: true },
      '/cart': { target: 'http://127.0.0.1:8085', changeOrigin: true },
      '/order': { target: 'http://127.0.0.1:8085', changeOrigin: true },
      '/member': { target: 'http://127.0.0.1:8085', changeOrigin: true },
      '/merchant': { target: 'http://127.0.0.1:8085', changeOrigin: true },
      '/customer-service': { target: 'http://127.0.0.1:8085', changeOrigin: true },
      '/enterprise': { target: 'http://127.0.0.1:8085', changeOrigin: true },
    },
  },
})
