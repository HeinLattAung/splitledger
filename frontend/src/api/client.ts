import { auth } from '../auth'
import { RETRY_DELAYS_MS, WAKING_MESSAGE, canRetry, createWakingSignal, isWaking, sleep } from '../lib/wake'
import type {
  GroupIcon,
  MoneySummary,
  Transaction,
  TransactionInput,
  TransactionPage,
  TransactionQuery,
  ActivityPage,
  AuthResponse,
  Expense,
  ExpenseInput,
  GroupBalances,
  GroupDetail,
  GroupSummary,
  InviteAccepted,
  InviteCreated,
  InvitePreview,
  Member,
  Problem,
  Settlement,
} from './types'

const BASE = import.meta.env.VITE_API_URL ?? '/api'

/**
 * Starts waking the sleeping server as soon as the app opens, so it's usually up by the time
 * someone has typed their email and password. Fire and forget: nothing waits on the answer.
 */
export function wakeServer(): void {
  fetch(BASE + '/health').catch(() => {})
}

/** An API error with the server's RFC 7807 problem details. */
export class ApiError extends Error {
  readonly status: number
  readonly problem: Problem

  constructor(status: number, problem: Problem) {
    super(problem.detail ?? problem.title ?? `Request failed (${status})`)
    this.status = status
    this.problem = problem
  }

  /** Field-level validation messages, e.g. { email: "isn't a valid email address" }. */
  get fieldErrors(): Record<string, string> {
    return this.problem.errors ?? {}
  }
}

/** Whether a request is waiting for the sleeping server to wake, for the "waking up" notice. */
export const serverWaking = createWakingSignal()

let onUnauthorized: () => void = () => {}

/** Called when the server rejects our token, so the app can send the user to sign in. */
export function setUnauthorizedHandler(handler: () => void) {
  onUnauthorized = handler
}

interface RequestOptions {
  body?: unknown
  idempotencyKey?: string
}

async function request<T>(method: string, path: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (options.body !== undefined) headers['Content-Type'] = 'application/json'
  if (options.idempotencyKey) headers['Idempotency-Key'] = options.idempotencyKey
  const token = auth.token
  if (token) headers.Authorization = `Bearer ${token}`

  const send = () =>
    fetch(BASE + path, {
      method,
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
    })

  let response: Response
  try {
    response = await send()
    // The server may be asleep: wait for it and try again, when doing so can't repeat anything.
    if (isWaking(response.status) && canRetry(method, path, options.idempotencyKey)) {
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
  if (response.status === 204) return undefined as T
  const text = await response.text()
  let json: unknown
  try {
    json = text ? JSON.parse(text) : undefined
  } catch {
    json = undefined // not JSON, e.g. a proxy's error page
  }

  if (!response.ok) {
    if (response.status === 401 && token) {
      auth.signOut()
      onUnauthorized()
    }
    throw new ApiError(response.status, (json as Problem) ?? {})
  }
  return json as T
}

/** A fresh key per user action, so a retried request can't create a duplicate. */
export function newIdempotencyKey(): string {
  return crypto.randomUUID()
}

export const api = {
  register: (body: { email: string; password: string; fullName: string; defaultCurrency: string }) =>
    request<AuthResponse>('POST', '/auth/register', { body }),
  login: (body: { email: string; password: string }) => request<AuthResponse>('POST', '/auth/login', { body }),
  updateProfile: (body: { fullName: string; email: string; defaultCurrency: string; currentPassword?: string }) =>
    request<AuthResponse>('PUT', '/me', { body }),
  changePassword: (body: { currentPassword: string; newPassword: string }) =>
    request<void>('PUT', '/me/password', { body }),

  groups: () => request<GroupSummary[]>('GET', '/groups'),
  group: (groupId: string) => request<GroupDetail>('GET', `/groups/${groupId}`),
  createGroup: (body: { name: string; currency?: string; description?: string; icon?: GroupIcon }) =>
    request<GroupDetail>('POST', '/groups', { body }),
  addMember: (groupId: string, email: string) =>
    request<Member>('POST', `/groups/${groupId}/members`, { body: { email } }),

  expenses: (groupId: string) => request<Expense[]>('GET', `/groups/${groupId}/expenses`),
  createExpense: (groupId: string, body: ExpenseInput, idempotencyKey: string) =>
    request<Expense>('POST', `/groups/${groupId}/expenses`, { body, idempotencyKey }),
  updateExpense: (groupId: string, expenseId: string, body: ExpenseInput & { version: number }) =>
    request<Expense>('PUT', `/groups/${groupId}/expenses/${expenseId}`, { body }),
  deleteExpense: (groupId: string, expenseId: string) =>
    request<void>('DELETE', `/groups/${groupId}/expenses/${expenseId}`),

  balances: (groupId: string) => request<GroupBalances>('GET', `/groups/${groupId}/balances`),

  settlements: (groupId: string) => request<Settlement[]>('GET', `/groups/${groupId}/settlements`),
  recordSettlement: (
    groupId: string,
    body: { payerId: string; payeeId: string; amount: number; settlementDate: string; note?: string },
    idempotencyKey: string,
  ) => request<Settlement>('POST', `/groups/${groupId}/settlements`, { body, idempotencyKey }),
  deleteSettlement: (groupId: string, settlementId: string) =>
    request<void>('DELETE', `/groups/${groupId}/settlements/${settlementId}`),

  activity: (groupId: string, params: { limit?: number; before?: string } = {}) => {
    const query = new URLSearchParams()
    if (params.limit) query.set('limit', String(params.limit))
    if (params.before) query.set('before', params.before)
    const qs = query.toString()
    return request<ActivityPage>('GET', `/groups/${groupId}/activity${qs ? `?${qs}` : ''}`)
  },

  createInvite: (groupId: string, expiresInDays: number) =>
    request<InviteCreated>('POST', `/groups/${groupId}/invites`, { body: { expiresInDays } }),
  revokeInvite: (groupId: string, inviteId: string) =>
    request<void>('DELETE', `/groups/${groupId}/invites/${inviteId}`),
  previewInvite: (code: string) => request<InvitePreview>('GET', `/invites/${encodeURIComponent(code)}`),
  acceptInvite: (code: string) => request<InviteAccepted>('POST', `/invites/${encodeURIComponent(code)}/accept`),

  transactions: (query: TransactionQuery = {}) =>
    request<TransactionPage>('GET', `/me/transactions${queryString(query)}`),
  moneySummary: (range: { from?: string; to?: string } = {}) =>
    request<MoneySummary>('GET', `/me/transactions/summary${queryString(range)}`),
  createTransaction: (body: TransactionInput, idempotencyKey: string) =>
    request<Transaction>('POST', '/me/transactions', { body, idempotencyKey }),
  updateTransaction: (id: string, body: TransactionInput) =>
    request<Transaction>('PUT', `/me/transactions/${id}`, { body }),
  deleteTransaction: (id: string) => request<void>('DELETE', `/me/transactions/${id}`),
}

/** "?a=1&b=2" from the set (non-empty) values, or "" when there are none. */
function queryString(params: object): string {
  const query = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') query.set(key, String(value))
  }
  const qs = query.toString()
  return qs ? `?${qs}` : ''
}
