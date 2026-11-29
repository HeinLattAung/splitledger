import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react'
import { Pressable, View } from 'react-native'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { Text } from '@/components/Text'
import { useTheme } from '@/theme'

interface Toast {
  message: string
  actionLabel?: string
  action?: () => void | Promise<void>
}

const ToastContext = createContext<(toast: Toast) => void>(() => {})

/** Shows one short message at a time near the bottom of the screen, with an optional action such as Undo. */
export function ToastProvider({ children }: { children: ReactNode }) {
  const theme = useTheme()
  const insets = useSafeAreaInsets()
  const [toast, setToast] = useState<Toast | null>(null)
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)

  const show = useCallback((next: Toast) => {
    clearTimeout(timer.current)
    setToast(next)
    timer.current = setTimeout(() => setToast(null), next.action ? 6000 : 3500)
  }, [])
  useEffect(() => () => clearTimeout(timer.current), [])

  return (
    <ToastContext.Provider value={show}>
      {children}
      {toast && (
        <View
          accessibilityLiveRegion="polite"
          style={{
            position: 'absolute',
            left: 16,
            right: 16,
            // Above a screen's bottom button bar or the tab bar.
            bottom: insets.bottom + 96,
            flexDirection: 'row',
            alignItems: 'center',
            gap: 12,
            backgroundColor: theme.text,
            borderRadius: 16,
            paddingVertical: 8,
            paddingLeft: 16,
            paddingRight: 8,
            minHeight: 52,
          }}
        >
          <Text style={{ flex: 1, color: theme.surface, fontSize: 15 }}>{toast.message}</Text>
          {toast.action && (
            <Pressable
              accessibilityRole="button"
              onPress={() => {
                const action = toast.action!
                setToast(null)
                void action()
              }}
              style={{ backgroundColor: theme.sun, borderRadius: 18, paddingHorizontal: 14, paddingVertical: 9 }}
            >
              <Text weight="semibold" style={{ color: theme.onHero, fontSize: 15 }}>
                {toast.actionLabel ?? 'Undo'}
              </Text>
            </Pressable>
          )}
        </View>
      )}
    </ToastContext.Provider>
  )
}

export function useToast() {
  return useContext(ToastContext)
}
