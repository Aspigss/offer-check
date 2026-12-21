import assert from 'node:assert/strict'
import { chromium } from 'playwright'

const root = new URL('/', process.env.OFFER_URL || 'http://127.0.0.1:18200')
assert.equal(root.hostname, '127.0.0.1', 'Run against a local demo only.')
assert((await (await fetch(new URL('/api/auth/config',root))).json()).demo)
const browser = await chromium.launch({channel:process.env.BROWSER_CHANNEL || 'chrome',headless:true})
try {
  const ctx = await browser.newContext({viewport:{width:1440,height:920},locale:'zh-CN',reducedMotion:'reduce'})
  const source = await ctx.newPage()
  // Build fixtures in memory. No jobs, accounts or personal documents are imported.
  const lines = ['固定底薪 8000 元，周末双休。','工作地点在杭州，试用期 3 个月。','入职前需缴纳培训费 2000 元。']
  await source.setContent('<html lang="zh-CN"><meta charset="utf-8"><style>body{margin:0;background:white}' +
    'section{width:1030px;padding:45px 60px;font:42px/1.75 "Microsoft YaHei","Noto Sans CJK SC",sans-serif;color:#152132}p{margin:0}' +
    '</style><body><section><p>' + lines.join('</p><p>') + '</p></section></body></html>')
  const png = await source.locator('section').screenshot()
  const pdf = await source.pdf({format:'A4',scale:.6,printBackground:true})
  await source.setContent('<img width="670" src="data:image/png;base64,'+png.toString('base64')+'">')
  await source.locator('img').evaluate(img => img.decode())
  const scan = await source.pdf({format:'A4'})
  await source.close()

  const page = await ctx.newPage()
  const issues = []
  page.setDefaultTimeout(15000)
  ctx.on('request',req => {
    const target = new URL(req.url())
    if (target.protocol.startsWith('http') && target.origin !== root.origin) issues.push('Third-party request to ' + target.origin)
  })
  page.on('pageerror',error => issues.push(error.message))
  page.on('response',res => { if (res.status() >= 400) issues.push(res.status()+' '+res.url()) })
  await page.goto(root.href + '#/login?demo=student')
  await page.locator('.home').waitFor()
  await page.locator('.new-link').click()
  await page.locator('.editor-form').waitFor()
  ctx.on('request',req => {
    if (req.method() !== 'GET') issues.push(req.method()+' '+req.url())
  })
  const input = page.locator('input[type=file]')
  for (const [name,mimeType,buffer] of [
    ['材料.txt','text/plain',Buffer.from(lines.join('\n'))],
    ['电子版.pdf','application/pdf',pdf],
    ['截图.png','image/png',png],
    ['扫描件.pdf','application/pdf',scan]
  ]) {
    await input.setInputFiles({name,mimeType,buffer})
    await page.locator('dialog textarea,.error').first().waitFor({timeout:60000})
    assert.equal(await page.locator('.error:visible').count(),0,name)
    const text = (await page.locator('dialog textarea').inputValue()).replace(/\s/g,'')
    for (const part of ['8000','杭州','2000']) assert(text.includes(part), name+' failed to read '+part)
    if (name === '扫描件.pdf') {
      await page.getByRole('button',{name:'写入材料'}).click()
      assert.match(await page.locator('.paper-input textarea').inputValue(),/杭州/)
    } else {
      await page.keyboard.press('Escape')
      assert.equal(await page.locator('.paper-input textarea').inputValue(),'')
    }
    console.log('PASS local preview',name)
  }
  await input.setInputFiles({name:'空文件.txt',mimeType:'text/plain',buffer:Buffer.alloc(0)})
  await page.locator('.error').filter({hasText:'非空'}).waitFor()
  assert.match(await page.locator('.paper-input textarea').inputValue(),/杭州/)
  assert.deepEqual(issues,[])
  console.log('PASS import cancellation, empty file, no external or write requests during preview')
} finally { await browser.close() }
