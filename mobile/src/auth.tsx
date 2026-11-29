import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import type { AuthResponse, User } from '@web/api/types'
import { connectSession } from './api'
import { storage } from './storage'

const STORAGE_KEY = 'splitledger.session'

interface Session {
  token: string
  user: User
  expiresAt: number // epoch millis
}

interface AuthState {
  /** False until the saved session has been read from storage. */
  ready: boolean
  user: User | null
  signIn: (response: AuthResponse) => Promise<void>
  signOut: () => Promise<void>
}

const AuthContext = createContext<AuthState | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(null)
  const [ready, setReady] = useState(false)
  const current = useRef<Session | null>(null)
  current.current = session

  const signOut = useCallback(async () => {
    setSession(null)
    await storage.remove(STORAGE_KEY)
  }, [])

  const signIn = useCallback(async (response: AuthResponse) => {
    // Expire a minute early so we never send a token the server is about to reject.
    const next = {
      token: response.token,
      user: response.user,
      expiresAt: Date.now() + (response.expiresIn - 60) * 1000,
    }
    setSession(next)
    await storage.set(STORAGE_KEY, JSON.stringify(next))
  }, [])

  useEffect(() => {
    connectSession(
      () => {
        const s = current.current
        return s && s.expiresAt > Date.now() ? s.token : null
      },
      () => void signOut(),
    )
    storage
      .get(STORAGE_KEY)
      .then((raw) => {
        const saved = raw ? (JSON.parse(raw) as Session) : null
        if (saved && saved.expiresAt > Date.now()) setSession(saved)
      })
      .catch(() => {})
      .finally(() => setReady(true))
  }, [signOut])

  const value = useMemo(
    () => ({ ready, user: session?.user ?? null, signIn, signOut }),
    [ready, session, signIn, signOut],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthState {
  const auth = useContext(AuthContext)
  if (!auth) throw new Error('useAuth must be used inside <AuthProvider>')
  return auth
}
