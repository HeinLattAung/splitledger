// Takes the README screenshots and the demo GIF from a locally running SplitLedger.
//
// Needs: the API on :8080 with demo data (node scripts/seed-demo.mjs), the web app on :5173 (npm run dev),
// Google Chrome, and ffmpeg for the GIF. Run from frontend/: npm run screenshots
//
// Writes docs/screenshots/*.png and docs/demo.gif at the repository root.

import { execFileSync } from 'node:child_process'
import { mkdirSync, mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'
import { chromium } from '@playwright/test'

const APP = process.env.SPLITLEDGER_APP ?? 'http://localhost:5173'
const OUT = resolve(import.meta.dirname, '../../docs')
const SHOTS = join(OUT, 'screenshots')
const DEMO_EMAIL = 'alex@demo.splitledger.test'
const DEMO_PASSWORD = 'demo-pass-123' // the seed script's demo password (local test data only)

const PHONE = { viewport: { width: 390, height: 844 }, deviceScaleFactor: 2, isMobile: true, hasTouch: true }
const DESKTOP = { viewport: { width: 1440, height: 900 }, deviceScaleFactor: 1 }

async function signIn() {
  const res = await fetch(`${APP}/api/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: DEMO_EMAIL, password: DEMO_PASSWORD }),
  })
  if (!res.ok) throw new Error(`Demo sign-in failed (${res.status}). Is the API running with demo data?`)
  const auth = await res.json()
  return { token: auth.token, user: auth.user, expiresAt: Date.now() + (auth.expiresIn - 60) * 1000 }
}

/** A browser context that is already signed in (or signed out) and using the given theme. */
async function context(browser, device, { session, theme }) {
  const ctx = await browser.newContext({ reducedMotion: 'reduce', ...device, colorScheme: theme })
  await ctx.addInitScript(
    ([s, t]) => {
      if (s) localStorage.setItem('splitledger.session', s)
      else localStorage.removeItem('splitledger.session')
      localStorage.setItem('splitledger.theme', t)
    },
    [session ? JSON.stringify(session) : null, theme],
  )
  return ctx
}

async function open(page, path) {
  await page.goto(APP + path, { waitUntil: 'networkidle' })
  await page.waitForTimeout(300)
}

async function shot(page, name) {
  await page.screenshot({ path: join(SHOTS, `${name}.png`) })
  console.log(`  docs/screenshots/${name}.png`)
}

async function lisbonPath(page) {
  await open(page, '/')
  await page.getByText('Lisbon trip').click()
  await page.waitForLoadState('networkidle')
  await page.waitForTimeout(300)
  return new URL(page.url()).pathname
}

async function screenshots(browser, session) {
  console.log('Screenshots')
  mkdirSync(SHOTS, { recursive: true })

  // Phone, light
  let ctx = await context(browser, PHONE, { session, theme: 'light' })
  let page = await ctx.newPage()
  await open(page, '/')
  await shot(page, 'phone-groups')
  const group = await lisbonPath(page)
  await shot(page, 'phone-group')
  await open(page, '/payments')
  await page.getByText('Mai Tanaka owes you').click()
  await page.waitForTimeout(200)
  await shot(page, 'phone-payments')
  await open(page, '/profile')
  await shot(page, 'phone-profile')
  await ctx.close()

  // Desktop
  ctx = await context(browser, DESKTOP, { session, theme: 'light' })
  page = await ctx.newPage()
  await open(page, group)
  await shot(page, 'desktop-group')
  await ctx.close()

  ctx = await context(browser, DESKTOP, { session, theme: 'dark' })
  page = await ctx.newPage()
  await open(page, '/payments')
  await shot(page, 'desktop-payments-dark')
  await ctx.close()

  ctx = await context(browser, DESKTOP, { session: null, theme: 'light' })
  page = await ctx.newPage()
  await open(page, '/signin')
  await shot(page, 'desktop-signin')
  await ctx.close()
}

/** A phone walkthrough captured as frames, then joined into a GIF with ffmpeg. */
async function demoGif(browser, session) {
  console.log('Demo GIF')
  const frames = mkdtempSync(join(tmpdir(), 'splitledger-gif-'))
  const durations = []
  const ctx = await context(browser, { ...PHONE, deviceScaleFactor: 1 }, { session, theme: 'light' })
  const page = await ctx.newPage()
  const frame = async (seconds) => {
    await page.screenshot({ path: join(frames, `${String(durations.length).padStart(3, '0')}.png`) })
    durations.push(seconds)
  }

  await open(page, '/')
  await frame(1.6)
  await lisbonPath(page)
  await frame(1.8)
  await page.mouse.wheel(0, 700)
  await page.waitForTimeout(400)
  await frame(1.6)

  await page.getByRole('button', { name: 'Add an expense' }).click()
  await page.waitForTimeout(400)
  await frame(0.9)
  await page.getByLabel('What for?').pressSequentially('Taxi to the airport', { delay: 30 })
  await page.getByLabel(/Amount/).pressSequentially('48', { delay: 60 })
  await page.waitForTimeout(300)
  await frame(2.2)
  await page.keyboard.press('Escape') // closes without saving, so the demo data stays the same

  await open(page, '/payments')
  await frame(1.4)
  await page.getByText('Mai Tanaka owes you').click()
  await page.waitForTimeout(300)
  await frame(2.0)

  await open(page, '/profile')
  await frame(1.6)
  await page.getByRole('button', { name: 'Group spending' }).click()
  await page.waitForTimeout(300)
  await page.getByRole('button', { name: 'Month', exact: true }).click()
  await page.waitForTimeout(300)
  await frame(1.8)
  await page.getByRole('button', { name: 'Dark' }).click()
  await page.waitForTimeout(400)
  await frame(1.6)
  // Navigate inside the app (no reload), so the start-up script doesn't reset the theme.
  await page.getByRole('link', { name: 'Groups' }).click()
  await page.waitForLoadState('networkidle')
  await page.waitForTimeout(300)
  await frame(2.2)
  await ctx.close()

  // ffmpeg concat list with a duration per frame (the last frame is repeated so its duration applies).
  const list = durations.map((d, i) => `file '${String(i).padStart(3, '0')}.png'\nduration ${d}`).join('\n')
  execFileSync(
    'sh',
    ['-c', `cat > list.txt <<'EOF'\n${list}\nfile '${String(durations.length - 1).padStart(3, '0')}.png'\nEOF`],
    {
      cwd: frames,
    },
  )
  const gif = join(OUT, 'demo.gif')
  execFileSync(
    'ffmpeg',
    [
      '-y',
      '-loglevel',
      'error',
      '-f',
      'concat',
      '-safe',
      '0',
      '-i',
      'list.txt',
      '-vf',
      'fps=10,scale=360:-1:flags=lanczos,split[a][b];[a]palettegen=max_colors=96[p];[b][p]paletteuse=dither=bayer:bayer_scale=4',
      gif,
    ],
    { cwd: frames },
  )
  rmSync(frames, { recursive: true, force: true })
  console.log('  docs/demo.gif')
}

const browser = await chromium.launch({ channel: 'chrome' })
try {
  const session = await signIn()
  await screenshots(browser, session)
  await demoGif(browser, session)
} finally {
  await browser.close()
}
