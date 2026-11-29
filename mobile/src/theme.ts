import { useColorScheme } from 'react-native'

/**
 * The "Sunny" design tokens, matching frontend/src/styles/tokens.css. Screens use these semantic
 * names only, so light and dark differ here and nowhere else.
 */
const light = {
  bg: '#f4f0fa',
  surface: '#ffffff',
  surfaceSunken: '#f4f0fa',
  line: '#efeaf5',
  field: '#fbf9fe',
  fieldLine: '#e6e0f0',
  text: '#2d1e4f',
  textMuted: '#6b6280',
  textFaint: '#8a82a0',
  iconFaint: '#b3abc4',
  hero: '#ffc23d',
  onHero: '#2d1e4f',
  heroControl: '#2d1e4f',
  onHeroControl: '#ffffff',
  heroTrack: '#ffffff',
  heroChip: 'rgba(45, 30, 79, 0.1)',
  sun: '#ffc23d',
  sunSoft: '#fff6df',
  primary: '#2d1e4f',
  onPrimary: '#ffffff',
  accent: '#7b5cd6',
  onAccent: '#ffffff',
  owed: '#147a40',
  owe: '#c2410c',
  oweSoft: '#ffe4d2',
  barOwe: '#f08a4b',
  barOwed: '#3cb371',
  track: '#f1edf8',
  heat: ['#ffe7a8', '#ffc23d', '#e08a00'],
  tiles: { pink: '#ffe0e6', mint: '#ddf3e4', blue: '#dce6ff', violet: '#e7def6', sun: '#fff0bf' },
}

export type Theme = typeof light

const dark: Theme = {
  bg: '#0f0a1c',
  surface: '#1a1330',
  surfaceSunken: '#241b3d',
  line: '#2c2347',
  field: '#201838',
  fieldLine: '#3a2f5a',
  text: '#f2edfb',
  textMuted: '#b4aacb',
  textFaint: '#8f85a8',
  iconFaint: '#6f6690',
  // The marigold header stays in dark mode: it is the app's signature, with dark text on it.
  hero: '#f0b232',
  onHero: '#2d1e4f',
  heroControl: '#2d1e4f',
  onHeroControl: '#ffffff',
  heroTrack: '#fbe6b0',
  heroChip: 'rgba(45, 30, 79, 0.1)',
  sun: '#ffc23d',
  sunSoft: '#2b2213',
  primary: '#ffc23d',
  onPrimary: '#2d1e4f',
  accent: '#a993f0',
  onAccent: '#1a1330',
  owed: '#5ed394',
  owe: '#ff9466',
  oweSoft: '#3d2116',
  barOwe: '#f08a4b',
  barOwed: '#3cb371',
  track: '#2c2347',
  heat: ['#5a4415', '#b9861f', '#ffc23d'],
  tiles: { pink: '#4a2433', mint: '#1d3a2a', blue: '#1f2b4d', violet: '#2e2550', sun: '#3d3215' },
}

export function useTheme(): Theme {
  return useColorScheme() === 'dark' ? dark : light
}

/** Tile colours by the names the web app uses ("var(--tile-pink)"), so shared helpers work here too. */
export function tileColor(theme: Theme, cssVar: string): string {
  const name = cssVar.match(/--tile-(\w+)/)?.[1] as keyof Theme['tiles'] | undefined
  return (name && theme.tiles[name]) || theme.tiles.violet
}

export const fonts = {
  regular: 'Rubik_400Regular',
  medium: 'Rubik_500Medium',
  semibold: 'Rubik_600SemiBold',
  bold: 'Rubik_700Bold',
}

export const radius = { sheet: 32, card: 20, control: 16 }

/**
 * Text follows the phone's font-size setting up to this much larger. Beyond it, rows and buttons
 * on small phones run out of room; 1.4× still covers most people who turn the size up.
 */
export const MAX_FONT_SCALE = 1.4
