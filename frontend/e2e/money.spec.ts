import { expect, test } from '@playwright/test'
import { signUpInBrowser } from './helpers.ts'

test('a user records income and an expense, filters them and sees the totals', async ({ page }) => {
  await page.goto('/')
  await signUpInBrowser(page, 'Money Tester')
  await page.getByRole('link', { name: 'Profile' }).first().click()
  await expect(page.getByRole('button', { name: 'My money' })).toHaveAttribute('aria-pressed', 'true')
  await expect(page.getByText(/Nothing in .* yet/)).toBeVisible()

  // Income: salary.
  await page.getByRole('button', { name: 'Income', exact: true }).first().click()
  await page.getByLabel(/Amount/).fill('2000')
  await page.getByRole('button', { name: 'Salary' }).click()
  await page.getByLabel(/Note/).fill('November salary')
  await page.getByRole('button', { name: 'Add income €2,000.00' }).click()
  await expect(page.getByText('Added income: €2,000.00.')).toBeVisible()

  // Expense: groceries.
  await page.getByRole('button', { name: 'Expense', exact: true }).click()
  await page.getByLabel(/Amount/).fill('45.50')
  await page.getByRole('button', { name: 'Food' }).click()
  await page.getByLabel(/Note/).fill('Groceries')
  await page.getByRole('button', { name: 'Add expense €45.50' }).click()
  await expect(page.getByText('Added expense: €45.50.')).toBeVisible()

  // Totals and the summary.
  const balance = page.getByLabel('Balance')
  await expect(balance).toContainText('€1,954.50')
  await expect(balance).toContainText('€2,000.00')
  await expect(balance).toContainText('€45.50')
  await expect(page.getByText('You kept €1,954.50, 98% of what came in.')).toBeVisible()

  // History, filtered to expenses and searched.
  const history = page.getByRole('region', { name: 'Transactions' })
  await expect(history.getByText('November salary')).toBeVisible()
  await history.getByRole('button', { name: 'Expenses' }).click()
  await expect(history.getByText('Groceries')).toBeVisible()
  await expect(history.getByText('November salary')).toBeHidden()
  await history.getByRole('button', { name: 'All', exact: true }).click()
  await history.getByLabel('Search notes').fill('salary')
  await expect(history.getByText('November salary')).toBeVisible()
  await expect(history.getByText('Groceries')).toBeHidden()

  // Edit the salary, then delete it.
  await history.getByText('November salary').click()
  await page.getByLabel(/Amount/).fill('2100')
  await page.getByRole('button', { name: 'Save changes' }).click()
  await expect(page.getByText('Changes saved.')).toBeVisible()
  await expect(balance).toContainText('€2,054.50')

  await history.getByText('November salary').click()
  await page.getByRole('button', { name: 'Delete' }).click()
  await page.getByRole('button', { name: 'Tap again to delete' }).click()
  await expect(page.getByText('Deleted salary, €2,100.00.')).toBeVisible()
  await expect(balance).toContainText('−€45.50')
})
