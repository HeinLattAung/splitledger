import { TextInput, View, type TextInputProps } from 'react-native'
import { MAX_FONT_SCALE, fonts, radius, useTheme } from '@/theme'
import { Text } from './Text'

/** A labelled text input with an optional error line under it. */
export function Field({
  label,
  error,
  right,
  style,
  ...props
}: TextInputProps & { label: string; error?: string; right?: React.ReactNode }) {
  const theme = useTheme()
  return (
    <View style={{ gap: 5 }}>
      <Text weight="medium" style={{ fontSize: 14 }}>
        {label}
      </Text>
      <View style={{ justifyContent: 'center' }}>
        <TextInput
          accessibilityLabel={label}
          maxFontSizeMultiplier={MAX_FONT_SCALE}
          placeholderTextColor={theme.textFaint}
          style={[
            {
              height: 52,
              borderWidth: 2,
              borderColor: error ? theme.owe : theme.fieldLine,
              borderRadius: radius.control,
              paddingHorizontal: 14,
              paddingRight: right ? 80 : 14,
              backgroundColor: theme.field,
              color: theme.text,
              fontFamily: fonts.regular,
              fontSize: 16,
            },
            style,
          ]}
          {...props}
        />
        {right ? <View style={{ position: 'absolute', right: 6 }}>{right}</View> : null}
      </View>
      {error ? <Text style={{ fontSize: 13, color: theme.owe }}>{error}</Text> : null}
    </View>
  )
}
