import type { Settlement } from '@web/api/types'
import { formatDayMonth } from '@web/lib/dates'
import { formatMoney, formatTotals } from '@web/lib/money'
import {
  avatarColor,
  byPerson,
  initial,
  myTransfers,
  totals,
  type MyTransfer,
  type PersonBalance,
} from '@web/lib/overview'
import { useFocusEffect } from 'expo-router'
import { useCallback, useState } from 'react'
import { Pressable, RefreshControl, ScrollView, View } from 'react-native'
import { ApiError, api } from '@/api'
import { useAuth } from '@/auth'
import { Button } from '@/components/Button'
import { Hero, TotalBox } from '@/components/Hero'
import { Icon, icons } from '@/components/Icon'
import { Notice } from '@/components/Notice'
import { Text } from '@/components/Text'
import { loadOverview, type GroupEntry } from '@/overview'
import { recordPayments } from '@/payments'
import { tileColor, useTheme } from '@/theme'
import { useToast } from '@/toast'

const RECENT_LIMIT = 8
const transferKey = (t: MyTransfer) => t.group.id + t.fromUserId + t.toUserId

/** Everyone you owe or who owes you, once per person across all groups, and the latest payments. */
export default function PaymentsScreen() {
  const theme = useTheme()
  const me = useAuth().user!
  const showToast = useToast()
  const [entries, setEntries] = useState<GroupEntry[] | null>(null)
  const [recent, setRecent] = useState<Settlement[]>([])
  const [error, setError] = useState('')
  const [refreshing, setRefreshing] = useState(false)
  const [openKey, setOpenKey] = useState<string | null>(null)
  const [busyKey, setBusyKey] = useState<string | null>(null)

  const load = useCallback(async () => {
    setError('')
    try {
      const next = await loadOverview(me.id)
      const lists = await Promise.all(next.map((e) => api.settlements(e.group.id)))
      setEntries(next)
      setRecent(
        lists
          .flat()
          .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
          .slice(0, RECENT_LIMIT),
      )
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not load payments.')
    }
  }, [me.id])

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

  const transfers = (entries ?? []).flatMap((e) => myTransfers(e.group, e.balances, me.id))
  const people = byPerson(transfers)
  const blocks = [
    { title: 'Owed to you', people: people.filter((p) => p.netCents > 0) },
    { title: 'You owe', people: people.filter((p) => p.netCents < 0) },
    { title: 'Even overall', people: people.filter((p) => p.netCents === 0) },
  ].filter((b) => b.people.length)
  const sums = totals((entries ?? []).map((e) => ({ currency: e.group.currency, status: e.status })))
  const groupName = (id: string) => entries?.find((e) => e.group.id === id)?.group.name ?? ''
  const who = (userId: string, name: string, capital = false) => (userId === me.id ? (capital ? 'You' : 'you') : name)

  async function record(list: MyTransfer[], key: string) {
    setBusyKey(key)
    try {
      await recordPayments(
        list.map((t) => ({
          groupId: t.group.id,
          currency: t.group.currency,
          payerId: t.fromUserId,
          payeeId: t.toUserId,
          amount: t.amount,
        })),
        load,
        showToast,
      )
    } finally {
      setBusyKey(null)
    }
  }

  return (
    <ScrollView
      style={{ backgroundColor: theme.surface }}
      contentContainerStyle={{ paddingBottom: 32 }}
      refreshControl={<RefreshControl refreshing={refreshing} onRefresh={refresh} tintColor={theme.text} />}
    >
      <Hero>
        <Text weight="bold" style={{ fontSize: 30, color: theme.onHero }} accessibilityRole="header">
          Payments
        </Text>
        {entries && (
          <Text style={{ fontSize: 17, lineHeight: 23, color: theme.onHero }}>
            {transfers.length
              ? "Settle these and you're square with everyone."
              : "You're square with everyone. Nothing to pay or collect."}
          </Text>
        )}
        <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 10 }}>
          <TotalBox label="You're owed" value={formatTotals(sums.owed, me.defaultCurrency)} tone="owed" />
          <TotalBox label="You owe" value={formatTotals(sums.owe, me.defaultCurrency)} tone="owe" />
        </View>
      </Hero>

      <View style={{ paddingHorizontal: 20, paddingTop: 20, gap: 20 }}>
        {error ? (
          <Notice tone="warn">{error}</Notice>
        ) : !entries ? (
          [0, 1, 2].map((n) => (
            <View key={n} style={{ height: 60, borderRadius: 16, backgroundColor: theme.surfaceSunken }} />
          ))
        ) : (
          <>
            {blocks.map((block) => (
              <View key={block.title}>
                <Text weight="bold" style={{ fontSize: 20, marginBottom: 2 }} accessibilityRole="header">
                  {block.title}
                </Text>
                {block.people.map((p) => (
                  <PersonRow
                    key={p.key}
                    person={p}
                    open={openKey === p.key}
                    busyKey={busyKey}
                    onToggle={() => setOpenKey(openKey === p.key ? null : p.key)}
                    onRecord={record}
                  />
                ))}
              </View>
            ))}

            {recent.length > 0 && (
              <View>
                <Text weight="bold" style={{ fontSize: 20, marginBottom: 2 }} accessibilityRole="header">
                  Recent payments
                </Text>
                {recent.map((s, i) => (
                  <View
                    key={s.id}
                    style={{
                      flexDirection: 'row',
                      alignItems: 'center',
                      gap: 12,
                      paddingVertical: 12,
                      borderBottomWidth: i === recent.length - 1 ? 0 : 1,
                      borderBottomColor: theme.line,
                    }}
                  >
                    <View style={{ flex: 1, gap: 2 }}>
                      <Text style={{ fontSize: 15 }}>
                        {who(s.payer.userId, s.payer.fullName, true)} paid {who(s.payee.userId, s.payee.fullName)}
                      </Text>
                      <Text style={{ fontSize: 14, color: theme.textMuted }} numberOfLines={1}>
                        {groupName(s.groupId)}, {formatDayMonth(s.settlementDate)}
                      </Text>
                    </View>
                    <Text weight="bold">{formatMoney(s.amount, s.currency)}</Text>
                  </View>
                ))}
              </View>
            )}
          </>
        )}
      </View>
    </ScrollView>
  )
}

/** One person: their total across groups, and each group's payment behind a tap. */
function PersonRow({
  person: p,
  open,
  busyKey,
  onToggle,
  onRecord,
}: {
  person: PersonBalance
  open: boolean
  busyKey: string | null
  onToggle: () => void
  onRecord: (transfers: MyTransfer[], key: string) => void
}) {
  const theme = useTheme()
  const sentence =
    p.netCents > 0 ? `${p.name} owes you` : p.netCents < 0 ? `You owe ${p.name}` : `You and ${p.name} are even overall`
  const groupsLine = p.transfers.length === 1 ? p.transfers[0].group.name : `${p.transfers.length} groups`
  const tone = p.netCents > 0 ? theme.owed : p.netCents < 0 ? theme.owe : theme.text
  const amount = formatMoney(Math.abs(p.netCents) / 100, p.currency)

  return (
    <View style={{ borderBottomWidth: 1, borderBottomColor: theme.line }}>
      <Pressable
        accessibilityRole="button"
        accessibilityState={{ expanded: open }}
        accessibilityLabel={`${sentence} ${amount}, ${groupsLine}`}
        onPress={onToggle}
        style={({ pressed }) => ({
          flexDirection: 'row',
          alignItems: 'center',
          gap: 12,
          paddingVertical: 12,
          opacity: pressed ? 0.7 : 1,
        })}
      >
        <View
          style={{
            width: 40,
            height: 40,
            borderRadius: 20,
            backgroundColor: tileColor(theme, avatarColor(p.userId)),
            alignItems: 'center',
            justifyContent: 'center',
          }}
        >
          <Text weight="bold">{initial(p.name)}</Text>
        </View>
        <View style={{ flex: 1, gap: 2 }}>
          {/* No line limit: cutting it off ("Lena Fischer owes …") would hide who owes whom. */}
          <Text weight="medium">{sentence}</Text>
          <Text style={{ fontSize: 14, color: theme.textMuted }} numberOfLines={1}>
            {groupsLine}
          </Text>
        </View>
        <Text weight="bold" style={{ fontSize: 17, color: tone }}>
          {amount}
        </Text>
        <View style={{ transform: [{ rotate: open ? '90deg' : '0deg' }] }}>
          <Icon path={icons.chevron} size={18} strokeWidth={2.4} color={theme.iconFaint} />
        </View>
      </Pressable>

      {open && (
        <View style={{ backgroundColor: theme.sunSoft, borderRadius: 18, padding: 12, gap: 8, marginBottom: 12 }}>
          {p.transfers.map((t) => {
            const line = `${t.direction === 'incoming' ? `${t.fromName} owes you` : `You owe ${t.toName}`} ${formatMoney(t.amount, t.group.currency)}`
            return (
              <View
                key={transferKey(t)}
                style={{ flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: 10 }}
              >
                <View style={{ flexGrow: 1, flexShrink: 1, flexBasis: 160 }}>
                  <Text weight="semibold" style={{ fontSize: 15 }}>
                    {t.group.name}
                  </Text>
                  <Text style={{ fontSize: 14 }}>{line}</Text>
                </View>
                <Button
                  variant="light"
                  title="Record payment"
                  accessibilityLabel={`Record payment in ${t.group.name}: ${line}`}
                  busy={busyKey === transferKey(t)}
                  disabled={busyKey !== null}
                  onPress={() => onRecord([t], transferKey(t))}
                />
              </View>
            )
          })}
          {p.transfers.length > 1 && (
            <Button
              block
              title={`Record all ${p.transfers.length} payments`}
              busy={busyKey === p.key}
              disabled={busyKey !== null}
              onPress={() => onRecord(p.transfers, p.key)}
            />
          )}
          <Text style={{ fontSize: 13, color: theme.textMuted }}>
            Each payment is recorded in its own group, so every group stays even.
          </Text>
        </View>
      )}
    </View>
  )
}
