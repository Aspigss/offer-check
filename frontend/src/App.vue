<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Bell, BookOpen, ChevronDown, ExternalLink, LogOut, Plus, SquareCheck, WifiOff } from '@lucide/vue'
import { account, api, clearSession, config, notify, problem, signals, syncSignals, toast } from './api'
import Sheet from './components/Sheet.vue'

const route = useRoute()
const router = useRouter()
const profile = ref<HTMLElement>()
const menu = ref(false)
const help = ref(false)
const student = computed(() => account.value?.role === 'STUDENT')
const home = computed(() => student.value ? '/offers' : '/reviews')
const offline = ref(false)
let polling = false
let timer = 0
async function refresh() {
  if (polling || !account.value || document.hidden) return
  polling = true
  try { await syncSignals(); offline.value = false }
  catch { offline.value = true }
  finally { polling = false }
}
watch(account, () => { if (account.value) void refresh(); else offline.value = false }, { immediate: true })
watch(() => route.fullPath, () => { menu.value = false; void refresh() })
function closeMenu(e: Event) { if (!profile.value?.contains(e.target as Node)) menu.value = false }
onMounted(() => {
  timer = window.setInterval(refresh, 3500)
  document.addEventListener('visibilitychange', refresh)
  document.addEventListener('pointerdown', closeMenu)
})
onBeforeUnmount(() => {
  window.clearInterval(timer)
  document.removeEventListener('visibilitychange', refresh)
  document.removeEventListener('pointerdown', closeMenu)
})
async function logout() {
  if (['new', 'edit'].includes(String(route.name)) && !window.confirm('退出登录会丢弃尚未保存的材料，确认退出吗？')) return
  try { await api('/auth/logout', 'POST') }
  catch (e) { notify(problem(e)); return }
  clearSession()
  menu.value = false
  void router.replace('/login')
}
</script>

<template>
  <header class="masthead">
    <div class="nav-wrap">
      <RouterLink class="wordmark" :to="account ? home : '/login'"><img src="/mark.webp" alt="" />
        <span>职镜 <b>OfferCheck</b></span>
      </RouterLink>
      <nav v-if="account" class="desktop-nav" aria-label="主导航">
        <RouterLink v-if="student" to="/offers" :class="{ active: route.name !== 'reviews' && route.name !== 'new' }">我的核对</RouterLink>
        <RouterLink to="/reviews" :class="{ active: route.name === 'reviews' }">
          {{ student ? '复核消息' : '复核工作台' }}<span v-if="student && signals.unread" class="counter">{{ signals.unread }}</span>
        </RouterLink>
      </nav>
      <div v-if="account" class="user-actions">
        <RouterLink v-if="student" to="/offers/new" class="new-link"><Plus />新建核对</RouterLink>
        <div ref="profile" class="profile" @keydown.esc="menu = false">
          <button type="button" aria-label="账号菜单" class="profile-toggle" :aria-expanded="menu" @click="menu = !menu">
            <span class="avatar">{{ Array.from(account.name)[0] }}</span>
            <span class="nav-name">{{ account.name }}</span><ChevronDown />
          </button>
          <div v-if="menu" class="pop-menu">
            <div class="profile-label">{{ account.name }} · {{ student ? '学生端' : '老师端' }}</div>
            <a v-if="config.demo" class="pop-link" :href="'#/login?demo=' + (student ? 'reviewer' : 'student')"
              target="_blank" rel="noopener noreferrer" @click="menu = false"><ExternalLink />另开{{ student ? '老师' : '学生' }}演示端</a>
            <button @click="help = true; menu = false"><BookOpen />使用与隐私说明</button>
            <button @click="logout"><LogOut />退出登录</button>
          </div>
        </div>
      </div>
    </div>
  </header>
  <div v-if="offline && account" class="offline" role="status"><WifiOff /> 暂时无法同步复核消息，正在重试</div>
  <main v-if="!account || route.name !== 'login'" :class="['main', { 'login-main': !account, 'with-dock': student && ['offers', 'reviews'].includes(String(route.name)) }]">
    <RouterView :key="route.path" />
  </main>
  <nav v-if="student && ['offers','reviews'].includes(String(route.name))" class="mobile-dock" aria-label="手机导航">
    <RouterLink to="/offers"><SquareCheck />我的核对</RouterLink>
    <RouterLink to="/offers/new" class="btn primary"><Plus />新建核对</RouterLink>
    <RouterLink to="/reviews"><Bell />复核消息<span v-if="signals.unread" class="counter">{{ signals.unread }}</span></RouterLink>
  </nav>
  <Transition name="toast"><div v-if="toast" :key="toast" class="toast" role="status">{{ toast }}</div></Transition>
  <Sheet v-if="help" title="使用与隐私说明" @close="help = false">
    <div class="reading">
      <h3>核对同一份工作</h3><p>把同一岗位的招聘广告、HR 沟通和录用通知分别填入。可以先存一份，收到新材料后再补充。对照原文，向 HR 追问后记录书面回复。</p>
      <h3>如何理解结果</h3><p>系统用规则核对底薪、实习日薪、入职费用、试用期、办公城市、休息制度、薪资月数和社保起缴。高亮表示程序匹配到的证据。可能漏掉口语、复杂条件和图片中的小字。没有提醒也需要自行核实。</p>
      <h3>谁能看到我的材料</h3><p>导入文件时在浏览器内提取文字，保存后文字会写入服务端数据库。老师端仅接收主动分享的片段和问题。撤回后系统删除这次分享，无法收回已被复制或截图的内容。</p>
      <h3>保护隐私</h3><p>使用前请去除姓名、联系方式、证件和商业机密。自动遮盖只识别部分常见格式。删除报告会同步移除本系统内的确认与复核记录。</p>
      <p v-if="config.demo" class="notice">当前为本地演示模式，快捷登录使用共享样例账号。请只使用虚构材料。</p>
    </div>
  </Sheet>
</template>
