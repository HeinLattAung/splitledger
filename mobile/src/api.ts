import type {
  ActivityPage,
  AuthResponse,
  InviteAccepted,
  InviteCreated,
  InvitePreview,
  Expense,
  ExpenseInput,
  GroupBalances,
  GroupDetail,
  GroupIcon,
  GroupSummary,
  Member,
  MoneySummary,
  Problem,
  Settlement,
  Transaction,
  TransactionInput,
  TransactionPage,
  TransactionQuery,
} from '@web/api/types'
import { RETRY_DELAYS_MS, WAKING_MESSAGE, canRetry, createWakingSignal, isWaking, sleep } from '@web/lib/wake'
import { randomUUID } from 'expo-crypto'

/**
 * The SplitLedger API. Defaults to the live API; set EXPO_PUBLIC_API_URL to use another one
 * (for a backend on your computer, use its network address, e.g. http://192.168.1.20:8080/api,
 * because "localhost" on a phone means the phone itself).
 */
export const API_URL = process.env.EXPO_PUBLIC_API_URL ?? 'https://splitledger-kohl.vercel.app/api'

/** The website, for links people open in a browser (invite links work for anyone, with or without the app). */
export const WEB_URL = process.env.EXPO_PUBLIC_WEB_URL ?? 'https://splitledger-kohl.vercel.app'

/**
 * Starts waking the sleeping server as soon as the app opens, so it's usually up by the time
 * someone has typed their email and password. Fire and forget: nothing waits on the answer.
 */
export function wakeServer(): void {
  fetch(API_URL + '/health').catch(() => {})
}

/** An API error with the server's RFC 7807 problem details. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly problem: Problem,
  ) {
    super(problem.detail ?? problem.title ?? `Request failed (${status})`)
  }

  /** Field-level validation messages, e.g. { email: "isn't a valid email address" }. */
  get fieldErrors(): Record<string, string> {
    return this.problem.errors ?? {}
  }
}

/** Whether a request is waiting for the sleeping server to wake, for the "waking up" notice. */
export const serverWaking = createWakingSignal()

let getToken: () => string | null = () => null
let onUnauthorized: () => void = () => {}

/** Connects the client to the signed-in session (see auth.tsx). */
export function connectSession(token: () => string | null, unauthorized: () => void) {
  getToken = token
  onUnauthorized = unauthorized
}

/** A fresh key per user action, so a retried save can't create a duplicate. */
export function newIdempotencyKey(): string {
  return randomUUID()
}

async function request<T>(method: string, path: string, body?: unknown, idempotencyKey?: string): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  const token = getToken()
  if (token) headers.Authorization = `Bearer ${token}`

  const send = () =>
    fetch(API_URL + path, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
    })

  let response: Response
  try {
    response = await send()
    // The server may be asleep: wait for it and try again, when doing so can't repeat anything.
    if (isWaking(response.status) && canRetry(method, path, idempotencyKey)) {
      serverWaking.start()
      try {
        for (const delay of RETRY_DELAYS_MS) {
          if (!isWaking(response.status)) break
          await sleep(delay)
          response = await send()
        }
      } finally {
        serverWaking.stop()
      }
    }
  } catch {
    throw new ApiError(0, { title: 'Offline', detail: "Can't reach SplitLedger. Check your connection and try again." })
  }

  if (isWaking(response.status)) throw new ApiError(response.status, { title: 'Waking up', detail: WAKING_MESSAGE })
  if (response.status === 401 && token) onUnauthorized()
  if (!response.ok) {
    const problem = (await response.json().catch(() => ({}))) as Problem
    throw new ApiError(response.status, problem)
  }
  return response.status === 204 ? (undefined as T) : ((await response.json()) as T)
}

export const api = {
  register: (body: { email: string; password: string; fullName: string; defaultCurrency: string }) =>
    request<AuthResponse>('POST', '/auth/register', body),
  login: (body: { email: string; password: string }) => request<AuthResponse>('POST', '/auth/login', body),
  updateProfile: (body: { fullName: string; email: string; defaultCurrency: string; currentPassword?: string }) =>
    request<AuthResponse>('PUT', '/me', body),
  changePassword: (body: { currentPassword: string; newPassword: string }) =>
    request<void>('PUT', '/me/password', body),
  groups: () => request<GroupSummary[]>('GET', '/groups'),
  group: (groupId: string) => request<GroupDetail>('GET', `/groups/${groupId}`),
  balances: (groupId: string) => request<GroupBalances>('GET', `/groups/${groupId}/balances`),
  createGroup: (body: { name: string; currency: string; icon: GroupIcon }) =>
    request<GroupDetail>('POST', '/groups', body),
  addMember: (groupId: string, email: string) => request<Member>('POST', `/groups/${groupId}/members`, { email }),

  expenses: (groupId: string) => request<Expense[]>('GET', `/groups/${groupId}/expenses`),
  createExpense: (groupId: string, body: ExpenseInput, idempotencyKey: string) =>
    request<Expense>('POST', `/groups/${groupId}/expenses`, body, idempotencyKey),
  updateExpense: (groupId: string, expenseId: string, body: ExpenseInput & { version: number }) =>
    request<Expense>('PUT', `/groups/${groupId}/expenses/${expenseId}`, body),
  deleteExpense: (groupId: string, expenseId: string) =>
    request<void>('DELETE', `/groups/${groupId}/expenses/${expenseId}`),

  settlements: (groupId: string) => request<Settlement[]>('GET', `/groups/${groupId}/settlements`),
  recordSettlement: (
    groupId: string,
    body: { payerId: string; payeeId: string; amount: number; settlementDate: string },
    idempotencyKey: string,
  ) => request<Settlement>('POST', `/groups/${groupId}/settlements`, body, idempotencyKey),
  deleteSettlement: (groupId: string, settlementId: string) =>
    request<void>('DELETE', `/groups/${groupId}/settlements/${settlementId}`),

  transactions: (query: TransactionQuery = {}) =>
    request<TransactionPage>('GET', `/me/transactions${queryString(query)}`),
  moneySummary: (range: { from?: string; to?: string } = {}) =>
    request<MoneySummary>('GET', `/me/transactions/summary${queryString(range)}`),
  createTransaction: (body: TransactionInput, idempotencyKey: string) =>
    request<Transaction>('POST', '/me/transactions', body, idempotencyKey),
  updateTransaction: (id: string, body: TransactionInput) =>
    request<Transaction>('PUT', `/me/transactions/${id}`, body),
  deleteTransaction: (id: string) => request<void>('DELETE', `/me/transactions/${id}`),

  activity: (groupId: string, params: { limit?: number; before?: string } = {}) =>
    request<ActivityPage>('GET', `/groups/${groupId}/activity${queryString(params)}`),

  createInvite: (groupId: string, expiresInDays: number) =>
    request<InviteCreated>('POST', `/groups/${groupId}/invites`, { expiresInDays }),
  revokeInvite: (groupId: string, inviteId: string) =>
    request<void>('DELETE', `/groups/${groupId}/invites/${inviteId}`),
  previewInvite: (code: string) => request<InvitePreview>('GET', `/invites/${encodeURIComponent(code)}`),
  acceptInvite: (code: string) => request<InviteAccepted>('POST', `/invites/${encodeURIComponent(code)}/accept`),
}

/** "?a=1&b=2" from the set (non-empty) values, or "" when there are none. */
function queryString(params: object): string {
  const parts = Object.entries(params)
    .filter(([, value]) => value !== undefined && value !== null && value !== '')
    .map(([key, value]) => `${encodeURIComponent(key)}=${encodeURIComponent(String(value))}`)
  return parts.length ? `?${parts.join('&')}` : ''
}
