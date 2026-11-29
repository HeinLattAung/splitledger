import { initial } from '@web/lib/overview'
import { Pressable, View } from 'react-native'
import { useAuth } from '@/auth'
import { Hero } from '@/components/Hero'
import { Icon, icons } from '@/components/Icon'
import { MyMoney } from '@/components/money/MyMoney'
import { Text } from '@/components/Text'
import { useTheme } from '@/theme'

/** Your profile: who you are, and your personal money manager. */
export default function ProfileScreen() {
  const theme = useTheme()
  const { user, signOut } = useAuth()
  const me = user!

  return (
    <MyMoney
      header={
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
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Log out"
              onPress={signOut}
              style={{
                width: 44,
                height: 44,
                borderRadius: 22,
                backgroundColor: theme.surface,
                alignItems: 'center',
                justifyContent: 'center',
              }}
            >
              <Icon path={icons.logout} size={22} color={theme.text} />
            </Pressable>
          </View>
          <Text weight="bold" style={{ fontSize: 20, color: theme.onHero }}>
            My money
          </Text>
        </Hero>
      }
    />
  )
}
