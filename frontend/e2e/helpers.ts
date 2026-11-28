import type { APIRequestContext, Page } from '@playwright/test'

/** Test accounts share one throwaway password; every run uses fresh, unique emails. */
export const PASSWORD = 'e2e-pass-1234'

export function uniqueEmail(name: string): string {
  return `e2e-${name}-${Date.now()}-${Math.floor(Math.random() * 1e6)}@example.test`
}

export interface Account {
  token: string
  id: string
  email: string
  fullName: string
}

/** Creates an account straight through the API, for people the test doesn't drive in the browser. */
export async function registerByApi(request: APIRequestContext, fullName: string): Promise<Account> {
  const email = uniqueEmail(fullName.split(' ')[0].toLowerCase())
  const res = await request.post('/api/auth/register', {
    data: { email, password: PASSWORD, fullName, defaultCurrency: 'EUR' },
  })
  if (!res.ok()) throw new Error(`Register failed: ${res.status()} ${await res.text()}`)
  const body = await res.json()
  return { token: body.token, id: body.user.id, email, fullName }
}

/** Signs up through the sign-in screen, the way a new person would. */
export async function signUpInBrowser(page: Page, fullName: string, { switchToSignUp = true } = {}): Promise<string> {
  const email = uniqueEmail(fullName.split(' ')[0].toLowerCase())
  if (switchToSignUp) await page.getByRole('button', { name: 'Create an account' }).click()
  await page.getByLabel('Your name').fill(fullName)
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password', { exact: true }).fill(PASSWORD)
  await page.getByRole('button', { name: 'Create account' }).click()
  return email
}

/** Calls the API as `account`, failing the test on any error response. */
export async function apiAs<T>(request: APIRequestContext, account: Account, path: string, data: unknown): Promise<T> {
  const res = await request.post(path, { data, headers: { Authorization: `Bearer ${account.token}` } })
  if (!res.ok()) throw new Error(`POST ${path} failed: ${res.status()} ${await res.text()}`)
  return res.json()
}
