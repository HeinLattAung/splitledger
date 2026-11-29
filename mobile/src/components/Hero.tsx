import type { ReactNode } from 'react'
import { View } from 'react-native'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { radius, useTheme } from '@/theme'
import { Text } from './Text'

/** The periwinkle header every main screen starts with, reaching up under the status bar. */
export function Hero({ children }: { children: ReactNode }) {
  const theme = useTheme()
  const insets = useSafeAreaInsets()
  return (
    <View
      style={{
        backgroundColor: theme.hero,
        borderBottomLeftRadius: radius.sheet,
        borderBottomRightRadius: radius.sheet,
        paddingTop: insets.top + 16,
        paddingHorizontal: 20,
        paddingBottom: 22,
        gap: 16,
      }}
    >
      {children}
    </View>
  )
}

/** One of the two "You're owed / You owe" boxes on the header. */
export function TotalBox({ label, value, tone }: { label: string; value: string; tone: 'owed' | 'owe' }) {
  const theme = useTheme()
  return (
    <View
      style={{
        // Two side by side; on very narrow phones they wrap onto two rows so large amounts fit.
        flexGrow: 1,
        flexBasis: 140,
        backgroundColor: theme.surface,
        borderRadius: 18,
        paddingVertical: 12,
        paddingHorizontal: 14,
        gap: 2,
      }}
    >
      <Text weight="medium" style={{ fontSize: 14 }}>
        {label}
      </Text>
      <Text
        weight="bold"
        style={{ fontSize: 24, color: tone === 'owed' ? theme.owed : theme.owe }}
        numberOfLines={1}
        adjustsFontSizeToFit
      >
        {value}
      </Text>
    </View>
  )
}
