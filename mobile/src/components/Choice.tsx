import type { ReactNode } from 'react'
import { Pressable, type StyleProp, type ViewStyle } from 'react-native'
import { radius, useTheme } from '@/theme'
import { Text } from './Text'

/** A selectable chip (one of several options), outlined when selected. */
export function Choice({
  label,
  selected,
  onPress,
  children,
  style,
  accessibilityLabel,
}: {
  label?: string
  selected: boolean
  onPress: () => void
  children?: ReactNode
  style?: StyleProp<ViewStyle>
  accessibilityLabel?: string
}) {
  const theme = useTheme()
  return (
    <Pressable
      accessibilityRole="radio"
      accessibilityState={{ selected }}
      accessibilityLabel={accessibilityLabel ?? label}
      onPress={onPress}
      style={[
        {
          paddingHorizontal: 14,
          paddingVertical: 9,
          borderRadius: radius.control,
          borderWidth: 2,
          borderColor: selected ? theme.text : theme.fieldLine,
          backgroundColor: selected ? theme.sunSoft : theme.surface,
          alignItems: 'center',
          justifyContent: 'center',
        },
        style,
      ]}
    >
      {children ?? (
        <Text weight={selected ? 'semibold' : 'medium'} style={{ fontSize: 15 }}>
          {label}
        </Text>
      )}
    </Pressable>
  )
}
