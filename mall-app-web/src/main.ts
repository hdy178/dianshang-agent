import { createApp as createVueApp, createSSRApp } from 'vue'
import { createPinia } from 'pinia'
import persist from 'pinia-plugin-persistedstate'

import App from './App.vue'
import MallAgentDock from './components/MallAgentDock.vue'
import MallDesktopShell from './components/MallDesktopShell.vue'
import './styles/desktop-storefront.scss'

// #ifdef H5
function mountAgentDock() {
  if (document.getElementById('mall-agent-dock-root')) return
  const mount = document.createElement('div')
  mount.id = 'mall-agent-dock-root'
  document.body.appendChild(mount)
  createVueApp(MallAgentDock).mount(mount)
}

function mountDesktopShell() {
  if (document.getElementById('mall-desktop-shell-root')) return
  const mount = document.createElement('div')
  mount.id = 'mall-desktop-shell-root'
  document.body.appendChild(mount)
  createVueApp(MallDesktopShell).mount(mount)
}
// #endif

export function createApp() {
  // 创建 Vue 应用
  const app = createSSRApp(App)
  // 创建 Pinia
  const pinia = createPinia()
  // 使用 Pinia 持久化插件
  pinia.use(persist)
  // 使用 Pinia 插件
  app.use(pinia)

  // #ifdef H5
  mountAgentDock()
  mountDesktopShell()
  // #endif

  return {
    app,
  }
}
