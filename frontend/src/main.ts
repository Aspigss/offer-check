import { createApp } from 'vue'
import { createRouter, createWebHashHistory } from 'vue-router'
import App from './App.vue'
import { account, api, ApiError, config, currentToken, notify, problem } from './api'
import type { User, Config } from './types'
import '@fontsource-variable/inter'
import '@fontsource-variable/noto-sans-sc'
import './styles/base.css'
import './styles/layout.css'
import './styles/compact.css'

const router = createRouter({
  history: createWebHashHistory(),
  scrollBehavior: (_, __, saved) => saved ?? { top: 0 },
  routes: [
    { path: '/', redirect: '/offers' },
    { path: '/login', name: 'login', component: () => import('./pages/Login.vue'), meta: { title: '登录' } },
    { path: '/offers', name: 'offers', component: () => import('./pages/Home.vue'), meta: { title: '我的核对' } },
    { path: '/offers/new', name: 'new', component: () => import('./pages/Editor.vue'), meta: { title: '新建核对' } },
    { path: '/offers/:id(\\d+)/edit', name: 'edit', component: () => import('./pages/Editor.vue'), meta: { title: '编辑材料' } },
    { path: '/offers/:id(\\d+)', name: 'report', component: () => import('./pages/Report.vue'), meta: { title: '核对报告' } },
    { path: '/reviews', name: 'reviews', component: () => import('./pages/Reviews.vue'), meta: { title: '复核消息' } },
    { path: '/:pathMatch(.*)*', redirect: '/' }
  ]
})
router.beforeEach(to => {
  if (!account.value && to.name !== 'login') return '/login'
  if (account.value && to.name === 'login') return account.value.role === 'STUDENT' ? '/offers' : '/reviews'
  if (account.value?.role === 'REVIEWER' && to.name !== 'reviews') return '/reviews'
  return true
})
router.afterEach(to => {
  const title = account.value?.role === 'REVIEWER' ? '复核工作台' : to.meta.title
  document.title = String(title) + ' · 职镜 OfferCheck'
})
window.addEventListener('session-expired', () => {
  notify('会话已过期，请重新登录')
  void router.replace('/login')
})

async function start() {
  try {
    Object.assign(config, await api<Config>('/auth/config'))
    if (currentToken()) account.value = await api<User>('/auth/me')
  } catch (error) {
    if (!(error instanceof ApiError && error.status === 401)) {
      const root = document.querySelector('#app')!
      const card = document.createElement('div')
      card.className = 'unavailable'
      const message = document.createElement('p')
      message.textContent = problem(error)
      const retry = document.createElement('button')
      retry.className = 'btn primary'
      retry.textContent = '重新连接'
      retry.onclick = () => window.location.reload()
      card.append(message, retry)
      root.replaceChildren(card)
      return
    }
  }
  createApp(App).use(router).mount('#app')
}
void start()
