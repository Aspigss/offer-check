// Host language packs, workers and PDF fonts ourselves. No user document or image goes to a CDN.
import { cp, mkdir, readFile, writeFile } from 'node:fs/promises'
import { gzipSync, gunzipSync } from 'node:zlib'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'

const root = fileURLToPath(new URL('../', import.meta.url))
const out = join(root, 'public', 'readers')
await mkdir(out, { recursive: true })
async function file(name, source) {
  await cp(join(root, 'node_modules', source), join(out, name), { recursive: true, force: true })
}
// Tesseract 4's Chinese pack includes legacy-only configuration names. The LSTM-only
// runtime has no such settings. Comment them out in the distributed copy's text
// header without changing the component offsets, trained weights or dictionaries.
const language = join(root, 'node_modules/@tesseract.js-data/chi_sim/4.0.0_best_int/chi_sim.traineddata.gz')
const payload = gunzipSync(await readFile(language))
const from = Number(payload.readBigInt64LE(4))
const to = Number(payload.readBigInt64LE(4 + 17 * 8))
if (from !== 196 || to !== 2162) throw new Error('Unexpected Chinese language pack layout')
const legacy = new Set(['language_model_ngram_on', 'segsearch_max_char_wh_ratio',
  'language_model_ngram_space_delimited_language', 'language_model_use_sigmoidal_certainty',
  'language_model_ngram_nonmatch_score', 'classify_integer_matcher_multiplier',
  'assume_fixed_pitch_char_segment', 'allow_blob_division'])
const header = payload.toString('latin1', from, to).split('\n').map(line =>
  legacy.has(line.split(/\s+/)[0]) ? '#' + line.substring(1) : line).join('\n')
payload.write(header, from, to - from, 'latin1')
await writeFile(join(out, 'chi_sim.traineddata.gz'), gzipSync(payload))
await writeFile(join(out, 'chinese-model-notice.txt'),
  'Tesseract chi_sim 4.0.0_best_int (Apache-2.0), distributed via @tesseract.js-data/chi_sim.\n' +
  'OfferCheck comments out eight unsupported legacy config names. Model weights are unchanged.\n' +
  'https://github.com/tesseract-ocr/tessdata_fast\nSee core-license.txt for the Apache License 2.0.\n')
await file('worker.min.js', 'tesseract.js/dist/worker.min.js')
await file('core-lstm.wasm.js', 'tesseract.js-core/tesseract-core-lstm.wasm.js')
await file('tesseract-license.txt', 'tesseract.js/LICENSE.md')
await file('core-license.txt', 'tesseract.js-core/LICENSE')
await file('worker-license.txt', 'tesseract.js/dist/worker.min.js.LICENSE.txt')
await file('pdf-license.txt', 'pdfjs-dist/LICENSE')
await file('lucide-license.txt', '@lucide/vue/LICENSE')
await file('inter-license.txt', '@fontsource-variable/inter/LICENSE')
await file('noto-license.txt', '@fontsource-variable/noto-sans-sc/LICENSE')
for (const dir of ['cmaps', 'standard_fonts', 'wasm']) await file(dir, 'pdfjs-dist/' + dir)
