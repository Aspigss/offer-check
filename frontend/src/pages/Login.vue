<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Eye, EyeOff, GraduationCap, LockKeyhole, Users, UserRound } from '@lucide/vue'
import { api, config, enter, problem } from '../api'
import type { Session } from '../types'

const router = useRouter()
const route = useRoute()
const isRegister = ref(false)
const form = reactive({ login: '', password: '', name: '' })
const shown = ref(false)
const error = ref('')
const busy = ref('')
const submitLabel = computed(() => isRegister.value ? '注册并登录' : '登录')
function mode(register: boolean) { isRegister.value = register; error.value = ''; shown.value = false }
async function signIn(role = '') {
  if (busy.value) return
  busy.value = role || 'form'
  error.value = ''
  try {
    const path = role ? 'demo/' + role : isRegister.value ? 'register' : 'login'
    const data = await api<Session>('/auth/' + path, 'POST', role ? undefined : form)
    enter(data)
    await router.replace(data.account.role === 'STUDENT' ? '/offers' : '/reviews')
  } catch (e) { error.value = problem(e) }
  finally { busy.value = '' }
}
onMounted(() => {
  const role = String(route.query.demo)
  if (config.demo && ['student', 'reviewer'].includes(role)) void signIn(role)
})
</script>

<template>
  <div class="entry">
    <div class="entry-art">
      <h1>入职之前，<br />把承诺对清楚。</h1>
      <img src="/inspection.webp" alt="" fetchpriority="high" />
    </div>
    <section class="panel login-panel">
      <div class="tabs login-tabs">
        <button type="button" :class="{ active: !isRegister }" @click="mode(false)">登录</button>
        <button v-if="config.registration" type="button" :class="{ active: isRegister }" @click="mode(true)">注册</button>
      </div>
      <form @submit.prevent="signIn()">
        <label v-if="isRegister" class="field">昵称
          <span class="input-wrap"><UserRound /><input v-model.trim="form.name" maxlength="32" placeholder="用于学生端显示" autocomplete="nickname" required /></span>
        </label>
        <label class="field">账号
          <span class="input-wrap"><UserRound /><input v-model.trim="form.login" required autocomplete="username" maxlength="32"
            :placeholder="isRegister ? '3–32 位字母、数字、下划线或短横线' : '请输入账号'" /></span>
        </label>
        <label class="field">密码
          <span class="input-wrap"><LockKeyhole /><input v-model="form.password" :type="shown ? 'text' : 'password'"
            :placeholder="isRegister ? '至少 8 个字符' : '请输入密码'" :autocomplete="isRegister ? 'new-password' : 'current-password'" required />
            <button type="button" :aria-label="shown ? '隐藏密码' : '显示密码'" class="icon-btn" @click="shown = !shown">
              <Eye v-if="shown" /><EyeOff v-else />
            </button></span>
        </label>
        <p v-if="error" class="error" role="alert">{{ error }}</p>
        <button type="submit" class="btn primary full" :disabled="!!busy">{{ busy === 'form' ? '请稍候…' : submitLabel }}</button>
      </form>
      <div v-if="config.demo && !isRegister" class="quick">
        <div class="divider"><span>本地演示</span></div>
        <div class="quick-row">
          <button type="button" class="btn" :disabled="!!busy" @click="signIn('student')"><GraduationCap />学生端</button>
          <button type="button" class="btn" :disabled="!!busy" @click="signIn('reviewer')"><Users />老师端</button>
        </div>
      </div>
      <p v-if="isRegister" class="muted small">注册将创建学生账号。请使用昵称，不要填写真实姓名或证件号码。</p>
    </section>
  </div>
</template>
