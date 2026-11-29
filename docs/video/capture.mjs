// Captures the real app screens the promo video is built from.
// Needs the API on :8080 with demo data and the web app on :5173, like frontend/scripts/screenshots.mjs.
// Run from frontend/: node ../docs/video/capture.mjs
// Writes docs/video/screens/*.png (phone screens at 393×798, the iPhone screen under its status bar, 2x; some are full-page so the video can scroll them).

import { mkdirSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { createRequire } from 'node:module'
const { chromium } = createRequire(resolve(import.meta.dirname, '../../frontend/package.json'))('@playwright/test')

const APP = process.env.SPLITLEDGER_APP ?? 'http://localhost:5173'
const OUT = resolve(import.meta.dirname, 'screens')
const DEMO_EMAIL = 'alex@demo.splitledger.test'
const DEMO_PASSWORD = 'demo-pass-123' // the seed script's demo password (local test data only)
const PHONE = { viewport: { width: 393, height: 798 }, deviceScaleFactor: 2, isMobile: true, hasTouch: true }
const DESKTOP = { viewport: { width: 1440, height: 900 }, deviceScaleFactor: 1 }

mkdirSync(OUT, { recursive: true })

const res = await fetch(`${APP}/api/auth/login`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ email: DEMO_EMAIL, password: DEMO_PASSWORD }),
})
if (!res.ok) throw new Error(`Demo sign-in failed (${res.status})`)
const auth = await res.json()
const session = { token: auth.token, user: auth.user, expiresAt: Date.now() + (auth.expiresIn - 60) * 1000 }

const browser = await chromium.launch({ channel: 'chrome' })

async function context(device, { signedIn = true, theme = 'light' } = {}) {
  const ctx = await browser.newContext({ reducedMotion: 'reduce', ...device, colorScheme: theme })
  await ctx.addInitScript(
    ([s, t]) => {
      if (s) localStorage.setItem('splitledger.session', s)
      else localStorage.removeItem('splitledger.session')
      localStorage.setItem('splitledger.theme', t)
    },
    [signedIn ? JSON.stringify(session) : null, theme],
  )
  return ctx
}
const open = async (page, path) => {
  await page.goto(APP + path, { waitUntil: 'networkidle' })
  await page.waitForTimeout(400)
}
const shot = async (page, name, fullPage = false) => {
  await page.waitForTimeout(250)
  // A full page is scrolled in the video under a pinned tab bar, so leave out what's fixed to the screen
  const hidden = fullPage
    ? await page.evaluate(() =>
        [...document.querySelectorAll('body *')]
          .filter((el) => getComputedStyle(el).position === 'fixed')
          .map((el) => ((el.dataset.hiddenForShot = '1'), (el.style.visibility = 'hidden'), el)).length,
      )
    : 0
  await page.screenshot({ path: join(OUT, `${name}.png`), fullPage })
  if (hidden) await page.evaluate(() => document.querySelectorAll('[data-hidden-for-shot]').forEach((el) => ((el.style.visibility = ''), delete el.dataset.hiddenForShot)))
  console.log(`  ${name}.png`)
}

try {
  // Light phone
  let ctx = await context(PHONE)
  let page = await ctx.newPage()
  await open(page, '/')
  await shot(page, 'groups')

  await page.getByText('Lisbon trip').click()
  await page.waitForLoadState('networkidle')
  await page.waitForTimeout(400)
  const lisbon = new URL(page.url()).pathname
  await shot(page, 'group')
  await shot(page, 'group-full', true)

  await page.getByRole('button', { name: 'Add an expense' }).click()
  await page.waitForTimeout(500)
  await shot(page, 'add-0')
  await page.getByLabel('What for?').pressSequentially('Fado night tickets', { delay: 20 })
  await shot(page, 'add-1')
  await page.getByLabel(/Amount/).pressSequentially('96', { delay: 40 })
  await page.waitForTimeout(300)
  await shot(page, 'add-2')
  await page.keyboard.press('Escape') // closes without saving, so the demo data stays the same
  await page.waitForTimeout(300)

  await open(page, '/payments')
  await shot(page, 'payments')
  await page.getByText('Mai Tanaka owes you').click()
  await page.waitForTimeout(400)
  await shot(page, 'payments-open')

  await open(page, '/activity')
  await shot(page, 'activity')
  await shot(page, 'activity-full', true)

  await open(page, '/profile')
  await shot(page, 'money')
  await shot(page, 'money-full', true)
  await page.getByRole('button', { name: 'Group spending' }).click()
  await page.waitForTimeout(400)
  await shot(page, 'spending-week')
  await page.getByRole('button', { name: 'Month', exact: true }).click()
  await page.waitForTimeout(400)
  await shot(page, 'spending-month')
  await shot(page, 'spending-full', true)

  await open(page, lisbon)
  await page.getByRole('button', { name: 'Invite' }).click()
  await page.waitForTimeout(600)
  await shot(page, 'invite')
  await ctx.close()

  // Dark phone
  ctx = await context(PHONE, { theme: 'dark' })
  page = await ctx.newPage()
  await open(page, '/')
  await shot(page, 'dark-groups')
  await open(page, lisbon)
  await shot(page, 'dark-group')
  await ctx.close()

  // Signed out phone
  ctx = await context(PHONE, { signedIn: false })
  page = await ctx.newPage()
  await open(page, '/signin')
  await shot(page, 'signin')
  await ctx.close()

  // Desktop
  ctx = await context(DESKTOP)
  page = await ctx.newPage()
  await open(page, lisbon)
  await shot(page, 'desktop-group')
  await ctx.close()
} finally {
  await browser.close()
}
