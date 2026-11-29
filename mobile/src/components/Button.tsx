import { ActivityIndicator, Pressable, type PressableProps, type StyleProp, type ViewStyle } from 'react-native'
import { useTheme } from '@/theme'
import { Text } from './Text'

type Variant = 'primary' | 'light' | 'outline' | 'link'

/** The app's button. `block` makes the tall full-width version used for a screen's main action. */
export function Button({
  title,
  variant = 'primary',
  block = false,
  busy = false,
  disabled,
  style,
  ...props
}: PressableProps & {
  title: string
  variant?: Variant
  block?: boolean
  busy?: boolean
  style?: StyleProp<ViewStyle>
}) {
  const theme = useTheme()
  const colors = {
    primary: { bg: theme.primary, fg: theme.onPrimary, border: theme.primary },
    light: { bg: theme.surface, fg: theme.text, border: theme.surface },
    outline: { bg: theme.surface, fg: theme.text, border: theme.fieldLine },
    link: { bg: 'transparent', fg: theme.text, border: 'transparent' },
  }[variant]
  const off = disabled || busy
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityState={{ disabled: !!off, busy }}
      disabled={off}
      style={({ pressed }) => [
        {
          minHeight: block ? 56 : 44,
          borderRadius: block ? 18 : 22,
          paddingHorizontal: variant === 'link' ? 0 : 16,
          backgroundColor: colors.bg,
          borderWidth: variant === 'outline' ? 2 : 0,
          borderColor: colors.border,
          alignItems: 'center',
          justifyContent: 'center',
          opacity: off ? 0.45 : pressed ? 0.85 : 1,
        },
        style,
      ]}
      {...props}
    >
      {busy ? (
        <ActivityIndicator color={colors.fg} />
      ) : (
        <Text
          weight="semibold"
          // Labels stay on one line and shrink when the phone's text size is turned up; links may wrap.
          numberOfLines={variant === 'link' ? undefined : 1}
          adjustsFontSizeToFit={variant !== 'link'}
          minimumFontScale={0.7}
          style={{
            color: colors.fg,
            fontSize: block ? 18 : 15,
            textDecorationLine: variant === 'link' ? 'underline' : 'none',
          }}
        >
          {title}
        </Text>
      )}
    </Pressable>
  )
}
