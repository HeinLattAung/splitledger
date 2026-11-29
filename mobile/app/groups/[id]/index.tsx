import type { Expense, GroupBalances, GroupDetail, SuggestedTransfer } from '@web/api/types'
import { dayNumber, monthShort } from '@web/lib/dates'
import { formatMoney, toCents } from '@web/lib/money'
import { avatarColor, groupLook, groupStatus, initial, tileColor as tileForId } from '@web/lib/overview'
import { router, useFocusEffect, useLocalSearchParams } from 'expo-router'
import { useCallback, useState } from 'react'
import { Pressable, RefreshControl, ScrollView, View } from 'react-native'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { ApiError, api } from '@/api'
import { useAuth } from '@/auth'
import { Button } from '@/components/Button'
import { Hero } from '@/components/Hero'
import { Icon, icons } from '@/components/Icon'
import { Notice } from '@/components/Notice'
import { StatusBarCover } from '@/components/StatusBarCover'
import { Text } from '@/components/Text'
import { recordPayments } from '@/payments'
import { tileColor, useTheme } from '@/theme'
import { useToast } from '@/toast'
import { closeScreen } from '@/navigation'

/** A group: your balance, who owes what, and its expenses. */
export default function GroupScreen() {
  const { id } = useLocalSearchParams<{ id: string }>()
  const theme = useTheme()
  const insets = useSafeAreaInsets()
  const me = useAuth().user!
  const [group, setGroup] = useState<GroupDetail | null>(null)
  const [balances, setBalances] = useState<GroupBalances | null>(null)
  const [expenses, setExpenses] = useState<Expense[]>([])
  const [error, setError] = useState('')
  const [refreshing, setRefreshing] = useState(false)
  const [recording, setRecording] = useState<string | null>(null)
  const showToast = useToast()

  const load = useCallback(async () => {
    setError('')
    try {
      const [g, b, e] = await Promise.all([api.group(id), api.balances(id), api.expenses(id)])
      setGroup(g)
      setBalances(b)
      setExpenses(e)
    } catch (e) {
      setError(
        e instanceof ApiError && e.status === 403
          ? "You're not a member of this group."
          : e instanceof ApiError && e.status === 404
            ? 'This group no longer exists.'
            : e instanceof ApiError
              ? e.message
              : 'Could not load this group.',
      )
    }
  }, [id])

  // Reload when coming back from adding or editing an expense.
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

  const transferKey = (t: SuggestedTransfer) => `${t.fromUserId}-${t.toUserId}`
  const paymentText = (t: SuggestedTransfer) =>
    `${t.fromUserId === me.id ? 'You pay' : `${t.fromName} pays`} ${t.toUserId === me.id ? 'you' : t.toName}`

  async function record(t: SuggestedTransfer) {
    if (!group) return
    setRecording(transferKey(t))
    try {
      await recordPayments(
        [{ groupId: group.id, currency: group.currency, payerId: t.fromUserId, payeeId: t.toUserId, amount: t.amount }],
        load,
        showToast,
      )
    } finally {
      setRecording(null)
    }
  }

  const status = balances ? groupStatus(balances, me.id) : null
  const look = group ? groupLook(group) : null
  const isOwner = group?.members.find((m) => m.userId === me.id)?.role === 'OWNER'
  const names = group ? ['You', ...group.members.filter((m) => m.userId !== me.id).map((m) => m.fullName)] : []
  const membersLine =
    names.length <= 1 ? names.join('') : `${names.slice(0, -1).join(', ')} and ${names[names.length - 1]}`

  const rows = [...(balances?.balances ?? [])].sort((a, b) => a.netBalance - b.netBalance)
  const maxCents = Math.max(1, ...rows.map((r) => Math.abs(toCents(r.netBalance))))

  function paidLine(e: Expense) {
    const who = e.paidBy.userId === me.id ? 'You' : e.paidBy.fullName
    const mine = e.splits.find((s) => s.userId === me.id)
    return mine ? `${who} paid, your share ${formatMoney(mine.amount, e.currency)}` : `${who} paid, not shared with you`
  }

  const toneColor = (cents: number) => (cents < 0 ? theme.owe : cents > 0 ? theme.owed : theme.text)

  return (
    <View style={{ flex: 1, backgroundColor: theme.surface }}>
      <ScrollView
        contentContainerStyle={{ paddingBottom: insets.bottom + 110 }}
        refreshControl={<RefreshControl refreshing={refreshing} onRefresh={refresh} tintColor={theme.text} />}
      >
        <Hero>
          <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' }}>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Back to groups"
              onPress={() => closeScreen()}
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
            {isOwner && (
              <Button
                variant="light"
                title="Invite"
                onPress={() => router.push({ pathname: '/groups/[id]/add-person', params: { id } })}
              />
            )}
          </View>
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
                <Text
                  weight="bold"
                  style={{ fontSize: 26, color: theme.onHero }}
                  accessibilityRole="header"
                  numberOfLines={3}
                >
                  {group.name}
                </Text>
                <Text style={{ fontSize: 15, color: theme.onHero }} numberOfLines={2}>
                  {membersLine}, paying in {group.currency}
                </Text>
              </View>
            </View>
          )}
          {status && group && (
            <View
              style={{
                flexDirection: 'row',
                flexWrap: 'wrap',
                columnGap: 12,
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
                numberOfLines={1}
                adjustsFontSizeToFit
                style={{ fontSize: 26, color: toneColor(status.netCents) }}
              >
                {formatMoney(Math.abs(status.netCents) / 100, group.currency)}
              </Text>
            </View>
          )}
        </Hero>

        <View style={{ paddingHorizontal: 20, paddingTop: 20, gap: 20 }}>
          {error ? (
            <Notice tone="warn">{error}</Notice>
          ) : !group || !balances ? (
            [0, 1, 2].map((n) => (
              <View key={n} style={{ height: 56, borderRadius: 16, backgroundColor: theme.surfaceSunken }} />
            ))
          ) : (
            <>
              <View>
                <Text weight="bold" style={{ fontSize: 20, marginBottom: 4 }} accessibilityRole="header">
                  Who owes what
                </Text>
                {rows.map((b) => {
                  const isMe = b.userId === me.id
                  const cents = toCents(b.netBalance)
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
                  const width = `${Math.round((Math.abs(cents) / maxCents) * 100)}%` as const
                  return (
                    <View
                      key={b.userId}
                      accessibilityLabel={`${sentence} ${formatMoney(Math.abs(b.netBalance), balances.currency)}`}
                      style={{
                        flexDirection: 'row',
                        alignItems: 'center',
                        gap: 12,
                        paddingVertical: 10,
                        borderBottomWidth: 1,
                        borderBottomColor: theme.line,
                      }}
                    >
                      <View
                        style={{
                          width: 40,
                          height: 40,
                          borderRadius: 20,
                          backgroundColor: tileColor(theme, avatarColor(b.userId)),
                          alignItems: 'center',
                          justifyContent: 'center',
                        }}
                      >
                        <Text weight="bold">{initial(isMe ? me.fullName : b.fullName)}</Text>
                      </View>
                      <View style={{ flex: 1, gap: 6 }}>
                        <Text weight="medium">{sentence}</Text>
                        <View style={{ height: 6, borderRadius: 3, backgroundColor: theme.surfaceSunken }}>
                          <View
                            style={{
                              width,
                              height: 6,
                              borderRadius: 3,
                              backgroundColor: cents < 0 ? theme.barOwe : theme.barOwed,
                            }}
                          />
                        </View>
                      </View>
                      <Text weight="bold" style={{ fontSize: 17, color: toneColor(cents) }}>
                        {formatMoney(Math.abs(b.netBalance), balances.currency)}
                      </Text>
                    </View>
                  )
                })}
              </View>

              {balances.suggestedTransfers.length > 0 ? (
                <View style={{ backgroundColor: theme.sunSoft, borderRadius: 22, padding: 16, gap: 10 }}>
                  <View>
                    <Text weight="bold" style={{ fontSize: 20 }} accessibilityRole="header">
                      Settle up in {balances.suggestedTransfers.length}{' '}
                      {balances.suggestedTransfers.length === 1 ? 'payment' : 'payments'}
                    </Text>
                    <Text style={{ fontSize: 14, color: theme.textMuted }}>
                      The fewest payments that make everyone even.
                    </Text>
                  </View>
                  {balances.suggestedTransfers.map((t) => (
                    <View
                      key={transferKey(t)}
                      style={{
                        // With large text on a small phone the button moves under the sentence instead of squeezing it.
                        flexDirection: 'row',
                        flexWrap: 'wrap',
                        alignItems: 'center',
                        gap: 10,
                        backgroundColor: theme.surface,
                        borderRadius: 16,
                        paddingVertical: 10,
                        paddingLeft: 14,
                        paddingRight: 10,
                      }}
                    >
                      <View style={{ flexGrow: 1, flexShrink: 1, flexBasis: 160 }}>
                        <Text weight="semibold">{paymentText(t)}</Text>
                        <Text weight="bold" style={{ fontSize: 18 }}>
                          {formatMoney(t.amount, balances.currency)}
                        </Text>
                      </View>
                      <Button
                        title="Record payment"
                        accessibilityLabel={`Record payment: ${paymentText(t)} ${formatMoney(t.amount, balances.currency)}`}
                        busy={recording === transferKey(t)}
                        disabled={recording !== null}
                        onPress={() => record(t)}
                      />
                    </View>
                  ))}
                </View>
              ) : (
                <Notice>Everyone is even. Nothing to settle.</Notice>
              )}

              <View>
                <Text weight="bold" style={{ fontSize: 20, marginBottom: 4 }} accessibilityRole="header">
                  Expenses
                </Text>
                {expenses.length === 0 && (
                  <Text style={{ color: theme.textMuted, fontSize: 15 }}>
                    No expenses yet. Add the first one to see who owes whom.
                  </Text>
                )}
                {expenses.map((e, i) => (
                  <Pressable
                    key={e.id}
                    accessibilityRole="button"
                    accessibilityLabel={`${e.description}, ${formatMoney(e.totalAmount, e.currency)}. ${paidLine(e)}`}
                    onPress={() => router.push({ pathname: '/groups/[id]/expense', params: { id, expenseId: e.id } })}
                    style={({ pressed }) => ({
                      flexDirection: 'row',
                      alignItems: 'center',
                      gap: 12,
                      paddingVertical: 12,
                      borderBottomWidth: i === expenses.length - 1 ? 0 : 1,
                      borderBottomColor: theme.line,
                      opacity: pressed ? 0.7 : 1,
                    })}
                  >
                    <View
                      style={{
                        width: 48,
                        height: 48,
                        borderRadius: 16,
                        backgroundColor: tileColor(theme, tileForId(e.id)),
                        alignItems: 'center',
                        justifyContent: 'center',
                      }}
                    >
                      <Text weight="bold" style={{ fontSize: 17, lineHeight: 19 }}>
                        {dayNumber(e.expenseDate)}
                      </Text>
                      <Text weight="medium" style={{ fontSize: 12, lineHeight: 14 }}>
                        {monthShort(e.expenseDate)}
                      </Text>
                    </View>
                    <View style={{ flex: 1, gap: 3 }}>
                      <Text weight="semibold" style={{ fontSize: 17 }} numberOfLines={1}>
                        {e.description}
                      </Text>
                      <Text style={{ fontSize: 14, color: theme.textMuted }}>{paidLine(e)}</Text>
                    </View>
                    <Text weight="bold">{formatMoney(e.totalAmount, e.currency)}</Text>
                  </Pressable>
                ))}
              </View>
            </>
          )}
        </View>
      </ScrollView>
      <StatusBarCover />

      {group && (
        <View
          style={{
            position: 'absolute',
            left: 0,
            right: 0,
            bottom: 0,
            paddingHorizontal: 20,
            paddingTop: 12,
            paddingBottom: insets.bottom + 12,
            backgroundColor: theme.surface,
          }}
        >
          <Button
            block
            title="+  Add an expense"
            onPress={() => router.push({ pathname: '/groups/[id]/expense', params: { id } })}
          />
        </View>
      )}
    </View>
  )
}
