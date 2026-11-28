import { expect, test } from '@playwright/test'
import { apiAs, registerByApi, signUpInBrowser } from './helpers.ts'

test('someone without an account joins a group from an invite link', async ({ page, request }) => {
  const owner = await registerByApi(request, 'Owner Tester')
  const group = await apiAs<{ id: string }>(request, owner, '/api/groups', { name: 'Flat 9C', currency: 'EUR' })
  const invite = await apiAs<{ code: string }>(request, owner, `/api/groups/${group.id}/invites`, { expiresInDays: 7 })

  // Opening the link signed out goes to sign-up, then straight back to the invite.
  await page.goto(`/join/${invite.code}`)
  await expect(page.getByRole('heading', { name: 'Create your account' })).toBeVisible()
  await signUpInBrowser(page, 'Guest Tester', { switchToSignUp: false })

  await expect(page.getByText('Owner Tester invited you to')).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Flat 9C' })).toBeVisible()
  await page.getByRole('button', { name: 'Join Flat 9C' }).click()

  await expect(page).toHaveURL(new RegExp(`/groups/${group.id}$`))
  await expect(page.getByText('You and Owner Tester, paying in EUR')).toBeVisible()
})

test('a wrong password shows a clear message', async ({ page, request }) => {
  const account = await registerByApi(request, 'Careful Tester')

  await page.goto('/signin')
  await page.getByLabel('Email').fill(account.email)
  await page.getByLabel('Password', { exact: true }).fill('not-the-password')
  await page.getByRole('button', { name: 'Log in' }).click()

  await expect(page.getByRole('alert')).toHaveText('Invalid email or password.')
  await expect(page).toHaveURL(/\/signin/)
})
