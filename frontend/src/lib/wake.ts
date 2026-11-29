/**
 * The API runs on a free server that sleeps after a quiet spell and takes up to a minute to wake.
 * While it wakes, the proxy in front of it answers 502, 503 or 504. The web and mobile clients use
 * these helpers to wait and retry the requests that are safe to repeat, and to tell people what's
 * going on instead of showing "Request failed (502)".
 */

/** Gateway statuses that mean "the server isn't up yet", not "your request was wrong". */
export function isWaking(status: number): boolean {
  return status === 502 || status === 503 || status === 504
}

/** Pauses between attempts: about 40 seconds of waiting in all, on top of each attempt's own time. */
export const RETRY_DELAYS_MS = [2000, 4000, 7000, 11000, 16000]

/**
 * Only requests that can't do anything twice are retried: reads, signing in, and saves that carry an
 * idempotency key (the server ignores a repeat of the same key). Anything else, like creating a group,
 * might already have gone through, so it isn't repeated without the person deciding to.
 */
export function canRetry(method: string, path: string, idempotencyKey?: string): boolean {
  return method === 'GET' || !!idempotencyKey || path === '/auth/login'
}

export const WAKING_MESSAGE = "SplitLedger's server is waking up. Try again in a moment."

/** Whether a request is waiting for the server right now, for a "waking up" notice. */
export function createWakingSignal() {
  let waiting = 0
  const listeners = new Set<(waking: boolean) => void>()
  const emit = () => listeners.forEach((listener) => listener(waiting > 0))
  return {
    start() {
      waiting++
      emit()
    },
    stop() {
      waiting = Math.max(0, waiting - 1)
      emit()
    },
    subscribe(listener: (waking: boolean) => void): () => void {
      listeners.add(listener)
      listener(waiting > 0)
      return () => listeners.delete(listener)
    },
  }
}

export const sleep = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms))
