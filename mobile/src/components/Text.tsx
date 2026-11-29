import { Text as RNText, type TextProps } from 'react-native'
import { MAX_FONT_SCALE, fonts, useTheme } from '@/theme'

type Weight = keyof typeof fonts

/** Text in Rubik and the theme's text colour. */
export function Text({ weight = 'regular', style, ...props }: TextProps & { weight?: Weight }) {
  const theme = useTheme()
  return (
    <RNText
      maxFontSizeMultiplier={MAX_FONT_SCALE}
      {...props}
      style={[{ fontFamily: fonts[weight], color: theme.text, fontSize: 16 }, style]}
    />
  )
}
