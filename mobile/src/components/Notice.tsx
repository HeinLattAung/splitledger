import type { ReactNode } from 'react'
import { View } from 'react-native'
import { useTheme } from '@/theme'
import { Text } from './Text'

/** A short message in a tinted box: a warning, good news, or a neutral hint. */
export function Notice({ tone = 'sun', children }: { tone?: 'warn' | 'good' | 'sun'; children: ReactNode }) {
  const theme = useTheme()
  const background = { warn: theme.oweSoft, good: theme.tiles.mint, sun: theme.sunSoft }[tone]
  return (
    <View
      accessibilityRole={tone === 'warn' ? 'alert' : undefined}
      style={{ backgroundColor: background, borderRadius: 14, paddingVertical: 10, paddingHorizontal: 14 }}
    >
      <Text style={{ fontSize: 14, lineHeight: 20 }}>{children}</Text>
    </View>
  )
}
