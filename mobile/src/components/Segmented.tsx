import { Pressable, View } from 'react-native'
import { useTheme } from '@/theme'
import { Text } from './Text'

/** A row of mutually exclusive options, such as Equally / Exact amounts. */
export function Segmented<T extends string>({
  options,
  value,
  onChange,
  label,
  onHero = false,
}: {
  options: readonly { value: T; label: string }[]
  value: T
  onChange: (value: T) => void
  label: string
  /** On the marigold header: a light track and a dark plum selection in both themes. */
  onHero?: boolean
}) {
  const theme = useTheme()
  return (
    <View
      accessibilityRole="radiogroup"
      accessibilityLabel={label}
      style={{
        flexDirection: 'row',
        padding: 4,
        borderRadius: 22,
        backgroundColor: onHero ? theme.heroTrack : theme.surfaceSunken,
      }}
    >
      {options.map((option) => {
        const selected = option.value === value
        return (
          <Pressable
            key={option.value}
            accessibilityRole="radio"
            accessibilityState={{ selected }}
            onPress={() => onChange(option.value)}
            style={{
              flex: 1,
              minHeight: 40,
              borderRadius: 18,
              alignItems: 'center',
              justifyContent: 'center',
              backgroundColor: selected ? (onHero ? theme.heroControl : theme.primary) : 'transparent',
            }}
          >
            <Text
              weight="semibold"
              style={{
                fontSize: 15,
                color: selected ? (onHero ? theme.onHeroControl : theme.onPrimary) : onHero ? theme.onHero : theme.text,
              }}
            >
              {option.label}
            </Text>
          </Pressable>
        )
      })}
    </View>
  )
}
