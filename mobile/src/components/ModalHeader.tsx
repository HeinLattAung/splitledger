import { router } from 'expo-router'
import { Pressable, View } from 'react-native'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { useTheme } from '@/theme'
import { Icon, icons } from './Icon'
import { Text } from './Text'
import { closeScreen } from '@/navigation'

/** Title and close button for screens that open over another one (add an expense, new group...). */
export function ModalHeader({ title, subtitle }: { title: string; subtitle?: string }) {
  const theme = useTheme()
  const insets = useSafeAreaInsets()
  return (
    <View
      style={{
        flexDirection: 'row',
        alignItems: 'flex-start',
        gap: 12,
        paddingTop: Math.max(insets.top, 16) + 4,
        paddingHorizontal: 20,
        paddingBottom: 12,
      }}
    >
      <View style={{ flex: 1, gap: 2 }}>
        <Text weight="bold" style={{ fontSize: 22 }} accessibilityRole="header">
          {title}
        </Text>
        {subtitle ? <Text style={{ fontSize: 14, color: theme.textMuted }}>{subtitle}</Text> : null}
      </View>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel="Close"
        onPress={() => closeScreen()}
        style={{
          width: 44,
          height: 44,
          borderRadius: 22,
          backgroundColor: theme.surfaceSunken,
          alignItems: 'center',
          justifyContent: 'center',
        }}
      >
        <Icon path={icons.close} size={20} strokeWidth={2.4} color={theme.text} />
      </Pressable>
    </View>
  )
}
