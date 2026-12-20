import { reactive, ref } from 'vue'
import type { User, Config, Session, Signals } from './types'

const storageKey = 'offercheck.session'
export const account = ref<User | null>(null)
export const config = reactive<Config>({ demo: false, registration: false, reviewerAvailable: false })
export const signals = ref<Signals>({ pending: 0, unread: 0, newestId: 0, latestReply: 0, total: 0 })
export const toast = ref('')
let toastTimer: number | undefined

export function notify(message: string) {
  toast.value = message
  window.clearTimeout(toastTimer)
  toastTimer = window.setTimeout(() => { toast.value = '' }, 3300)
}
export function problem(error: unknown) {
  return error instanceof Error ? error.message : '操作没有完成，请稍后重试'
}

export function currentToken() { return sessionStorage.getItem(storageKey) }
export function enter(s: Session) {
  sessionStorage.setItem(storageKey, s.token)
  account.value = s.account
}
export function clearSession() {
  sessionStorage.removeItem(storageKey)
  account.value = null
  signals.value = { pending: 0, unread: 0, newestId: 0, latestReply: 0, total: 0 }
}

export class ApiError extends Error {
  constructor(message: string, public status: number) { super(message) }
}
export async function api<T>(path: string, method = 'GET', body?: unknown): Promise<T> {
  const token = currentToken()
  const headers = new Headers()
  if (token) headers.set('Authorization', 'Bearer ' + token)
  if (body !== undefined) headers.set('Content-Type', 'application/json')
  let response: Response
  const controller = new AbortController()
  const timer = window.setTimeout(() => controller.abort(), 18000)
  try {
    response = await fetch('/api' + path, {
      method, headers, signal: controller.signal,
      body: body === undefined ? undefined : JSON.stringify(body), cache: 'no-store'
    })
  } catch {
    throw new ApiError('连接中断，请检查网络与服务状态后重试', 0)
  } finally { window.clearTimeout(timer) }
  const text = await response.text()
  let data: any
  try { data = text ? JSON.parse(text) : undefined }
  catch { throw new ApiError('服务暂时无法响应，请稍后重试', response.status) }
  if (!response.ok) {
    if (response.status === 401 && token && token === currentToken() && !path.endsWith('/login')) {
      clearSession()
      window.dispatchEvent(new Event('session-expired'))
    }
    throw new ApiError(data?.message || '请求失败，请刷新后重试', response.status)
  }
  return data as T
}
export async function syncSignals() {
  if (!account.value) return
  const token = currentToken()
  const next = await api<Signals>('/reviews/signals')
  if (token && token === currentToken() && JSON.stringify(signals.value) !== JSON.stringify(next)) signals.value = next
}
