import { initial } from '@web/lib/overview'
import { router } from 'expo-router'
import { useState } from 'react'
import { Pressable, View } from 'react-native'
import { useAuth } from '@/auth'
import { GroupSpending } from '@/components/GroupSpending'
import { Hero } from '@/components/Hero'
import { Icon, icons } from '@/components/Icon'
import { MyMoney } from '@/components/money/MyMoney'
import { Segmented } from '@/components/Segmented'
import { Text } from '@/components/Text'
import { useTheme } from '@/theme'

const VIEWS = [
  { value: 'money', label: 'My money' },
  { value: 'groups', label: 'Group spending' },
] as const

/** Your profile: who you are, your personal money manager, and your share of the groups' spending. */
export default function ProfileScreen() {
  const theme = useTheme()
  const { user, signOut } = useAuth()
  const me = user!
  const [view, setView] = useState<(typeof VIEWS)[number]['value']>('money')

  const header = (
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
          <Text
            weight="bold"
            style={{ fontSize: 24, color: theme.onHero }}
            accessibilityRole="header"
            numberOfLines={2}
            adjustsFontSizeToFit
            minimumFontScale={0.7}
          >
            {me.fullName}
          </Text>
          <Text style={{ fontSize: 15, color: theme.onHero }} numberOfLines={1}>
            {me.email}
          </Text>
        </View>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Edit profile"
          onPress={() => router.push('/edit-profile')}
          style={{
            width: 44,
            height: 44,
            borderRadius: 22,
            backgroundColor: theme.surface,
            alignItems: 'center',
            justifyContent: 'center',
          }}
        >
          <Icon path={icons.edit} size={20} strokeWidth={2.2} color={theme.text} />
        </Pressable>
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
      <Segmented options={VIEWS} value={view} onChange={setView} label="Show" onHero />
    </Hero>
  )
  // Keyed by currency, so changing it in Edit profile reloads the totals in the new currency.
  return view === 'money' ? (
    <MyMoney key={me.defaultCurrency} header={header} />
  ) : (
    <GroupSpending key={me.defaultCurrency} header={header} />
  )
}
