import { View } from 'react-native'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { useTheme } from '@/theme'

/**
 * A periwinkle strip behind the status bar. Screens draw edge to edge, so without it the content
 * scrolls up under the clock and battery icons. It matches the header, so at the top it can't be seen.
 */
export function StatusBarCover() {
  const theme = useTheme()
  const insets = useSafeAreaInsets()
  if (!insets.top) return null
  return (
    <View
      pointerEvents="none"
      style={{ position: 'absolute', top: 0, left: 0, right: 0, height: insets.top, backgroundColor: theme.hero }}
    />
  )
}
