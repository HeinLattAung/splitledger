import { expect, test } from '@playwright/test'
import { registerByApi, signUpInBrowser } from './helpers.ts'

test('a new user creates a group, splits an expense and settles up', async ({ page, request }) => {
  const mai = await registerByApi(request, 'Mai Tester')

  // Sign up from the sign-in screen.
  await page.goto('/')
  await expect(page).toHaveURL(/\/signin/)
  await signUpInBrowser(page, 'Hein Tester')
  await expect(page.getByText('No groups yet')).toBeVisible()

  // Create a group; the icon follows the name.
  await page.getByRole('button', { name: 'Create your first group' }).click()
  await page.getByLabel('Group name').fill('Hua Hin trip')
  await expect(page.getByRole('button', { name: 'Trip' })).toHaveAttribute('aria-pressed', 'true')
  await page.getByRole('button', { name: 'Create group' }).click()
  await expect(page.getByRole('heading', { name: 'Hua Hin trip' })).toBeVisible()

  // Add Mai, who already has an account.
  await page.getByRole('button', { name: 'Invite' }).click()
  await page.getByLabel('Or add someone who already has an account').fill(mai.email)
  await page.getByRole('button', { name: 'Add to group' }).click()
  await expect(page.getByText('You and Mai Tester, paying in EUR')).toBeAttached()
  await page.keyboard.press('Escape')

  // Split €30.01 equally: the payer takes the extra cent, and the preview shows it before saving.
  await page.getByRole('button', { name: 'Add an expense' }).click()
  await page.getByLabel('What for?').fill('Seafood dinner')
  await page.getByLabel(/Amount/).fill('30.01')
  const shares = page.getByRole('list', { name: 'Who shares it' })
  await expect(shares.getByRole('listitem').filter({ hasText: 'You' })).toContainText('€15.01')
  await expect(shares.getByRole('listitem').filter({ hasText: 'Mai Tester' })).toContainText('€15.00')
  await page.getByRole('button', { name: 'Add expense', exact: true }).click()

  await expect(page.getByText('Added Seafood dinner.')).toBeVisible()
  await expect(page.getByText('Mai Tester owes')).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Settle up in 1 payment' })).toBeVisible()

  // Record Mai's payment, then undo it.
  await page.getByRole('button', { name: 'Record payment: Mai Tester pays you €15.00' }).click()
  await expect(page.getByText('Payment recorded: €15.00.')).toBeVisible()
  await expect(page.getByText('Everyone is even. Nothing to settle.')).toBeVisible()

  await page.getByRole('button', { name: 'Undo' }).click()
  await expect(page.getByText('Payment undone.')).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Settle up in 1 payment' })).toBeVisible()
})
