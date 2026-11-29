import { useEffect, useState } from 'react'
import { View } from 'react-native'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { serverWaking } from '@/api'
import { useTheme } from '@/theme'
import { Text } from './Text'

/** Shown while a request waits for the sleeping server to wake, so a slow first load isn't a mystery. */
export function WakingNotice() {
  const theme = useTheme()
  const insets = useSafeAreaInsets()
  const [waking, setWaking] = useState(false)
  useEffect(() => serverWaking.subscribe(setWaking), [])

  if (!waking) return null
  return (
    <View
      pointerEvents="none"
      accessibilityLiveRegion="polite"
      style={{ position: 'absolute', top: insets.top + 8, left: 16, right: 16, alignItems: 'center', zIndex: 90 }}
    >
      <View
        style={{
          flexDirection: 'row',
          alignItems: 'center',
          gap: 10,
          paddingVertical: 10,
          paddingHorizontal: 16,
          borderRadius: 999,
          backgroundColor: theme.text,
        }}
      >
        <View style={{ width: 8, height: 8, borderRadius: 4, backgroundColor: theme.hero }} />
        <Text weight="medium" style={{ fontSize: 14, color: theme.surface }}>
          Waking up the server. This can take up to a minute.
        </Text>
      </View>
    </View>
  )
}
