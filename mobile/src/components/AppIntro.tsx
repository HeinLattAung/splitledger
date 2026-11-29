import * as SplashScreen from 'expo-splash-screen'
import { useEffect, useRef, useState } from 'react'
import { AccessibilityInfo, Animated, Easing, Pressable, StyleSheet, View } from 'react-native'
import Svg, { Path } from 'react-native-svg'
import { useTheme } from '@/theme'
import { Text } from './Text'

/** The mark is drawn in a 512-unit box; at this size it matches the web intro. */
const SIZE = 132
const UNIT = SIZE / 512
/** The native splash draws the same mark smaller (140px image, 1024 units): start there so the hand-off is seamless. */
const SPLASH_SCALE = 140 / 1024 / UNIT
/** How far each half moves apart, and how far it closes (one unit past the 34-unit gap, so no seam shows). */
const APART = 30 * UNIT
const CLOSE = 35 * UNIT
const NAME = 'SplitLedger'.split('')

const halves = {
  left: 'M -34 -210 A 210 210 0 0 0 -34 210 Z',
  right: 'M 34 -210 A 210 210 0 0 1 34 210 Z',
}

const timing = (value: Animated.Value, toValue: number, duration: number, easing = Easing.out(Easing.cubic)) =>
  Animated.timing(value, { toValue, duration, easing, useNativeDriver: true })
const bounce = Easing.out(Easing.back(1.6))

/**
 * The opening moment each time the app starts, the same as on the web, telling the app's story in
 * about two seconds: the coin grows out of the splash screen, splits in two, snaps back together with
 * a ripple (settled up), then the name builds letter by letter with the tagline. It waits for the
 * saved session to load, and a tap skips it. With "Remove animations" on, the splash hands straight over.
 */
export function AppIntro({ ready }: { ready: boolean }) {
  const theme = useTheme()
  const [phase, setPhase] = useState<'checking' | 'playing' | 'done'>('checking')
  const [played, setPlayed] = useState(false)
  const leaving = useRef(false)

  const v = useRef({
    pop: new Animated.Value(SPLASH_SCALE),
    pulse: new Animated.Value(1),
    split: new Animated.Value(0),
    ripple: new Animated.Value(0),
    letters: NAME.map(() => new Animated.Value(0)),
    tagline: new Animated.Value(0),
    cover: new Animated.Value(1),
  }).current

  useEffect(() => {
    AccessibilityInfo.isReduceMotionEnabled()
      .catch(() => false)
      .then((reduce) => {
        if (reduce) return setPhase('done')
        setPhase('playing')
        SplashScreen.hideAsync().catch(() => {})
        Animated.parallel([
          timing(v.pop, 1, 550, bounce),
          // Split apart, hold, then snap together.
          Animated.sequence([
            Animated.delay(385),
            timing(v.split, -1, 220, Easing.inOut(Easing.cubic)),
            Animated.delay(190),
            timing(v.split, 1, 305, Easing.bezier(0.6, 0, 0.3, 1.4)),
          ]),
          // The settle: a small pulse and a ripple.
          Animated.sequence([Animated.delay(1050), timing(v.pulse, 1.08, 150), timing(v.pulse, 1, 150)]),
          Animated.sequence([Animated.delay(1050), timing(v.ripple, 1, 650)]),
          Animated.sequence([
            Animated.delay(1150),
            Animated.stagger(
              45,
              v.letters.map((l) => timing(l, 1, 380, bounce)),
            ),
          ]),
          Animated.sequence([Animated.delay(1700), timing(v.tagline, 1, 400)]),
        ]).start(() => setPlayed(true))
      })
  }, [v])

  // With reduced motion, the splash stays up until the app is ready, as before.
  useEffect(() => {
    if (phase === 'done' && ready) SplashScreen.hideAsync().catch(() => {})
  }, [phase, ready])

  function leave() {
    if (leaving.current || !ready) return
    leaving.current = true
    timing(v.cover, 0, 450).start(() => setPhase('done'))
  }

  // Leave once the animation has played and the session has loaded, after a short hold on the name.
  useEffect(() => {
    if (phase !== 'playing' || !played || !ready) return
    const timer = setTimeout(leave, 150)
    return () => clearTimeout(timer)
  })

  if (phase === 'done') return null

  const half = (side: 'left' | 'right') => {
    const sign = side === 'left' ? 1 : -1
    return (
      <Animated.View
        style={[
          StyleSheet.absoluteFill,
          {
            transform: [
              {
                translateX: v.split.interpolate({
                  inputRange: [-1, 0, 1],
                  outputRange: [-sign * APART, 0, sign * CLOSE],
                }),
              },
              {
                rotate: v.split.interpolate({
                  inputRange: [-1, 0, 1],
                  outputRange: [side === 'left' ? '-6deg' : '6deg', '0deg', '0deg'],
                }),
              },
            ],
          },
        ]}
      >
        <Svg width={SIZE} height={SIZE} viewBox="-256 -256 512 512">
          <Path d={halves[side]} fill={theme.onHero} />
        </Svg>
      </Animated.View>
    )
  }

  const rise = (value: Animated.Value, distance: number) => ({
    opacity: value,
    transform: [{ translateY: value.interpolate({ inputRange: [0, 1], outputRange: [distance, 0] }) }],
  })

  return (
    <Animated.View
      style={[
        StyleSheet.absoluteFill,
        {
          backgroundColor: theme.hero,
          zIndex: 100,
          opacity: v.cover,
          transform: [{ scale: v.cover.interpolate({ inputRange: [0, 1], outputRange: [1.04, 1] }) }],
        },
      ]}
      accessible
      accessibilityLabel="SplitLedger"
    >
      <Pressable onPress={leave} style={{ flex: 1, alignItems: 'center', justifyContent: 'center' }}>
        {phase === 'playing' && (
          <>
            <View style={{ width: SIZE, height: SIZE, marginBottom: 22 }}>
              <Animated.View
                style={{
                  position: 'absolute',
                  top: 6,
                  left: 6,
                  right: 6,
                  bottom: 6,
                  borderRadius: SIZE,
                  borderWidth: 3,
                  borderColor: theme.onHero,
                  opacity: v.ripple.interpolate({ inputRange: [0, 0.001, 1], outputRange: [0, 0.55, 0] }),
                  transform: [{ scale: v.ripple.interpolate({ inputRange: [0, 1], outputRange: [0.95, 1.9] }) }],
                }}
              />
              <Animated.View style={{ flex: 1, transform: [{ scale: Animated.multiply(v.pop, v.pulse) }] }}>
                <View style={{ flex: 1, transform: [{ rotate: '-20deg' }] }}>
                  {half('left')}
                  {half('right')}
                </View>
              </Animated.View>
            </View>
            <View style={{ flexDirection: 'row' }}>
              {NAME.map((letter, i) => (
                <Animated.View key={i} style={rise(v.letters[i], 22)}>
                  {/* A logo, so it keeps its size whatever the phone's text size is. */}
                  <Text weight="bold" maxFontSizeMultiplier={1} style={{ fontSize: 34, color: theme.onHero }}>
                    {letter}
                  </Text>
                </Animated.View>
              ))}
            </View>
            <Animated.View style={[{ marginTop: 8 }, rise(v.tagline, 0)]}>
              <Text weight="medium" style={{ fontSize: 16, color: theme.onHero, opacity: 0.75 }}>
                Split costs. Settle up.
              </Text>
            </Animated.View>
          </>
        )}
      </Pressable>
    </Animated.View>
  )
}
