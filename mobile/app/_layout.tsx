import { Rubik_400Regular, Rubik_500Medium, Rubik_600SemiBold, Rubik_700Bold, useFonts } from '@expo-google-fonts/rubik'
import { Stack } from 'expo-router'
import * as SplashScreen from 'expo-splash-screen'
import { StatusBar } from 'expo-status-bar'
import { SafeAreaProvider } from 'react-native-safe-area-context'
import { wakeServer } from '@/api'
import { AuthProvider, useAuth } from '@/auth'
import { AppIntro } from '@/components/AppIntro'
import { ContentColumn } from '@/components/ContentColumn'
import { WakingNotice } from '@/components/WakingNotice'
import { ToastProvider } from '@/toast'
import { useTheme } from '@/theme'

SplashScreen.preventAutoHideAsync().catch(() => {})
// Start waking the API while the intro plays
wakeServer()

/** The opening animation; it hides the native splash and waits for the saved session to load. */
function Intro() {
  const { ready } = useAuth()
  return <AppIntro ready={ready} />
}

/** Signed-in people see the tabs; everyone else only the sign-in screen. */
function RootStack() {
  const { ready, user } = useAuth()
  const theme = useTheme()

  if (!ready) return null
  return (
    <Stack screenOptions={{ headerShown: false, contentStyle: { backgroundColor: theme.surface } }}>
      <Stack.Protected guard={!!user}>
        <Stack.Screen name="(tabs)" />
        <Stack.Screen name="groups/[id]/index" />
        <Stack.Screen name="groups/[id]/expense" options={{ presentation: 'modal' }} />
        <Stack.Screen name="groups/[id]/add-person" options={{ presentation: 'modal' }} />
        <Stack.Screen name="new-group" options={{ presentation: 'modal' }} />
        <Stack.Screen name="edit-profile" options={{ presentation: 'modal' }} />
        <Stack.Screen name="join/index" options={{ presentation: 'modal' }} />
        <Stack.Screen name="join/[code]" options={{ presentation: 'modal' }} />
      </Stack.Protected>
      <Stack.Protected guard={!user}>
        <Stack.Screen name="sign-in" />
      </Stack.Protected>
    </Stack>
  )
}

export default function RootLayout() {
  const [fontsLoaded] = useFonts({ Rubik_400Regular, Rubik_500Medium, Rubik_600SemiBold, Rubik_700Bold })
  if (!fontsLoaded) return null
  return (
    <SafeAreaProvider>
      <AuthProvider>
        {/* Every screen starts with the periwinkle header, which keeps dark text in both themes. */}
        <StatusBar style="dark" />
        <ContentColumn>
          <ToastProvider>
            <RootStack />
          </ToastProvider>
        </ContentColumn>
        <WakingNotice />
        <Intro />
      </AuthProvider>
    </SafeAreaProvider>
  )
}
