import { formatTotals } from '@web/lib/money'
import { groupLook, totals } from '@web/lib/overview'
import { router, useFocusEffect } from 'expo-router'
import { useCallback, useState } from 'react'
import { Pressable, RefreshControl, ScrollView, View } from 'react-native'
import { ApiError } from '@/api'
import { useAuth } from '@/auth'
import { Button } from '@/components/Button'
import { Hero, TotalBox } from '@/components/Hero'
import { Icon, icons } from '@/components/Icon'
import { Text } from '@/components/Text'
import { loadOverview, type GroupEntry } from '@/overview'
import { tileColor, useTheme } from '@/theme'

export default function GroupsScreen() {
  const theme = useTheme()
  const { user } = useAuth()
  const me = user!
  const [entries, setEntries] = useState<GroupEntry[] | null>(null)
  const [error, setError] = useState('')
  const [refreshing, setRefreshing] = useState(false)

  const load = useCallback(async () => {
    setError('')
    try {
      setEntries(await loadOverview(me.id))
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not load your groups.')
    }
  }, [me.id])

  // Reload whenever the tab comes back into view, so balances are never stale.
  useFocusEffect(
    useCallback(() => {
      load()
    }, [load]),
  )

  async function refresh() {
    setRefreshing(true)
    await load()
    setRefreshing(false)
  }

  const sums = totals((entries ?? []).map((e) => ({ currency: e.group.currency, status: e.status })))

  return (
    <ScrollView
      style={{ backgroundColor: theme.surface }}
      contentContainerStyle={{ paddingBottom: 32 }}
      refreshControl={<RefreshControl refreshing={refreshing} onRefresh={refresh} tintColor={theme.text} />}
    >
      <Hero>
        <Text weight="bold" style={{ fontSize: 19, color: theme.onHero }}>
          SplitLedger
        </Text>
        <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' }}>
          <Text weight="bold" style={{ fontSize: 30, color: theme.onHero }} accessibilityRole="header">
            Your groups
          </Text>
          <Button variant="light" title="New group" onPress={() => router.push('/new-group')} />
        </View>
        <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 10 }}>
          <TotalBox label="You're owed" value={formatTotals(sums.owed, me.defaultCurrency)} tone="owed" />
          <TotalBox label="You owe" value={formatTotals(sums.owe, me.defaultCurrency)} tone="owe" />
        </View>
      </Hero>

      {error ? (
        <View
          accessibilityRole="alert"
          style={{ margin: 20, padding: 14, borderRadius: 14, backgroundColor: theme.oweSoft, gap: 8 }}
        >
          <Text style={{ fontSize: 15 }}>{error}</Text>
          <Button variant="link" title="Try again" onPress={load} style={{ alignSelf: 'flex-start', minHeight: 0 }} />
        </View>
      ) : !entries ? (
        <View style={{ padding: 20, gap: 10 }} accessibilityLabel="Loading your groups">
          {[0, 1, 2].map((n) => (
            <View key={n} style={{ height: 64, borderRadius: 16, backgroundColor: theme.surfaceSunken }} />
          ))}
        </View>
      ) : entries.length === 0 ? (
        <View style={{ padding: 32, alignItems: 'center', gap: 8 }}>
          <Text weight="semibold" style={{ fontSize: 18 }}>
            No groups yet
          </Text>
          <Text style={{ color: theme.textMuted, textAlign: 'center', fontSize: 15, lineHeight: 21 }}>
            Make one for your next trip, your flat or your team, then add what everyone spends.
          </Text>
          <Button title="Create your first group" onPress={() => router.push('/new-group')} style={{ marginTop: 8 }} />
          <Button
            variant="link"
            title="Join with an invite link"
            onPress={() => router.push('/join')}
            style={{ minHeight: 36 }}
          />
        </View>
      ) : (
        <View style={{ paddingHorizontal: 20, paddingTop: 8 }}>
          {entries.map((entry, i) => {
            const look = groupLook(entry.group)
            const tone =
              entry.status.tone === 'owed' ? theme.owed : entry.status.tone === 'owe' ? theme.owe : theme.textMuted
            return (
              <Pressable
                key={entry.group.id}
                accessibilityRole="button"
                accessibilityLabel={`${entry.group.name}. ${entry.status.sentence}`}
                onPress={() => router.push({ pathname: '/groups/[id]', params: { id: entry.group.id } })}
                style={({ pressed }) => ({
                  flexDirection: 'row',
                  alignItems: 'center',
                  gap: 12,
                  paddingVertical: 12,
                  borderBottomWidth: i === entries.length - 1 ? 0 : 1,
                  borderBottomColor: theme.line,
                  opacity: pressed ? 0.7 : 1,
                })}
              >
                <View
                  style={{
                    width: 52,
                    height: 52,
                    borderRadius: 18,
                    backgroundColor: tileColor(theme, look.tile),
                    alignItems: 'center',
                    justifyContent: 'center',
                  }}
                >
                  <Icon path={look.icon} size={28} strokeWidth={1.8} color={theme.text} />
                </View>
                <View style={{ flex: 1, gap: 3 }}>
                  <Text weight="semibold" style={{ fontSize: 17 }} numberOfLines={1}>
                    {entry.group.name}
                  </Text>
                  <Text weight="medium" style={{ fontSize: 14, color: tone }}>
                    {entry.status.sentence}
                  </Text>
                </View>
                <Icon path={icons.chevron} size={20} strokeWidth={2.4} color={theme.iconFaint} />
              </Pressable>
            )
          })}
          <Button
            variant="link"
            title="Join a group with an invite link"
            onPress={() => router.push('/join')}
            style={{ alignSelf: 'center', marginTop: 12, minHeight: 36 }}
          />
        </View>
      )}
    </ScrollView>
  )
}
