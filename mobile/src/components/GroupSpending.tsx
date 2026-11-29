import type { Expense } from '@web/api/types'
import { addDays, monthLong, startOfWeek, toIso, todayIso, weekdayShort } from '@web/lib/dates'
import { formatMoney, formatTotals, fromCents, parseAmount, toCents } from '@web/lib/money'
import { tileColor as tileForId, totals } from '@web/lib/overview'
import { monthCells, myDailyShares, myItemsOn, sumRange, weekTotals } from '@web/lib/spending'
import { useFocusEffect } from 'expo-router'
import { useCallback, useEffect, useState, type ReactNode } from 'react'
import { RefreshControl, ScrollView, View } from 'react-native'
import { ApiError, api } from '@/api'
import { useAuth } from '@/auth'
import { Button } from '@/components/Button'
import { Field } from '@/components/Field'
import { TotalBox } from '@/components/Hero'
import { Notice } from '@/components/Notice'
import { Segmented } from '@/components/Segmented'
import { Text } from '@/components/Text'
import { loadOverview, type GroupEntry } from '@/overview'
import { storage } from '@/storage'
import { tileColor, useTheme } from '@/theme'

const PERIODS = [
  { value: 'day', label: 'Day' },
  { value: 'week', label: 'Week' },
  { value: 'month', label: 'Month' },
] as const

/**
 * Your share of the groups' expenses by day, week and month, a monthly budget (kept on this phone),
 * what you're owed and owe, and where this month's money went. Same as the web app's Group spending.
 */
export function GroupSpending({ header }: { header: ReactNode }) {
  const theme = useTheme()
  const me = useAuth().user!
  const currency = me.defaultCurrency
  const today = new Date()

  const [entries, setEntries] = useState<GroupEntry[] | null>(null)
  const [expenses, setExpenses] = useState<(Expense & { groupName: string })[]>([])
  const [error, setError] = useState('')
  const [refreshing, setRefreshing] = useState(false)
  const [period, setPeriod] = useState<(typeof PERIODS)[number]['value']>('week')

  const load = useCallback(async () => {
    setError('')
    try {
      const next = await loadOverview(me.id)
      const lists = await Promise.all(next.map((e) => api.expenses(e.group.id)))
      // Shown in your usual currency; groups in other currencies are left out of the charts.
      setExpenses(
        lists.flatMap((list, i) =>
          list.filter((e) => e.currency === currency).map((e) => ({ ...e, groupName: next[i].group.name })),
        ),
      )
      setEntries(next)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not load your spending.')
    }
  }, [me.id, currency])

  useFocusEffect(
    useCallback(() => {
      load()
    }, [load]),
  )

  // ---- monthly budget, kept on this phone ----
  const budgetKey = `splitledger.budget.${me.id}`
  const [budgetCents, setBudgetCents] = useState<number | null>(null)
  const [editingBudget, setEditingBudget] = useState(false)
  const [budgetInput, setBudgetInput] = useState('')
  const [budgetError, setBudgetError] = useState('')
  useEffect(() => {
    storage.get(budgetKey).then((v) => setBudgetCents(Number(v) || null))
  }, [budgetKey])
  async function saveBudget() {
    const value = parseAmount(budgetInput)
    if (value === null || value <= 0) {
      setBudgetError('Enter an amount like 600 or 600.00')
      return
    }
    setBudgetCents(toCents(value))
    await storage.set(budgetKey, String(toCents(value)))
    setEditingBudget(false)
  }

  const money = (cents: number) => formatMoney(fromCents(cents), currency)
  const byDay = myDailyShares(expenses, me.id)
  const todayItems = myItemsOn(expenses, me.id, todayIso(today))
  const todayCents = todayItems.reduce((sum, i) => sum + i.shareCents, 0)
  const week = weekTotals(byDay, today)
  const weekCents = week.reduce((sum, d) => sum + d.cents, 0)
  const monday = startOfWeek(today)
  const lastWeekCents = sumRange(byDay, toIso(addDays(monday, -7)), toIso(addDays(monday, -1)))
  const weekMax = Math.max(1, ...week.map((d) => d.cents))
  const monthStart = toIso(new Date(today.getFullYear(), today.getMonth(), 1))
  const monthEnd = toIso(new Date(today.getFullYear(), today.getMonth() + 1, 0))
  const monthCents = sumRange(byDay, monthStart, monthEnd)
  const cells = monthCells(byDay, today)
  const daysLeft = new Date(today.getFullYear(), today.getMonth() + 1, 0).getDate() - today.getDate()

  const headline =
    period === 'day'
      ? `Today your share is ${money(todayCents)}`
      : period === 'week'
        ? `This week you spent ${money(weekCents)}`
        : `In ${monthLong(today)} you spent ${money(monthCents)}`
  const diff = weekCents - lastWeekCents
  const subline =
    period === 'day'
      ? todayItems.length
        ? `Across ${todayItems.length} ${todayItems.length === 1 ? 'expense' : 'expenses'}`
        : 'Nothing shared with you today'
      : period === 'week'
        ? diff === 0
          ? 'The same as last week'
          : `${money(Math.abs(diff))} ${diff > 0 ? 'more' : 'less'} than last week`
        : daysLeft === 0
          ? 'Last day of the month'
          : `With ${daysLeft} ${daysLeft === 1 ? 'day' : 'days'} of the month to go`

  const heat = (cents: number) =>
    cents === 0 ? theme.track : cents < 1500 ? theme.heat[0] : cents < 3000 ? theme.heat[1] : theme.heat[2]

  const sums = totals((entries ?? []).map((e) => ({ currency: e.group.currency, status: e.status })))
  const byGroup = (() => {
    const result = new Map<string, number>()
    for (const e of expenses) {
      if (e.expenseDate < monthStart || e.expenseDate > monthEnd) continue
      const mine = e.splits.find((s) => s.userId === me.id)
      if (mine) result.set(e.groupId, (result.get(e.groupId) ?? 0) + toCents(mine.amount))
    }
    const max = Math.max(1, ...result.values())
    return [...result.entries()]
      .sort((a, b) => b[1] - a[1])
      .map(([groupId, cents]) => ({
        groupId,
        name: entries?.find((x) => x.group.id === groupId)?.group.name ?? '',
        cents,
        percent: Math.round((cents / max) * 100),
      }))
  })()
  const budgetUsed = budgetCents ? Math.min(100, Math.round((monthCents / budgetCents) * 100)) : 0
  const budgetLeft = budgetCents ? budgetCents - monthCents : 0

  return (
    <ScrollView
      style={{ backgroundColor: theme.surface }}
      contentContainerStyle={{ paddingBottom: 32 }}
      keyboardShouldPersistTaps="handled"
      refreshControl={
        <RefreshControl
          refreshing={refreshing}
          onRefresh={async () => {
            setRefreshing(true)
            await load()
            setRefreshing(false)
          }}
          tintColor={theme.text}
        />
      }
    >
      {header}
      <View style={{ paddingHorizontal: 20, paddingTop: 20, gap: 14 }}>
        <Segmented options={PERIODS} value={period} onChange={setPeriod} label="Show spending for" />
        {error ? (
          <Notice tone="warn">{error}</Notice>
        ) : !entries ? (
          [0, 1, 2].map((n) => (
            <View key={n} style={{ height: 60, borderRadius: 16, backgroundColor: theme.surfaceSunken }} />
          ))
        ) : (
          <>
            <View style={{ gap: 4 }}>
              <Text weight="bold" style={{ fontSize: 22, lineHeight: 28 }} accessibilityRole="header">
                {headline}
              </Text>
              <Text style={{ fontSize: 14, color: theme.textMuted }}>{subline}</Text>
            </View>

            {period === 'day' &&
              todayItems.map((item) => (
                <View key={item.expense.id} style={{ flexDirection: 'row', alignItems: 'center', gap: 12 }}>
                  <View
                    style={{
                      width: 44,
                      height: 44,
                      borderRadius: 14,
                      backgroundColor: tileColor(theme, tileForId(item.expense.groupId)),
                    }}
                  />
                  <View style={{ flex: 1 }}>
                    <Text weight="semibold">{item.expense.description}</Text>
                    <Text style={{ fontSize: 14, color: theme.textMuted }}>
                      {(item.expense as Expense & { groupName: string }).groupName}, your share
                    </Text>
                  </View>
                  <Text weight="bold">{money(item.shareCents)}</Text>
                </View>
              ))}

            {period === 'week' && (
              <View
                accessibilityRole="image"
                accessibilityLabel={week.map((d) => `${weekdayShort(d.date)} ${money(d.cents)}`).join(', ')}
                style={{
                  height: 200,
                  flexDirection: 'row',
                  alignItems: 'flex-end',
                  gap: 8,
                  padding: 12,
                  borderRadius: 20,
                  backgroundColor: theme.field,
                }}
              >
                {week.map((d) => (
                  <View
                    key={d.iso}
                    style={{ flex: 1, alignItems: 'center', justifyContent: 'flex-end', gap: 6, height: '100%' }}
                  >
                    {(d.isToday || d.cents === weekMax) && (
                      <Text weight="bold" style={{ fontSize: 10 }} numberOfLines={1} adjustsFontSizeToFit>
                        {money(d.cents)}
                      </Text>
                    )}
                    <View
                      style={{
                        width: '100%',
                        maxWidth: 30,
                        height: Math.max(4, Math.round((d.cents / weekMax) * 120)),
                        borderTopLeftRadius: 10,
                        borderTopRightRadius: 10,
                        borderBottomLeftRadius: 4,
                        borderBottomRightRadius: 4,
                        backgroundColor: d.isToday ? theme.sun : theme.primary,
                      }}
                    />
                    <Text weight={d.isToday ? 'bold' : 'regular'} style={{ fontSize: 12 }}>
                      {weekdayShort(d.date)}
                    </Text>
                  </View>
                ))}
              </View>
            )}

            {period === 'month' && (
              <View
                accessibilityRole="image"
                accessibilityLabel={`${monthLong(today)}: darker yellow days are days you spent more`}
                style={{ padding: 12, borderRadius: 20, backgroundColor: theme.field, gap: 6 }}
              >
                <View style={{ flexDirection: 'row' }}>
                  {['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'].map((d) => (
                    <Text
                      key={d}
                      weight="semibold"
                      style={{ flex: 1, textAlign: 'center', fontSize: 12, color: theme.textMuted }}
                    >
                      {d}
                    </Text>
                  ))}
                </View>
                <View style={{ flexDirection: 'row', flexWrap: 'wrap' }}>
                  {cells.map((c, i) => (
                    <View key={i} style={{ width: `${100 / 7}%`, padding: 3 }}>
                      <View
                        style={{
                          height: 36,
                          borderRadius: 12,
                          alignItems: 'center',
                          justifyContent: 'center',
                          backgroundColor: c.day === null || c.isFuture ? 'transparent' : heat(c.cents),
                          borderWidth: c.isToday ? 3 : c.isFuture && c.day ? 2 : 0,
                          borderStyle: c.isFuture && !c.isToday ? 'dashed' : 'solid',
                          borderColor: c.isToday ? theme.text : theme.fieldLine,
                        }}
                      >
                        <Text
                          weight={c.isToday ? 'bold' : 'medium'}
                          style={{ fontSize: 14, color: c.isFuture ? theme.textFaint : theme.text }}
                        >
                          {c.day ?? ''}
                        </Text>
                      </View>
                    </View>
                  ))}
                </View>
              </View>
            )}

            <Text weight="bold" style={{ fontSize: 22, marginTop: 8 }} accessibilityRole="header">
              Shared costs
            </Text>
            <View style={{ backgroundColor: theme.sunSoft, borderRadius: 20, padding: 16, gap: 10 }}>
              <View
                style={{
                  flexDirection: 'row',
                  flexWrap: 'wrap',
                  justifyContent: 'space-between',
                  alignItems: 'center',
                  gap: 8,
                }}
              >
                <Text weight="semibold" style={{ fontSize: 17 }}>
                  {monthLong(today)} budget
                </Text>
                {!editingBudget && (
                  <Button
                    variant="light"
                    title={budgetCents ? 'Change' : 'Set a budget'}
                    onPress={() => {
                      setBudgetInput(budgetCents ? fromCents(budgetCents).toFixed(2) : '')
                      setBudgetError('')
                      setEditingBudget(true)
                    }}
                  />
                )}
              </View>
              {editingBudget ? (
                <View style={{ flexDirection: 'row', gap: 8, alignItems: 'flex-end' }}>
                  <View style={{ flex: 1 }}>
                    <Field
                      label={`Monthly budget (${currency})`}
                      value={budgetInput}
                      onChangeText={setBudgetInput}
                      keyboardType="decimal-pad"
                      autoFocus
                      error={budgetError || undefined}
                      onSubmitEditing={saveBudget}
                    />
                  </View>
                  <Button title="Save" onPress={saveBudget} style={{ marginBottom: budgetError ? 24 : 4 }} />
                </View>
              ) : budgetCents ? (
                <>
                  <View
                    accessibilityRole="progressbar"
                    accessibilityLabel="Budget used"
                    accessibilityValue={{ min: 0, max: 100, now: budgetUsed }}
                    style={{ height: 14, borderRadius: 7, backgroundColor: theme.surface, overflow: 'hidden' }}
                  >
                    <View
                      style={{
                        width: `${budgetUsed}%`,
                        height: '100%',
                        borderRadius: 7,
                        backgroundColor: theme.primary,
                      }}
                    />
                  </View>
                  <View style={{ flexDirection: 'row', justifyContent: 'space-between', gap: 8 }}>
                    <Text style={{ fontSize: 15 }}>
                      <Text weight="bold">{money(monthCents)}</Text> of {money(budgetCents)} spent
                    </Text>
                    <Text style={{ fontSize: 15, color: budgetLeft >= 0 ? theme.owed : theme.owe }}>
                      {budgetLeft >= 0 ? `${money(budgetLeft)} left` : `${money(-budgetLeft)} over`}
                    </Text>
                  </View>
                </>
              ) : (
                <Text style={{ fontSize: 14, color: theme.textMuted }}>
                  Set a monthly budget to see how much of it your share of shared costs uses.
                </Text>
              )}
            </View>

            <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 10 }}>
              <TotalBox label="You're owed" value={formatTotals(sums.owed, currency)} tone="owed" />
              <TotalBox label="You owe" value={formatTotals(sums.owe, currency)} tone="owe" />
            </View>

            {byGroup.length > 0 && (
              <View>
                <Text weight="semibold" style={{ fontSize: 17, marginTop: 6, marginBottom: 2 }}>
                  Where {monthLong(today)}'s money went
                </Text>
                {byGroup.map((g) => (
                  <View
                    key={g.groupId}
                    style={{ flexDirection: 'row', alignItems: 'center', gap: 12, paddingVertical: 9 }}
                  >
                    <View
                      style={{
                        width: 40,
                        height: 40,
                        borderRadius: 14,
                        backgroundColor: tileColor(theme, tileForId(g.groupId)),
                      }}
                    />
                    <View style={{ flex: 1, gap: 6 }}>
                      <Text weight="medium">{g.name}</Text>
                      <View style={{ height: 6, borderRadius: 3, backgroundColor: theme.track }}>
                        <View
                          style={{ width: `${g.percent}%`, height: 6, borderRadius: 3, backgroundColor: theme.primary }}
                        />
                      </View>
                    </View>
                    <Text weight="bold">{money(g.cents)}</Text>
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
