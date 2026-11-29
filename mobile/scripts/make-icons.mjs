// Renders the app icon, Android adaptive icon layers, splash mark and favicon from one SVG mark,
// using the Chrome-based Playwright from the web app. Run from mobile/: node scripts/make-icons.mjs
import { resolve } from 'node:path'
import { chromium } from '../../frontend/node_modules/@playwright/test/index.mjs'

const PERIWINKLE = '#B7C0EE'
const PLUM = '#330C2F'
const OUT = resolve(import.meta.dirname, '../assets')

// A coin split in two: two half discs pulled apart, with a small dot for the split point.
function mark(color, scale = 1) {
  const r = 210 * scale
  const gap = 34 * scale
  return `
    <g transform="translate(512 512) rotate(-20)">
      <path d="M ${-gap} ${-r} A ${r} ${r} 0 0 0 ${-gap} ${r} Z" fill="${color}"/>
      <path d="M ${gap} ${-r} A ${r} ${r} 0 0 1 ${gap} ${r} Z" fill="${color}"/>
    </g>`
}

const svg = (body, background) =>
  `<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="0 0 1024 1024">${
    background ? `<rect width="1024" height="1024" fill="${background}"/>` : ''
  }${body}</svg>`

const icons = [
  // Full icon (iOS, Play Store listing): periwinkle square, plum mark.
  { file: 'icon.png', svg: svg(mark(PLUM), PERIWINKLE), size: 1024 },
  // Android adaptive icon: the system masks it, so the mark stays inside the central safe zone.
  { file: 'android-icon-foreground.png', svg: svg(mark(PLUM, 0.78)), size: 1024 },
  { file: 'android-icon-background.png', svg: svg('', PERIWINKLE), size: 1024 },
  { file: 'android-icon-monochrome.png', svg: svg(mark('#000000', 0.78)), size: 1024 },
  { file: 'splash-icon.png', svg: svg(mark(PLUM)), size: 1024 },
  { file: 'favicon.png', svg: svg(mark(PLUM), PERIWINKLE), size: 48 },
]

const browser = await chromium.launch({ channel: 'chrome' })
const page = await browser.newPage({ viewport: { width: 1024, height: 1024 } })
for (const icon of icons) {
  await page.setViewportSize({ width: icon.size, height: icon.size })
  await page.setContent(
    `<html><body style="margin:0;background:transparent">${icon.svg.replace('<svg ', `<svg style="width:${icon.size}px;height:${icon.size}px;display:block" `)}</body></html>`,
  )
  await page.screenshot({ path: resolve(OUT, icon.file), omitBackground: true })
  console.log(`  assets/${icon.file}`)
}
await browser.close()
