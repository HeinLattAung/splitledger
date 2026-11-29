import type { ReactNode } from 'react'
import { View } from 'react-native'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { useTheme } from '@/theme'

/** Widest the app gets. Phones are narrower and use their full width; tablets get a centred column. */
export const CONTENT_MAX_WIDTH = 640

/**
 * Keeps every screen in a phone-width column, so on a tablet rows and buttons don't stretch across
 * the whole display and amounts stay next to the names they belong to.
 */
export function ContentColumn({ children }: { children: ReactNode }) {
  const theme = useTheme()
  const insets = useSafeAreaInsets()
  return (
    <View style={{ flex: 1, alignItems: 'center', backgroundColor: theme.bg }}>
      {/* On tablets the status bar runs past the column; keep it periwinkle so its dark icons stay readable. */}
      <View
        pointerEvents="none"
        style={{ position: 'absolute', top: 0, left: 0, right: 0, height: insets.top, backgroundColor: theme.hero }}
      />
      <View style={{ flex: 1, width: '100%', maxWidth: CONTENT_MAX_WIDTH, overflow: 'hidden' }}>{children}</View>
    </View>
  )
}
