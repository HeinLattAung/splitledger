import type { ActivityItem, GroupSummary } from '@web/api/types'
import { describeActivity } from '@web/lib/activity'
import { relativeDayLabel, timeLabel } from '@web/lib/dates'
import { avatarColor, initial } from '@web/lib/overview'
import { useFocusEffect } from 'expo-router'
import { useCallback, useState } from 'react'
import { RefreshControl, ScrollView, View } from 'react-native'
import { ApiError, api } from '@/api'
import { useAuth } from '@/auth'
import { Button } from '@/components/Button'
import { Choice } from '@/components/Choice'
import { Hero } from '@/components/Hero'
import { Notice } from '@/components/Notice'
import { Text } from '@/components/Text'
import { tileColor, useTheme } from '@/theme'

type Row = ActivityItem & { groupName: string }

/** Everything that happened in your groups, newest first, for all groups or one. */
export default function ActivityScreen() {
  const theme = useTheme()
  const me = useAuth().user!
  const [groups, setGroups] = useState<GroupSummary[]>([])
  const [selected, setSelected] = useState<string | null>(null)
  const [items, setItems] = useState<Row[] | null>(null)
  const [nextBefore, setNextBefore] = useState<string | null>(null)
  const [error, setError] = useState('')
  const [loadingMore, setLoadingMore] = useState(false)
  const [refreshing, setRefreshing] = useState(false)

  const load = useCallback(async () => {
    setError('')
    try {
      const all = await api.groups()
      setGroups(all)
      const nameOf = (id: string) => all.find((g) => g.id === id)?.name ?? 'A group'
      if (selected) {
        const page = await api.activity(selected, { limit: 30 })
        setItems(page.items.map((i) => ({ ...i, groupName: nameOf(selected) })))
        setNextBefore(page.nextBefore)
      } else {
        // The API has no cross-group feed yet, so merge each group's latest events (as the web app does).
        const pages = await Promise.all(all.map((g) => api.activity(g.id, { limit: 20 })))
        setItems(
          pages
            .flatMap((page, i) => page.items.map((item) => ({ ...item, groupName: all[i].name })))
            .sort((a, b) => b.occurredAt.localeCompare(a.occurredAt)),
        )
        setNextBefore(null)
      }
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not load activity.')
    }
  }, [selected])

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

  async function loadMore() {
    if (!selected || !nextBefore) return
    setLoadingMore(true)
    try {
      const page = await api.activity(selected, { limit: 30, before: nextBefore })
      const name = groups.find((g) => g.id === selected)?.name ?? 'A group'
      setItems((current) => [...(current ?? []), ...page.items.map((i) => ({ ...i, groupName: name }))])
      setNextBefore(page.nextBefore)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not load older activity.')
    } finally {
      setLoadingMore(false)
    }
  }

  function choose(groupId: string | null) {
    setItems(null)
    setSelected(groupId)
  }

  const days: { label: string; rows: Row[] }[] = []
  for (const item of items ?? []) {
    const label = relativeDayLabel(item.occurredAt)
    const day = days[days.length - 1]
    if (day && day.label === label) day.rows.push(item)
    else days.push({ label, rows: [item] })
  }

  return (
    <ScrollView
      style={{ backgroundColor: theme.surface }}
      contentContainerStyle={{ paddingBottom: 32 }}
      refreshControl={<RefreshControl refreshing={refreshing} onRefresh={refresh} tintColor={theme.text} />}
    >
      <Hero>
        <Text weight="bold" style={{ fontSize: 30, color: theme.onHero }} accessibilityRole="header">
          Activity
        </Text>
        <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: 8 }}>
          {[{ id: null as string | null, name: 'All groups' }, ...groups].map((g) => {
            const on = selected === g.id
            return (
              <Choice
                key={g.id ?? 'all'}
                label={g.name}
                selected={on}
                onPress={() => choose(g.id)}
                style={{
                  borderRadius: 20,
                  borderWidth: 0,
                  backgroundColor: on ? theme.heroControl : theme.heroChip,
                }}
              >
                <Text
                  weight={on ? 'semibold' : 'medium'}
                  style={{ fontSize: 15, color: on ? theme.onHeroControl : theme.onHero }}
                >
                  {g.name}
                </Text>
              </Choice>
            )
          })}
        </ScrollView>
      </Hero>

      <View style={{ paddingHorizontal: 20, paddingTop: 12 }}>
        {error ? (
          <Notice tone="warn">{error}</Notice>
        ) : !items ? (
          [0, 1, 2].map((n) => (
            <View
              key={n}
              style={{ height: 56, borderRadius: 16, backgroundColor: theme.surfaceSunken, marginTop: 10 }}
            />
          ))
        ) : items.length === 0 ? (
          <View style={{ alignItems: 'center', paddingVertical: 32, gap: 6 }}>
            <Text weight="semibold" style={{ fontSize: 17 }}>
              Nothing has happened yet
            </Text>
            <Text style={{ color: theme.textMuted, textAlign: 'center' }}>
              Expenses, payments and new members show up here.
            </Text>
          </View>
        ) : (
          days.map((day) => (
            <View key={day.label}>
              <Text
                weight="semibold"
                style={{ fontSize: 14, color: theme.textMuted, paddingTop: 12, paddingBottom: 2 }}
              >
                {day.label}
              </Text>
              {day.rows.map((item, i) => {
                const line = describeActivity(item, me.id, item.groupName)
                const actor = item.actor
                return (
                  <View
                    key={item.id}
                    style={{
                      flexDirection: 'row',
                      alignItems: 'center',
                      gap: 12,
                      paddingVertical: 10,
                      borderBottomWidth: i === day.rows.length - 1 ? 0 : 1,
                      borderBottomColor: theme.line,
                    }}
                  >
                    <View
                      style={{
                        width: 40,
                        height: 40,
                        borderRadius: 20,
                        backgroundColor: tileColor(theme, avatarColor(actor?.userId ?? item.id)),
                        alignItems: 'center',
                        justifyContent: 'center',
                      }}
                    >
                      <Text weight="bold">{initial(actor?.fullName ?? '?')}</Text>
                    </View>
                    <View style={{ flex: 1, gap: 2 }}>
                      <Text weight="medium" style={{ fontSize: 15 }}>
                        {line.title}
                      </Text>
                      <Text style={{ fontSize: 13, color: theme.textMuted }}>{line.detail}</Text>
                    </View>
                    <View style={{ alignItems: 'flex-end', gap: 2 }}>
                      {line.amount ? (
                        <Text
                          weight="bold"
                          style={{
                            color: line.struck ? theme.textFaint : theme.text,
                            textDecorationLine: line.struck ? 'line-through' : 'none',
                          }}
                        >
                          {line.amount}
                        </Text>
                      ) : null}
                      <Text style={{ fontSize: 12, color: theme.textMuted }}>{timeLabel(item.occurredAt)}</Text>
                    </View>
                  </View>
                )
              })}
            </View>
          ))
        )}
        {nextBefore && (
          <Button
            variant="outline"
            title="Show older"
            busy={loadingMore}
            onPress={loadMore}
            style={{ marginTop: 12 }}
          />
        )}
      </View>
    </ScrollView>
  )
}
