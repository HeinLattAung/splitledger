import type { GroupBalances, GroupDetail } from '@web/api/types'
import { formatMoney } from '@web/lib/money'
import { groupLook, groupStatus } from '@web/lib/overview'
import { router, useLocalSearchParams } from 'expo-router'
import { useEffect, useState } from 'react'
import { Pressable, ScrollView, View } from 'react-native'
import { ApiError, api } from '@/api'
import { useAuth } from '@/auth'
import { Hero } from '@/components/Hero'
import { Icon, icons } from '@/components/Icon'
import { Text } from '@/components/Text'
import { tileColor, useTheme } from '@/theme'

/** A group's header and who owes what. Expenses, adding and settling up come in step 2. */
export default function GroupScreen() {
  const { id } = useLocalSearchParams<{ id: string }>()
  const theme = useTheme()
  const me = useAuth().user!
  const [group, setGroup] = useState<GroupDetail | null>(null)
  const [balances, setBalances] = useState<GroupBalances | null>(null)
  const [error, setError] = useState('')

  useEffect(() => {
    Promise.all([api.group(id), api.balances(id)])
      .then(([g, b]) => {
        setGroup(g)
        setBalances(b)
      })
      .catch((e) => setError(e instanceof ApiError ? e.message : 'Could not load this group.'))
  }, [id])

  const status = balances ? groupStatus(balances, me.id) : null
  const look = group ? groupLook(group) : null

  return (
    <ScrollView style={{ backgroundColor: theme.surface }} contentContainerStyle={{ paddingBottom: 32 }}>
      <Hero>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Back to groups"
          onPress={() => router.back()}
          style={{
            width: 44,
            height: 44,
            borderRadius: 22,
            backgroundColor: theme.surface,
            alignItems: 'center',
            justifyContent: 'center',
          }}
        >
          <Icon path={icons.back} size={22} strokeWidth={2.4} color={theme.text} />
        </Pressable>
        {group && look && (
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: 14 }}>
            <View
              style={{
                width: 60,
                height: 60,
                borderRadius: 20,
                backgroundColor: tileColor(theme, look.tile),
                alignItems: 'center',
                justifyContent: 'center',
              }}
            >
              <Icon path={look.icon} size={32} strokeWidth={1.8} color={theme.text} />
            </View>
            <View style={{ flex: 1 }}>
              <Text weight="bold" style={{ fontSize: 26, color: theme.onHero }} accessibilityRole="header">
                {group.name}
              </Text>
              <Text style={{ fontSize: 15, color: theme.onHero }}>
                {group.members.length} {group.members.length === 1 ? 'person' : 'people'}, paying in {group.currency}
              </Text>
            </View>
          </View>
        )}
        {status && group && (
          <View
            style={{
              flexDirection: 'row',
              justifyContent: 'space-between',
              alignItems: 'center',
              backgroundColor: theme.surface,
              borderRadius: 18,
              paddingVertical: 12,
              paddingHorizontal: 14,
            }}
          >
            <Text weight="medium" style={{ fontSize: 17 }}>
              {status.tone === 'owe' ? 'You owe' : status.tone === 'owed' ? "You're owed" : "You're even"}
            </Text>
            <Text
              weight="bold"
              style={{
                fontSize: 26,
                color: status.tone === 'owe' ? theme.owe : status.tone === 'owed' ? theme.owed : theme.text,
              }}
            >
              {formatMoney(Math.abs(status.netCents) / 100, group.currency)}
            </Text>
          </View>
        )}
      </Hero>

      <View style={{ padding: 20, gap: 4 }}>
        {error ? (
          <Text accessibilityRole="alert" style={{ color: theme.owe }}>
            {error}
          </Text>
        ) : (
          <>
            <Text weight="bold" style={{ fontSize: 20, marginBottom: 6 }} accessibilityRole="header">
              Who owes what
            </Text>
            {[...(balances?.balances ?? [])]
              .sort((a, b) => a.netBalance - b.netBalance)
              .map((b) => {
                const isMe = b.userId === me.id
                const cents = Math.round(b.netBalance * 100)
                const sentence =
                  cents < 0
                    ? isMe
                      ? 'You owe'
                      : `${b.fullName} owes`
                    : cents > 0
                      ? isMe
                        ? 'You get back'
                        : `${b.fullName} gets back`
                      : isMe
                        ? "You're even"
                        : `${b.fullName} is even`
                return (
                  <View
                    key={b.userId}
                    style={{
                      flexDirection: 'row',
                      justifyContent: 'space-between',
                      paddingVertical: 12,
                      borderBottomWidth: 1,
                      borderBottomColor: theme.line,
                    }}
                  >
                    <Text weight="medium">{sentence}</Text>
                    <Text weight="bold" style={{ color: cents < 0 ? theme.owe : cents > 0 ? theme.owed : theme.text }}>
                      {formatMoney(Math.abs(b.netBalance), balances!.currency)}
                    </Text>
                  </View>
                )
              })}
            <Text style={{ color: theme.textMuted, fontSize: 14, marginTop: 12 }}>
              Expenses, adding an expense and settling up come in the next step.
            </Text>
          </>
        )}
      </View>
    </ScrollView>
  )
}
