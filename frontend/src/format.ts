export function dateText(time: number, withTime = false) {
  const value = new Date(time)
  const two = (n: number) => String(n).padStart(2, '0')
  const year = value.getFullYear() === new Date().getFullYear() ? '' : value.getFullYear() + ' 年 '
  const day = year + (value.getMonth() + 1) + ' 月 ' + value.getDate() + ' 日'
  return day + (withTime ? ' ' + two(value.getHours()) + ':' + two(value.getMinutes()) : '')
}
export function numberId(id: number) { return '#' + String(id).padStart(3, '0') }

export function redact(text: string) {
  return text.replace(/(?<![\w._%+-])[a-z0-9._%+-]{1,64}@[a-z0-9.-]{1,100}\.[a-z]{2,20}/ig,'[邮箱]')
    .replace(/(?<!\d)\d{17}[0-9xX](?!\d)/g,'[证件号]')
    .replace(/(?<!\d)(?:\+?86[ -]?)?1[3-9]\d[ -]?\d{4}[ -]?\d{4}(?!\d)/g,'[电话]')
    .replace(/(?:微信号?|微[信訊]|WeChat|QQ|VX)[：:\s]*[a-zA-Z0-9_@.-]{5,32}/ig,'[联系方式]')
}

export async function copyText(value: string) {
  if (navigator.clipboard) {
    try { await navigator.clipboard.writeText(value); return true } catch { /* Fallback on non-secure origins. */ }
  }
  const input = document.createElement('textarea')
  input.style.cssText = 'position:fixed;opacity:0;top:0;left:0'
  input.value = value
  const parent = document.querySelector('dialog[open]') || document.body
  parent.append(input)
  input.select()
  try { return document.execCommand('copy') } catch { return false } finally { input.remove() }
}
