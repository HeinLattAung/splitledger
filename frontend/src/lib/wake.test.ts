import { describe, expect, it } from 'vitest'
import { canRetry, createWakingSignal, isWaking } from './wake'

describe('waking server', () => {
  it('treats gateway errors as the server waking, and nothing else', () => {
    expect([502, 503, 504].every(isWaking)).toBe(true)
    expect([400, 401, 404, 500].some(isWaking)).toBe(false)
  })

  it('retries only requests that cannot happen twice', () => {
    expect(canRetry('GET', '/groups')).toBe(true)
    expect(canRetry('POST', '/auth/login')).toBe(true)
    expect(canRetry('POST', '/groups/1/expenses', 'key-1')).toBe(true)
    expect(canRetry('POST', '/groups')).toBe(false)
    expect(canRetry('POST', '/auth/register')).toBe(false)
    expect(canRetry('DELETE', '/groups/1/expenses/2')).toBe(false)
  })

  it('reports waking while any request is waiting', () => {
    const signal = createWakingSignal()
    const seen: boolean[] = []
    signal.subscribe((waking) => seen.push(waking))
    signal.start()
    signal.start()
    signal.stop()
    signal.stop()
    expect(seen).toEqual([false, true, true, true, false])
  })
})
