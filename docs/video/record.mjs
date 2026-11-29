// Records a Stageshow example to MP4 on the kit's virtual clock: one fixed
// frame at a time, each screenshotted at 2x and piped into ffmpeg.
// usage: node record.mjs <url> <out.mp4> <seconds> [fps]
import { spawn } from 'node:child_process'
import { createRequire } from 'node:module'
const require = createRequire(process.env.STAGESHOW + '/package.json')
const { chromium } = require('playwright-core')

const [url, out, seconds, fpsArg] = process.argv.slice(2)
const fps = Number(fpsArg || 60)
const frames = Math.round(Number(seconds) * fps)

const browser = await chromium.launch({ channel: 'chrome' })
const page = await browser.newPage({ viewport: { width: 960, height: 540 }, deviceScaleFactor: 2 })
await page.addStyleTag({ content: '' }).catch(() => {})
await page.goto(url)
await page.waitForFunction(() => window.__stageshow?.clock)
for (let i = 0; i < 300; i++) {
  if (await page.evaluate(() => !!document.querySelector('#example .ss-stage'))) break
  await page.evaluate(() => window.__stageshow.clock.step(1))
}
console.log('stage mounted at clock frame', await page.evaluate(() => window.__stageshow.clock.frame))
await page.addStyleTag({ content: 'html,body{margin:0!important;padding:0!important;background:#e4e0f2} #root{padding:0!important;margin:0!important}' })
await page.evaluate(() => window.postMessage({ type: 'stageshow:control', playing: false, visible: true }, location.origin))
await page.evaluate(() => document.fonts.ready)
await page.evaluate(() => window.__stageshow.clock.step(2))
const stage = page.locator('#example .ss-stage').first()
const box = await stage.boundingBox()
console.log('stage box', box)

const ff = spawn('ffmpeg', ['-y', '-loglevel', 'error', '-f', 'image2pipe', '-framerate', String(fps), '-i', '-',
  '-vf', 'scale=1920:1080:flags=lanczos,format=yuv420p', '-c:v', 'libx264', '-preset', 'slow', '-crf', '16', '-movflags', '+faststart', out], { stdio: ['pipe', 'inherit', 'inherit'] })

for (let i = 0; i < frames; i++) {
  const png = await page.screenshot({ clip: box, type: 'png' })
  if (!ff.stdin.write(png)) await new Promise((r) => ff.stdin.once('drain', r))
  await page.evaluate((n) => window.__stageshow.clock.step(n), Math.round(60 / fps))
  if (i % 120 === 0) console.log(`frame ${i}/${frames}`)
}
ff.stdin.end()
await new Promise((r) => ff.on('close', r))
await browser.close()
console.log('wrote', out)
