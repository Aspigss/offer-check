export type ReaderProgress = (message: string) => void
const local = location.origin + '/readers/'
const cancelled = () => new DOMException('已取消', 'AbortError')

function tidy(text: string) {
  return text.replace(/\r\n?/g, '\n').replace(/\u0000/g, '')
    .replace(/(?<=[\u3400-\u9fff])[ \t]+(?=[\u3400-\u9fff])/g, '')
    .replace(/[ \t]+(?=[。！？，、：；])/g, '')
    .replace(/(?<=[。！？，、：；])[ \t]+/g, '')
    .replace(/[ \t]+\n/g, '\n').replace(/\n{3,}/g,'\n\n').trim()
}

async function recognize(input: File | HTMLCanvasElement, progress: ReaderProgress, signal: AbortSignal) {
  progress('正在加载本机文字识别组件…')
  const { default: ocr } = await import('tesseract.js')
  if (signal.aborted) throw cancelled()
  const worker = await ocr.createWorker('chi_sim', ocr.OEM.LSTM_ONLY, {
    workerPath: local + 'worker.min.js',
    corePath: local + 'core-lstm.wasm.js',
    langPath: local.slice(0, -1),
    workerBlobURL: false, gzip: true, cachePath: 'offercheck-zh-lstm-v1',
    logger: m => {
      if (m.status === 'recognizing text') progress('正在识别文字 ' + Math.round(m.progress * 100) + '%')
    }
  })
  const stop = () => { void worker.terminate() }
  try {
    if (signal.aborted) throw cancelled()
    signal.addEventListener('abort', stop, { once: true })
    await worker.setParameters({ tessedit_pageseg_mode: ocr.PSM.SINGLE_BLOCK, user_defined_dpi: '200' })
    const result = await worker.recognize(input)
    if (signal.aborted) throw cancelled()
    return tidy(result.data.text)
  } finally {
    signal.removeEventListener('abort', stop)
    await worker.terminate()
  }
}

async function readPdf(file: File, progress: ReaderProgress, signal: AbortSignal) {
  progress('正在浏览器中读取 PDF…')
  const pdf = await import('pdfjs-dist')
  const worker = await import('pdfjs-dist/build/pdf.worker.min.mjs?url')
  pdf.GlobalWorkerOptions.workerSrc = worker.default
  const task = pdf.getDocument({
    data: new Uint8Array(await file.arrayBuffer()), cMapUrl: local + 'cmaps/', cMapPacked: true,
    standardFontDataUrl: local + 'standard_fonts/', wasmUrl: local + 'wasm/',
    useWorkerFetch: true, useSystemFonts: true, maxImageSize: 16_000_000
  })
  const stop = () => { void task.destroy() }
  signal.addEventListener('abort', stop, { once: true })
  try {
    const doc = await task.promise
    if (doc.numPages > 12) throw new Error('请将材料拆分为不超过 12 页的 PDF')
    const pages: string[] = []
    for (let i = 1; i <= doc.numPages; i++) {
      if (signal.aborted) throw cancelled()
      const page = await doc.getPage(i)
      const label = '第 ' + i + '/' + doc.numPages + ' 页 · '
      progress(label + '正在提取文字')
      const content = await page.getTextContent()
      let text = tidy(content.items.map(part => 'str' in part ? part.str + (part.hasEOL ? '\n' : '') : '').join(''))
      if (!text) {
        const canvas = document.createElement('canvas')
        const natural = page.getViewport({ scale: 1 })
        const viewport = page.getViewport({ scale: Math.min(2.5, 2100 / Math.max(natural.width, natural.height)) })
        canvas.width = Math.ceil(viewport.width)
        canvas.height = Math.ceil(viewport.height)
        await page.render({ canvas, viewport }).promise
        text = await recognize(canvas, m => progress(label + m), signal)
        canvas.width = canvas.height = 1
      }
      pages.push(text)
      page.cleanup()
    }
    return pages.join('\n').trim()
  } catch (error) {
    if (error instanceof Error && error.name === 'PasswordException') throw new Error('请先解除 PDF 密码保护再导入')
    throw error
  } finally {
    signal.removeEventListener('abort', stop)
    await task.destroy()
  }
}

export async function readLocalFile(file: File, progress: ReaderProgress, signal: AbortSignal) {
  if (!file.size || file.size > 12 * 1024 * 1024) throw new Error('请选择非空且不超过 12 MB 的文件')
  let result = ''
  if (file.type === 'text/plain' || /\.txt$/i.test(file.name)) {
    const bytes = await file.arrayBuffer()
    try { result = new TextDecoder('utf-8', { fatal: true }).decode(bytes) }
    catch { result = new TextDecoder('gb18030').decode(bytes) }
    result = result.replace(/\r\n?/g, '\n').replace(/\u0000/g, '').trim()
  } else if (file.type === 'application/pdf' || /\.pdf$/i.test(file.name)) {
    result = await readPdf(file, progress, signal)
  } else if (/^image\/(png|jpeg|webp)$/i.test(file.type) || /\.(png|jpe?g|webp)$/i.test(file.name)) {
    const bitmap = await createImageBitmap(file)
    const pixels = bitmap.width * bitmap.height
    bitmap.close()
    if (pixels > 16_000_000) throw new Error('图片尺寸过大，请先截取有用的文字区域')
    result = await recognize(file, progress, signal)
  } else throw new Error('支持 PDF、TXT、PNG、JPG 和 WebP 文件')
  if (signal.aborted) throw cancelled()
  if (!result.trim()) throw new Error('没有提取到可用文字，请换一张清晰截图或直接粘贴原文')
  return result
}
