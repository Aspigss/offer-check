import { chromium } from 'playwright'
import assert from 'node:assert/strict'
import { mkdir } from 'node:fs/promises'
import { join } from 'node:path'

// Destructive operations are strictly limited to one unique, newly created local test report.
const origin = process.env.OFFER_URL || 'http://127.0.0.1:18200'
assert.equal(new URL(origin).hostname, '127.0.0.1', 'The UI test runs on a local demo instance only.')
const root = new URL('/', origin).href
const config = await (await fetch(root + 'api/auth/config')).json()
assert(config.demo, 'Enable demo mode in the isolated local environment first.')
const output = process.env.QA_OUTPUT
if (output) await mkdir(output, {recursive:true})
const browser = await chromium.launch({ channel:process.env.BROWSER_CHANNEL || 'chrome', headless:true })
const context = await browser.newContext({ viewport:{width:1440,height:960}, locale:'zh-CN', reducedMotion:'reduce' })
const failures = []
const site = new URL(root).origin
function observe(page) {
  page.setDefaultTimeout(12500)
  page.on('pageerror', error => failures.push(error.message))
  page.on('console', msg => { if (['warning','error'].includes(msg.type())) failures.push(msg.text().slice(0,220)) })
  page.on('response', response => {
    if (response.status() >= 400) failures.push(response.status() + ' ' + response.url())
  })
  page.on('request', request => {
    const url = new URL(request.url())
    if (url.protocol.startsWith('http') && url.origin !== site) failures.push('Non-local request to ' + url.origin)
  })
}
context.on('page',observe)
const student = await context.newPage()
const button = (page, name) => page.getByRole('button',{ name, exact:true })
const link = (page, name) => page.getByRole('link',{ name, exact:true })
const shot = async (page,name) => {
  await page.evaluate(async()=>{await document.fonts.ready})
  assert.equal(await page.locator('vite-error-overlay').count(),0)
  assert(await page.evaluate(()=> document.documentElement.scrollWidth <= document.documentElement.clientWidth+1))
  assert(await page.evaluate(()=> Array.from(document.images).every(img=>img.naturalWidth>0)))
  if (output) await page.screenshot({ path:join(output,name + '.png'),animations:'disabled',fullPage:true })
}

let created, version
const position = '产品研发实习生'
const company = '晴湾信息' + Date.now().toString().slice(-6)
const question = '日薪从 220 元变成 180 元，是否应要求更新录用通知？'
const reply = '建议保存原始聊天，先要求 HR 书面明确日薪和出勤结算方式，再核对修订版录用通知。'
try {
  await student.goto(root)
  await button(student,'学生端').click()
  await student.locator('.home').waitFor()
  await button(student,'账号菜单').click()
  const next = context.waitForEvent('page')
  await link(student,'另开老师演示端').click()
  const teacher = await next
  await teacher.locator('.reviews h1').waitFor()
  assert.match(await teacher.title(),/复核工作台/)
  assert.equal(await student.locator('.wordmark').count(),1)
  await student.bringToFront()
  await student.locator('.new-link').click()
  await student.getByPlaceholder('公司名称或代称').fill(company)
  await student.getByPlaceholder('请输入岗位名称').fill(position)
  await student.getByPlaceholder('可选').fill('杭州')
  await student.locator('.paper-input textarea').fill('工作地点在杭州，双休，日薪220元。私人备注：不要分享。')
  await student.locator('.source-tabs button').nth(1).click()
  await student.locator('.paper-input textarea').fill('日薪220元，周末双休。\n工作城市杭州。联系 13800001234 或 hr@example.org。')
  await button(student,'隐私遮盖').click()
  const masked = await student.getByLabel('预览文字').inputValue()
  assert(!masked.includes('13800001234') && !masked.includes('@example.org'))
  await button(student,'应用遮盖').click()
  await student.locator('.source-tabs button').nth(2).click()
  await student.locator('.paper-input textarea').fill('实习日薪 180 元。工作地点：杭州，双休。')
  const saved = student.waitForResponse(res => res.url().endsWith('/api/offers') && res.request().method() === 'POST')
  await button(student,'生成核对报告').click()
  const record = await (await saved).json()
  created = record.offer.id
  version = record.offer.version
  assert.equal(record.offer.company,company)
  await student.locator('.comparison').waitFor()
  assert.match(await student.locator('.inspector').innerText(), /少了 40 元/)
  await button(student,'HR 沟通定位原文').click()
  await student.locator('dialog .source-text').waitFor()
  assert.match(await student.locator('dialog .source-text mark').innerText(), /220/)
  assert.match(await student.locator('dialog .source-text').innerText(), /工作城市杭州/)
  await button(student,'返回核对').click()
  await student.reload()
  await student.locator('.comparison').waitFor()
  assert.equal(await student.locator('.comparison-line').count(),3)
  await button(student,'整理追问清单').click()
  const draft = student.getByLabel('给 HR 的消息')
  const message = await draft.inputValue()
  assert.match(message,/日薪.*220.*180/)
  assert.doesNotMatch(message,/杭州|双休|私人备注|不要分享/)
  await button(student,'实习日薪').click()
  assert(await button(student,'复制消息').isDisabled())
  await button(student,'实习日薪').click()
  assert.equal(await draft.inputValue(),message)
  await draft.fill(message + '期待您的回复。')
  // Keep the test out of the host clipboard.
  await student.evaluate(() => Object.defineProperty(navigator,'clipboard',{
    configurable:true, value:{writeText:async text => { window.testCopy = text }}
  }))
  await button(student,'复制消息').click()
  await button(student,'已复制').waitFor()
  assert.equal(await student.evaluate(() => window.testCopy),message + '期待您的回复。')
  await button(student,'关闭清单').click()
  console.log('PASS choose, edit and copy remaining questions without sharing original text')
  await student.getByRole('button',{name:'待确认 1'}).click()
  assert.equal(await student.locator('.comparison-line').count(),1)
  await button(student,'记录确认结果').click()
  await student.locator('dialog textarea').fill('已确认会补发修订通知。')
  await button(student,'保存记录').click()
  await student.locator('.confirmation-card').waitFor()
  assert.equal(await student.locator('.question-list').count(),0)
  await student.reload()
  await student.locator('.confirmation-card').waitFor()
  await button(student,'重新待确认').click()
  await button(student,'移除记录').click()
  await button(student,'记录确认结果').waitFor()
  console.log('PASS create, read-after-refresh, redaction, comparison, filtering, confirmation and reopening')
  await button(student,'申请复核').click()
  await student.locator('dialog textarea').first().fill('HR 沟通：日薪 220 元。\n录用通知：实习日薪 180 元。')
  await student.locator('dialog textarea').last().fill(question)
  await button(student,'确认提交').click()
  await link(student,'查看复核进度').waitFor()
  await teacher.bringToFront()
  const entry = teacher.locator('.queue-row').filter({hasText:question}).first()
  await entry.waitFor()
  await entry.click()
  assert((await teacher.locator('.request-detail').innerText()).includes('日薪 220 元'))
  const teacherData = await teacher.evaluate(async()=>{
    const token=sessionStorage.getItem('offercheck.session')
    return await (await fetch('/api/reviews',{headers:{Authorization:'Bearer '+token}})).text()
  })
  assert(!teacherData.includes(company) && !teacherData.includes('不要分享') && !teacherData.includes(position))
  await teacher.locator('.request-detail textarea').fill(reply)
  await shot(teacher,'teacher')
  await button(teacher,'发送回复').click()
  await teacher.locator('.teacher-reply').waitFor()
  await student.bringToFront()
  await link(student,'查看新回复').click()
  await student.locator('.teacher-reply').waitFor()
  assert((await student.locator('.teacher-reply').innerText()).includes(reply))
  await button(student,'标为已读').click()
  await button(student,'标为已读').waitFor({state:'hidden'})
  await shot(student,'reply')
  await link(student,'查看报告').click()
  await student.locator('.comparison').waitFor()
  console.log('PASS two independent sessions, automatic review delivery, privacy, reply and read receipt')
  await button(student,'申请复核').click()
  await student.locator('dialog textarea').last().fill('这份申请稍后将由学生主动撤回')
  await button(student,'确认提交').click()
  await link(student,'查看复核进度').waitFor()
  await teacher.bringToFront()
  await teacher.locator('.tabs button').first().click()
  const toRemove = teacher.locator('.queue-row').filter({hasText:'这份申请稍后将由学生主动撤回'})
  await toRemove.waitFor()
  await student.bringToFront()
  await link(student,'查看复核进度').click()
  await button(student,'撤回申请').click()
  await button(student,'确认撤回').click()
  await button(student,'确认撤回').waitFor({state:'hidden'})
  await teacher.bringToFront()
  await toRemove.waitFor({state:'detached'})
  console.log('PASS revocation disappears from reviewer queue without reload')
  await student.bringToFront()
  await student.goto(root + '#/offers/' + created)
  await link(student,'编辑材料').click()
  await student.locator('.source-tabs button').nth(2).click()
  await student.locator('.paper-input textarea').fill('实习日薪 220 元。工作地点杭州，双休。')
  const updated = student.waitForResponse(res=>res.request().method()==='PUT' && res.url().endsWith('/api/offers/'+created))
  await button(student,'保存并重新核对').click()
  const after = await (await updated).json()
  version = after.offer.version
  assert.equal(version,2)
  assert(after.items.every(i=>i.status==='SAME'))
  await student.locator('.comparison').waitFor()
  if (output) await student.pdf({path:join(output,'report-print.pdf'),format:'A4',printBackground:true})
  await student.setViewportSize({width:390,height:844})
  await student.locator('.comparison-line').first().click()
  await student.locator('dialog .citation').first().waitFor()
  await student.locator('dialog .locate').first().click()
  await student.locator('dialog .source-text mark').waitFor()
  await button(student,'返回核对').click()
  await button(student,'关闭').click()
  await student.locator('.report-footer .remove').click()
  await button(student,'确认删除').click()
  await student.locator('.home').waitFor()
  await student.reload()
  await student.locator('.home').waitFor()
  await student.getByRole('searchbox').fill(company)
  await student.getByText('没有找到匹配的报告').waitFor()
  created = null
  await teacher.bringToFront()
  await teacher.getByText(question,{exact:true}).first().waitFor({state:'detached'})
  for(const page of [teacher,student]){
    await page.bringToFront()
    await button(page,'账号菜单').click()
    await button(page,'退出登录').click()
    await page.locator('.login-panel').waitFor()
  }
  assert.deepEqual(failures,[])
  console.log('PASS edit, recompute, mobile drawer, delete, search, logout and network/console checks')
} catch(e) {
  console.error('Observed errors',failures)
  if(output) for(const [i,p] of context.pages().entries()) {
    await p.screenshot({path:join(output,'failure-' + i + '.png'),fullPage:true}).catch(()=>{})
  }
  throw e
} finally {
  if (created) await student.evaluate(async({id,company,version})=>{
    const token = sessionStorage.getItem('offercheck.session')
    const headers = {Authorization:'Bearer ' + token}
    const url = '/api/offers/' + id
    const res = await fetch(url,{headers})
    if(res.ok) {
      const saved = (await res.json()).offer
      if (saved.company === company && saved.version === version) await fetch(url+'?version='+version,{headers,method:'DELETE'})
    }
  },{id:created,company,version}).catch(()=>{})
  await browser.close()
}
