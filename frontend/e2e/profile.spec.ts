import { expect, test } from '@playwright/test'
import { PASSWORD, signUpInBrowser } from './helpers.ts'

test('a user renames themselves and changes their password', async ({ page }) => {
  await page.goto('/')
  const email = await signUpInBrowser(page, 'Profile Tester')
  await page.getByRole('link', { name: 'Profile' }).first().click()

  // Rename.
  await page.getByRole('button', { name: 'Edit profile' }).click()
  await page.getByLabel('Your name').fill('Profile Renamed')
  await page.getByRole('button', { name: 'Save changes' }).click()
  await expect(page.getByText('Profile saved.')).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Profile Renamed' })).toBeVisible()

  // A wrong current password is refused; the right one works.
  await page.getByRole('button', { name: 'Edit profile' }).click()
  await page.getByLabel('Current password').fill('not-my-password')
  await page.getByLabel('New password').fill('a-brand-new-pass')
  await page.getByRole('button', { name: 'Change password' }).click()
  await expect(page.getByText('Current password is incorrect')).toBeVisible()
  await page.getByLabel('Current password').fill(PASSWORD)
  await page.getByRole('button', { name: 'Change password' }).click()
  await expect(page.getByText('Password changed.')).toBeVisible()
  await page.keyboard.press('Escape')

  // Signing in again needs the new password.
  await page.getByRole('button', { name: 'Log out' }).click()
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password', { exact: true }).fill('a-brand-new-pass')
  await page.getByRole('button', { name: 'Log in' }).click()
  await expect(page.getByText(/You're owed/).first()).toBeVisible()
})
