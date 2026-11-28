import { computed, reactive } from 'vue'
import type { AuthResponse, User } from './api/types'

const STORAGE_KEY = 'splitledger.session'

interface Session {
  token: string
  user: User
  expiresAt: number // epoch millis
}

function load(): Session | null {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return null
    const session = JSON.parse(raw) as Session
    return session.expiresAt > Date.now() ? session : null
  } catch {
    return null
  }
}

const state = reactive<{ session: Session | null }>({ session: load() })

export const auth = {
  get token(): string | null {
    const s = state.session
    if (!s || s.expiresAt <= Date.now()) return null
    return s.token
  },
  get user(): User | null {
    return state.session?.user ?? null
  },
  isSignedIn: computed(() => !!state.session && state.session.expiresAt > Date.now()),

  signIn(response: AuthResponse) {
    // Expire a minute early so we never send a token the server is about to reject.
    const session: Session = {
      token: response.token,
      user: response.user,
      expiresAt: Date.now() + (response.expiresIn - 60) * 1000,
    }
    state.session = session
    localStorage.setItem(STORAGE_KEY, JSON.stringify(session))
  },

  signOut() {
    state.session = null
    localStorage.removeItem(STORAGE_KEY)
  },
}
