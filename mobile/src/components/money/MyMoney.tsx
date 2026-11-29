import type { MoneySummary, Transaction, TransactionCategory, TransactionType } from '@web/api/types'
import { formatMoney, fromCents, toCents } from '@web/lib/money'
import {
  CATEGORIES,
  categoriesFor,
  categoryInfo,
  groupByDay,
  periodRange,
  signedCents,
  type Period,
} from '@web/lib/transactions'
import { useFocusEffect } from 'expo-router'
import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { Pressable, RefreshControl, ScrollView, View } from 'react-native'
import { ApiError, api } from '@/api'
import { useAuth } from '@/auth'
import { Button } from '@/components/Button'
import { Choice } from '@/components/Choice'
import { Field } from '@/components/Field'
import { Icon, icons } from '@/components/Icon'
import { Notice } from '@/components/Notice'
import { Segmented } from '@/components/Segmented'
import { Text } from '@/components/Text'
import { tileColor, useTheme } from '@/theme'
import { useToast } from '@/toast'
import { EntrySheet } from './EntrySheet'

const PAGE_SIZE = 30
const PERIODS = [
  { value: 'week', label: 'Week' },
  { value: 'month', label: 'Month' },
  { value: 'year', label: 'Year' },
  { value: 'all', label: 'All' },
] as const
const TYPE_FILTERS = [
  { value: 'ALL', label: 'All' },
  { value: 'INCOME', label: 'Income' },
  { value: 'EXPENSE', label: 'Expenses' },
] as const
const time = new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit' })

/**
 * The personal money manager: total balance, the period's income and expenses, a summary by category,
 * and the history with filters. `header` is drawn at the top of the scrolling page.
 */
export function MyMoney({ header }: { header: ReactNode }) {
  const theme = useTheme()
  const currency = useAuth().user!.defaultCurrency
  const showToast = useToast()

  const [period, setPeriod] = useState<Period>('month')
  const [offset, setOffset] = useState(0)
  const range = useMemo(() => periodRange(period, offset), [period, offset])
  const rangeQuery = useMemo(() => ({ from: range.from?.toISOString(), to: range.to?.toISOString() }), [range])

  const [summary, setSummary] = useState<MoneySummary | null>(null)
  const [items, setItems] = useState<Transaction[] | null>(null)
  const [nextBefore, setNextBefore] = useState<string | null>(null)
  const [error, setError] = useState('')
  const [loadingMore, setLoadingMore] = useState(false)
  const [refreshing, setRefreshing] = useState(false)

  const [typeFilter, setTypeFilter] = useState<'ALL' | TransactionType>('ALL')
  const [categoryFilter, setCategoryFilter] = useState<TransactionCategory | null>(null)
  const [search, setSearch] = useState('')
  const [searchQuery, setSearchQuery] = useState('')
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)
  useEffect(() => {
    clearTimeout(timer.current)
    timer.current = setTimeout(() => setSearchQuery(search.trim()), 250)
    return () => clearTimeout(timer.current)
  }, [search])

  const [sheet, setSheet] = useState<{ transaction: Transaction | null; type: TransactionType } | null>(null)

  const listQuery = useMemo(
    () => ({
      ...rangeQuery,
      type: typeFilter === 'ALL' ? undefined : typeFilter,
      category: categoryFilter ?? undefined,
      q: searchQuery || undefined,
      limit: PAGE_SIZE,
    }),
    [rangeQuery, typeFilter, categoryFilter, searchQuery],
  )

  const load = useCallback(async () => {
    setError('')
    try {
      const [s, page] = await Promise.all([api.moneySummary(rangeQuery), api.transactions(listQuery)])
      setSummary(s)
      setItems(page.items)
      setNextBefore(page.nextBefore)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not load your money.')
    }
  }, [rangeQuery, listQuery])

  useFocusEffect(
    useCallback(() => {
      load()
    }, [load]),
  )

  async function loadMore() {
    if (!nextBefore) return
    setLoadingMore(true)
    try {
      const page = await api.transactions({ ...listQuery, before: nextBefore })
      setItems((current) => [...(current ?? []), ...page.items])
      setNextBefore(page.nextBefore)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not load older entries.')
    } finally {
      setLoadingMore(false)
    }
  }

  async function refresh() {
    setRefreshing(true)
    await load()
    setRefreshing(false)
  }

  function changePeriod(next: Period) {
    setPeriod(next)
    setOffset(0)
  }
  function changeType(next: 'ALL' | TransactionType) {
    setTypeFilter(next)
    if (categoryFilter && next !== 'ALL' && !categoriesFor(next).some((c) => c.id === categoryFilter)) {
      setCategoryFilter(null)
    }
  }
  const filtering = typeFilter !== 'ALL' || !!categoryFilter || !!searchQuery
  function clearFilters() {
    setTypeFilter('ALL')
    setCategoryFilter(null)
    setSearch('')
    setSearchQuery('')
  }

  const money = (amount: number) => formatMoney(amount, currency)
  const signed = (cents: number) => `${cents > 0 ? '+' : cents < 0 ? '−' : ''}${money(fromCents(Math.abs(cents)))}`
  const balanceText = (amount: number) => (amount < 0 ? `−${money(-amount)}` : money(amount))

  const savedLine = (() => {
    const s = summary
    if (!s || (s.income === 0 && s.expense === 0)) return ''
    if (s.net > 0 && s.income > 0)
      return `You kept ${money(s.net)}, ${Math.round((s.net / s.income) * 100)}% of what came in.`
    if (s.net < 0) return `You spent ${money(-s.net)} more than came in.`
    return 'What came in and what went out are even.'
  })()

  function breakdown(type: TransactionType) {
    const rows = (summary?.categories ?? []).filter((c) => c.type === type)
    const total = rows.reduce((sum, c) => sum + toCents(c.amount), 0) || 1
    return rows.map((c) => ({
      ...c,
      info: categoryInfo(c.category),
      percent: Math.round((toCents(c.amount) / total) * 100),
    }))
  }
  const blocks = [
    { title: 'Where it went', rows: breakdown('EXPENSE'), bar: theme.barOwe },
    { title: 'Where it came from', rows: breakdown('INCOME'), bar: theme.barOwed },
  ].filter((b) => b.rows.length)

  const days = groupByDay(items ?? [])
  const categoryOptions = typeFilter === 'ALL' ? CATEGORIES : categoriesFor(typeFilter)

  async function onSaved(t: Transaction, kind: 'created' | 'updated') {
    setSheet(null)
    await load()
    const what = t.type === 'INCOME' ? 'income' : 'expense'
    showToast({ message: kind === 'created' ? `Added ${what}: ${money(t.amount)}.` : 'Changes saved.' })
  }
  async function onDeleted(t: Transaction) {
    setSheet(null)
    await load()
    showToast({ message: `Deleted ${categoryInfo(t.category).label.toLowerCase()}, ${money(t.amount)}.` })
  }

  const heading = (text: string) => (
    <Text weight="bold" style={{ fontSize: 22 }} accessibilityRole="header">
      {text}
    </Text>
  )

  return (
    <>
      <ScrollView
        style={{ backgroundColor: theme.surface }}
        contentContainerStyle={{ paddingBottom: 32 }}
        keyboardShouldPersistTaps="handled"
        refreshControl={<RefreshControl refreshing={refreshing} onRefresh={refresh} tintColor={theme.text} />}
      >
        {header}
        <View style={{ paddingHorizontal: 20, paddingTop: 20, gap: 18 }}>
          <View style={{ gap: 10 }}>
            <Segmented options={PERIODS} value={period} onChange={changePeriod} label="Period" />
            {period !== 'all' && (
              <View style={{ flexDirection: 'row', alignItems: 'center' }}>
                <StepButton label={`Previous ${period}`} icon={icons.back} onPress={() => setOffset(offset - 1)} />
                <Text
                  weight="semibold"
                  style={{ flex: 1, textAlign: 'center', fontSize: 17 }}
                  accessibilityLiveRegion="polite"
                >
                  {range.label}
                </Text>
                <StepButton
                  label={`Next ${period}`}
                  icon={icons.chevron}
                  disabled={offset >= 0}
                  onPress={() => setOffset(offset + 1)}
                />
              </View>
            )}
          </View>

          {error ? <Notice tone="warn">{error}</Notice> : null}

          <View style={{ backgroundColor: theme.primary, borderRadius: 24, padding: 20, gap: 4 }}>
            <Text weight="medium" style={{ color: theme.onPrimary, opacity: 0.85, fontSize: 15 }}>
              Total balance
            </Text>
            {/* Amounts never break mid-number: they shrink to fit instead. */}
            <Text weight="bold" numberOfLines={1} adjustsFontSizeToFit style={{ color: theme.onPrimary, fontSize: 36 }}>
              {summary ? balanceText(summary.balance) : '–'}
            </Text>
            <View
              style={{
                flexDirection: 'row',
                flexWrap: 'wrap',
                rowGap: 8,
                marginTop: 12,
                paddingTop: 12,
                borderTopWidth: 1,
                borderTopColor: theme.onPrimary + '40',
              }}
            >
              {[
                { label: 'Income', value: summary?.income },
                { label: 'Expenses', value: summary?.expense },
              ].map((x) => (
                <View key={x.label} style={{ flexGrow: 1, flexBasis: 120, gap: 2 }}>
                  <Text style={{ color: theme.onPrimary, opacity: 0.8, fontSize: 13 }}>{x.label}</Text>
                  <Text
                    weight="bold"
                    numberOfLines={1}
                    adjustsFontSizeToFit
                    style={{ color: theme.onPrimary, fontSize: 19 }}
                  >
                    {x.value === undefined ? '–' : money(x.value)}
                  </Text>
                </View>
              ))}
            </View>
          </View>
          <View style={{ flexDirection: 'row', gap: 10, marginTop: -6 }}>
            <Button
              variant="outline"
              title="+ Income"
              style={{ flex: 1 }}
              onPress={() => setSheet({ transaction: null, type: 'INCOME' })}
            />
            <Button
              title="+ Expense"
              style={{ flex: 1 }}
              onPress={() => setSheet({ transaction: null, type: 'EXPENSE' })}
            />
          </View>

          {summary && summary.count > 0 && (
            <View style={{ gap: 4 }}>
              {heading('Summary')}
              <Text style={{ fontSize: 14, color: theme.textMuted }}>{savedLine}</Text>
              {blocks.map((block) => (
                <View key={block.title}>
                  <Text weight="semibold" style={{ fontSize: 16, marginTop: 12, marginBottom: 2 }}>
                    {block.title}
                  </Text>
                  {block.rows.map((c) => (
                    <View
                      key={c.category}
                      style={{ flexDirection: 'row', alignItems: 'center', gap: 12, paddingVertical: 7 }}
                    >
                      <CategoryTile tile={c.info.tile} icon={c.info.icon} size={36} />
                      <View style={{ flex: 1, gap: 6 }}>
                        <Text weight="medium" style={{ fontSize: 15 }}>
                          {c.info.label}{' '}
                          <Text style={{ fontSize: 13, color: theme.textMuted }}>
                            {c.percent}% · {c.count}×
                          </Text>
                        </Text>
                        <View style={{ height: 6, borderRadius: 3, backgroundColor: theme.surfaceSunken }}>
                          <View
                            style={{ width: `${c.percent}%`, height: 6, borderRadius: 3, backgroundColor: block.bar }}
                          />
                        </View>
                      </View>
                      <Text weight="bold">{money(c.amount)}</Text>
                    </View>
                  ))}
                </View>
              ))}
            </View>
          )}

          <View style={{ gap: 10 }}>
            <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' }}>
              {heading('Transactions')}
              {filtering && (
                <Button variant="link" title="Clear filters" onPress={clearFilters} style={{ minHeight: 0 }} />
              )}
            </View>
            <Segmented options={TYPE_FILTERS} value={typeFilter} onChange={changeType} label="Show" />
            <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: 8 }}>
              <Choice label="All categories" selected={!categoryFilter} onPress={() => setCategoryFilter(null)} />
              {categoryOptions.map((c) => (
                <Choice
                  key={c.id}
                  label={c.label}
                  selected={categoryFilter === c.id}
                  onPress={() => setCategoryFilter(categoryFilter === c.id ? null : c.id)}
                />
              ))}
            </ScrollView>
            <Field
              label="Search notes"
              value={search}
              onChangeText={setSearch}
              placeholder="Coffee, rent, salary…"
              autoCorrect={false}
            />

            {!items ? (
              [0, 1, 2].map((n) => (
                <View key={n} style={{ height: 56, borderRadius: 16, backgroundColor: theme.surfaceSunken }} />
              ))
            ) : items.length === 0 ? (
              <View style={{ alignItems: 'center', paddingVertical: 24, gap: 6 }}>
                <Text weight="semibold" style={{ fontSize: 17 }}>
                  {filtering ? 'Nothing matches these filters' : `Nothing in ${range.label} yet`}
                </Text>
                {!filtering && (
                  <Text style={{ color: theme.textMuted, textAlign: 'center' }}>
                    Add what you earn and spend to see where your money goes.
                  </Text>
                )}
              </View>
            ) : (
              days.map((day) => (
                <View key={day.key}>
                  <View
                    style={{ flexDirection: 'row', justifyContent: 'space-between', paddingTop: 8, paddingBottom: 2 }}
                  >
                    <Text weight="semibold" style={{ fontSize: 14, color: theme.textMuted }}>
                      {day.label}
                    </Text>
                    <Text weight="semibold" style={{ fontSize: 14, color: day.netCents >= 0 ? theme.owed : theme.owe }}>
                      {signed(day.netCents)}
                    </Text>
                  </View>
                  {day.items.map((t, i) => {
                    const info = categoryInfo(t.category)
                    const cents = signedCents(t)
                    return (
                      <Pressable
                        key={t.id}
                        accessibilityRole="button"
                        accessibilityLabel={`${t.note || info.label}, ${info.label}, ${signed(cents)}`}
                        onPress={() => setSheet({ transaction: t, type: t.type })}
                        style={({ pressed }) => ({
                          flexDirection: 'row',
                          alignItems: 'center',
                          gap: 12,
                          paddingVertical: 10,
                          borderBottomWidth: i === day.items.length - 1 ? 0 : 1,
                          borderBottomColor: theme.line,
                          opacity: pressed ? 0.7 : 1,
                        })}
                      >
                        <CategoryTile tile={info.tile} icon={info.icon} size={44} />
                        <View style={{ flex: 1, gap: 2 }}>
                          <Text weight="semibold" style={{ fontSize: 16 }} numberOfLines={1}>
                            {t.note || info.label}
                          </Text>
                          <Text style={{ fontSize: 14, color: theme.textMuted }}>
                            {info.label} · {time.format(new Date(t.occurredAt))}
                          </Text>
                        </View>
                        <Text weight="bold" style={{ color: cents > 0 ? theme.owed : theme.text }}>
                          {signed(cents)}
                        </Text>
                      </Pressable>
                    )
                  })}
                </View>
              ))
            )}
            {nextBefore && <Button variant="outline" title="Show older" busy={loadingMore} onPress={loadMore} />}
          </View>
        </View>
      </ScrollView>

      {sheet && (
        <EntrySheet
          transaction={sheet.transaction}
          initialType={sheet.type}
          currency={currency}
          onClose={() => setSheet(null)}
          onSaved={onSaved}
          onDeleted={onDeleted}
        />
      )}
    </>
  )
}

function StepButton({
  label,
  icon,
  disabled,
  onPress,
}: {
  label: string
  icon: string
  disabled?: boolean
  onPress: () => void
}) {
  const theme = useTheme()
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityState={{ disabled: !!disabled }}
      disabled={disabled}
      onPress={onPress}
      style={{
        width: 44,
        height: 44,
        borderRadius: 22,
        backgroundColor: theme.surfaceSunken,
        alignItems: 'center',
        justifyContent: 'center',
        opacity: disabled ? 0.35 : 1,
      }}
    >
      <Icon path={icon} size={20} strokeWidth={2.4} color={theme.text} />
    </Pressable>
  )
}

function CategoryTile({ tile, icon, size }: { tile: string; icon: string; size: number }) {
  const theme = useTheme()
  return (
    <View
      style={{
        width: size,
        height: size,
        borderRadius: size / 3,
        backgroundColor: tileColor(theme, tile),
        alignItems: 'center',
        justifyContent: 'center',
      }}
    >
      <Icon path={icon} size={size / 2} strokeWidth={1.9} color={theme.text} />
    </View>
  )
}
