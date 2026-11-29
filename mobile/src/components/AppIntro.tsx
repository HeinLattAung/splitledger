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
/** Each half slides one unit past the 34-unit gap, so no seam shows once they meet. */
const CLOSE = 35 * UNIT

const halves = {
  left: 'M -34 -210 A 210 210 0 0 0 -34 210 Z',
  right: 'M 34 -210 A 210 210 0 0 1 34 210 Z',
}

/**
 * The opening moment each time the app starts, the same as on the web: the two halves of the coin
 * snap together (a split that settles up), the name rises in, then the screen fades into the app.
 * It takes over from the native splash screen, waits for the session to load, and a tap skips it.
 * With "Remove animations" (reduce motion) turned on, the splash simply hands over to the app.
 */
export function AppIntro({ ready }: { ready: boolean }) {
  const theme = useTheme()
  const [phase, setPhase] = useState<'checking' | 'playing' | 'done'>('checking')
  const [played, setPlayed] = useState(false)
  const leaving = useRef(false)

  const scale = useRef(new Animated.Value(SPLASH_SCALE)).current
  const close = useRef(new Animated.Value(0)).current
  const name = useRef(new Animated.Value(0)).current
  const cover = useRef(new Animated.Value(1)).current

  useEffect(() => {
    AccessibilityInfo.isReduceMotionEnabled()
      .catch(() => false)
      .then((reduce) => {
        if (reduce) setPhase('done')
        else {
          setPhase('playing')
          SplashScreen.hideAsync().catch(() => {})
          Animated.parallel([
            Animated.timing(scale, {
              toValue: 1,
              duration: 600,
              delay: 100,
              easing: Easing.out(Easing.back(1.6)),
              useNativeDriver: true,
            }),
            Animated.timing(close, {
              toValue: 1,
              duration: 450,
              delay: 150,
              easing: Easing.inOut(Easing.cubic),
              useNativeDriver: true,
            }),
            Animated.timing(name, {
              toValue: 1,
              duration: 450,
              delay: 500,
              easing: Easing.out(Easing.cubic),
              useNativeDriver: true,
            }),
          ]).start(() => setPlayed(true))
        }
      })
  }, [scale, close, name])

  // With reduced motion, the splash stays up until the app is ready, as before.
  useEffect(() => {
    if (phase === 'done' && ready) SplashScreen.hideAsync().catch(() => {})
  }, [phase, ready])

  function leave() {
    if (leaving.current || !ready) return
    leaving.current = true
    Animated.timing(cover, { toValue: 0, duration: 350, useNativeDriver: true }).start(() => setPhase('done'))
  }

  // Leave once the animation has played and the session has loaded, after a short hold on the name.
  useEffect(() => {
    if (phase !== 'playing' || !played || !ready) return
    const timer = setTimeout(leave, 150)
    return () => clearTimeout(timer)
  })

  if (phase === 'done') return null
  const half = (side: 'left' | 'right') => (
    <Animated.View
      style={[
        StyleSheet.absoluteFill,
        {
          transform: [
            {
              translateX: close.interpolate({ inputRange: [0, 1], outputRange: [0, side === 'left' ? CLOSE : -CLOSE] }),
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

  return (
    <Animated.View
      style={[StyleSheet.absoluteFill, { backgroundColor: theme.hero, opacity: cover, zIndex: 100 }]}
      accessible
      accessibilityLabel="SplitLedger"
    >
      <Pressable onPress={leave} style={{ flex: 1, alignItems: 'center', justifyContent: 'center', gap: 18 }}>
        {phase === 'playing' && (
          <>
            <Animated.View style={{ width: SIZE, height: SIZE, transform: [{ scale }] }}>
              <View style={{ flex: 1, transform: [{ rotate: '-20deg' }] }}>
                {half('left')}
                {half('right')}
              </View>
            </Animated.View>
            <Animated.View
              style={{
                opacity: name,
                transform: [{ translateY: name.interpolate({ inputRange: [0, 1], outputRange: [12, 0] }) }],
              }}
            >
              <Text weight="bold" style={{ fontSize: 30, color: theme.onHero, letterSpacing: -0.3 }}>
                SplitLedger
              </Text>
            </Animated.View>
          </>
        )}
      </Pressable>
    </Animated.View>
  )
}
