import { Text as RNText, type TextProps } from 'react-native'
import { fonts, useTheme } from '@/theme'

type Weight = keyof typeof fonts

/** Text in Rubik and the theme's text colour. */
export function Text({ weight = 'regular', style, ...props }: TextProps & { weight?: Weight }) {
  const theme = useTheme()
  return <RNText {...props} style={[{ fontFamily: fonts[weight], color: theme.text, fontSize: 16 }, style]} />
}
