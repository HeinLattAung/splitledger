import { initial } from '@web/lib/overview'
import { ScrollView, View } from 'react-native'
import { API_URL } from '@/api'
import { useAuth } from '@/auth'
import { Button } from '@/components/Button'
import { Hero } from '@/components/Hero'
import { Text } from '@/components/Text'
import { useTheme } from '@/theme'

export default function ProfileScreen() {
  const theme = useTheme()
  const { user, signOut } = useAuth()
  const me = user!

  return (
    <ScrollView style={{ backgroundColor: theme.surface }} contentContainerStyle={{ paddingBottom: 32 }}>
      <Hero>
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: 14 }}>
          <View
            style={{
              width: 60,
              height: 60,
              borderRadius: 30,
              backgroundColor: theme.accent,
              borderWidth: 3,
              borderColor: theme.surface,
              alignItems: 'center',
              justifyContent: 'center',
            }}
          >
            <Text weight="bold" style={{ fontSize: 24, color: theme.onAccent }}>
              {initial(me.fullName)}
            </Text>
          </View>
          <View style={{ flex: 1 }}>
            <Text weight="bold" style={{ fontSize: 24, color: theme.onHero }} accessibilityRole="header">
              {me.fullName}
            </Text>
            <Text style={{ fontSize: 15, color: theme.onHero }} numberOfLines={1}>
              {me.email}
            </Text>
          </View>
        </View>
      </Hero>

      <View style={{ padding: 20, gap: 14 }}>
        <Text style={{ color: theme.textMuted, fontSize: 15, lineHeight: 21 }}>
          My money, group spending and the colour setting arrive here in the next steps. Until then, the website has
          them all.
        </Text>
        <Button variant="outline" title="Log out" onPress={signOut} />
        <Text style={{ color: theme.textFaint, fontSize: 12 }}>Connected to {API_URL.replace(/^https?:\/\//, '')}</Text>
      </View>
    </ScrollView>
  )
}
