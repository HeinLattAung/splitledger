import type { Expense, ExpenseInput, GroupDetail, SplitType } from '@web/api/types'
import { todayIso } from '@web/lib/dates'
import { formatMoney, fromCents, parseAmount, toCents } from '@web/lib/money'
import { avatarColor, initial } from '@web/lib/overview'
import { equalSplit, inferSplitType } from '@web/lib/split'
import { router, useLocalSearchParams } from 'expo-router'
import { useEffect, useMemo, useRef, useState } from 'react'
import { KeyboardAvoidingView, Platform, Pressable, ScrollView, TextInput, View } from 'react-native'
import { useSafeAreaInsets } from 'react-native-safe-area-context'
import { ApiError, api, newIdempotencyKey } from '@/api'
import { useAuth } from '@/auth'
import { Button } from '@/components/Button'
import { Choice } from '@/components/Choice'
import { DateField } from '@/components/DateField'
import { Field } from '@/components/Field'
import { Icon, icons } from '@/components/Icon'
import { ModalHeader } from '@/components/ModalHeader'
import { Notice } from '@/components/Notice'
import { Segmented } from '@/components/Segmented'
import { Text } from '@/components/Text'
import { MAX_FONT_SCALE, fonts, radius, tileColor, useTheme } from '@/theme'
import { useToast } from '@/toast'
import { closeScreen } from '@/navigation'

const MODES = [
  { value: 'EQUAL', label: 'Equally' },
  { value: 'EXACT', label: 'Exact amounts' },
] as const

interface Form {
  description: string
  amount: string
  payerId: string
  date: string
  mode: SplitType
  included: Set<string>
  exact: Record<string, string>
}

function formFrom(expense: Expense | null, group: GroupDetail, meId: string): Form {
  const everyone = group.members.map((m) => m.userId)
  if (!expense) {
    return {
      description: '',
      amount: '',
      payerId: meId,
      date: todayIso(),
      mode: 'EQUAL',
      included: new Set(everyone),
      exact: {},
    }
  }
  const shares = new Map(expense.splits.map((s) => [s.userId, toCents(s.amount)]))
  return {
    description: expense.description,
    amount: expense.totalAmount.toFixed(2),
    payerId: expense.paidBy.userId,
    date: expense.expenseDate,
    mode: inferSplitType(toCents(expense.totalAmount), shares, expense.paidBy.userId),
    included: new Set(shares.keys()),
    exact: Object.fromEntries(expense.splits.map((s) => [s.userId, s.amount.toFixed(2)])),
  }
}

/** Add an expense to a group, or change or delete one. The split preview uses the backend's rounding rules. */
export default function ExpenseScreen() {
  const { id, expenseId } = useLocalSearchParams<{ id: string; expenseId?: string }>()
  const theme = useTheme()
  const insets = useSafeAreaInsets()
  const me = useAuth().user!
  const showToast = useToast()

  const [group, setGroup] = useState<GroupDetail | null>(null)
  const [expense, setExpense] = useState<Expense | null>(null)
  const [form, setForm] = useState<Form | null>(null)
  const [loadError, setLoadError] = useState('')
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState('')
  const [notice, setNotice] = useState('')
  const [saving, setSaving] = useState(false)
  const [confirmingDelete, setConfirmingDelete] = useState(false)
  // A retried save (double tap, flaky network) reuses the key, so it can't add the expense twice.
  const idempotencyKey = useRef(newIdempotencyKey()).current

  useEffect(() => {
    Promise.all([api.group(id), expenseId ? api.expenses(id) : Promise.resolve([])])
      .then(([g, list]) => {
        const found = expenseId ? (list.find((e) => e.id === expenseId) ?? null) : null
        if (expenseId && !found) throw new ApiError(404, { detail: 'This expense was deleted.' })
        setGroup(g)
        setExpense(found)
        setForm(formFrom(found, g, me.id))
      })
      .catch((e) => setLoadError(e instanceof ApiError ? e.message : 'Could not load the group.'))
  }, [id, expenseId, me.id])

  const update = (patch: Partial<Form>) => setForm((f) => (f ? { ...f, ...patch } : f))
  const members = group?.members ?? []
  const nameOf = (userId: string) =>
    userId === me.id ? 'You' : (members.find((m) => m.userId === userId)?.fullName ?? 'Someone')
  const myRole = members.find((m) => m.userId === me.id)?.role
  const canChange = !expense || expense.createdBy === me.id || expense.paidBy.userId === me.id || myRole === 'OWNER'

  const parsedTotal = form ? parseAmount(form.amount) : null
  const totalCents = parsedTotal && parsedTotal > 0 ? toCents(parsedTotal) : 0
  const orderedIncluded = useMemo(
    () => (form ? members.map((m) => m.userId).filter((uid) => form.included.has(uid)) : []),
    [form, members],
  )
  const equalShares = form ? equalSplit(totalCents, orderedIncluded, form.payerId) : new Map<string, number>()
  const exactCents = form
    ? members.map((m) => {
        const raw = form.exact[m.userId]?.trim() ?? ''
        const value = raw === '' ? 0 : parseAmount(raw)
        return value === null ? null : toCents(value)
      })
    : []
  const exactInvalid = exactCents.some((c) => c === null)
  const exactRemaining = totalCents - exactCents.reduce<number>((sum, c) => sum + (c ?? 0), 0)

  const extraCentNote = (() => {
    const n = orderedIncluded.length
    if (!form || form.mode !== 'EQUAL' || !totalCents || n < 2 || totalCents % n === 0) return ''
    const payerShares = orderedIncluded.includes(form.payerId)
    const first = payerShares ? form.payerId : orderedIncluded[0]
    const who = first === me.id ? 'you take' : `${nameOf(first)} takes`
    const what = totalCents % n === 1 ? 'the extra cent' : 'one of the extra cents'
    const why = payerShares ? (first === me.id ? ' because you paid' : ' because they paid') : ''
    return `It doesn't split evenly, so ${who} ${what}${why}.`
  })()

  const canSave =
    !!form &&
    canChange &&
    !saving &&
    form.description.trim() !== '' &&
    totalCents > 0 &&
    (form.mode === 'EQUAL' ? orderedIncluded.length > 0 : !exactInvalid && exactRemaining === 0)

  function buildInput(f: Form): ExpenseInput {
    const base = {
      description: f.description.trim(),
      totalAmount: fromCents(totalCents),
      expenseDate: f.date,
      paidByUserId: f.payerId,
      splitType: f.mode,
    }
    return f.mode === 'EQUAL'
      ? { ...base, participantUserIds: orderedIncluded }
      : {
          ...base,
          splits: members
            .map((m, i) => ({ userId: m.userId, amount: fromCents(exactCents[i] ?? 0) }))
            .filter((s) => s.amount > 0),
        }
  }

  async function save() {
    if (!form || !group || !canSave) return
    setSaving(true)
    setErrors({})
    setFormError('')
    try {
      if (expense) {
        await api.updateExpense(group.id, expense.id, { ...buildInput(form), version: expense.version })
        showToast({ message: 'Changes saved.' })
      } else {
        const created = await api.createExpense(group.id, buildInput(form), idempotencyKey)
        showToast({ message: `Added ${created.description}.` })
      }
      closeScreen()
    } catch (e) {
      if (e instanceof ApiError && e.status === 409 && expense) {
        // Someone else saved first: show their version instead of overwriting it.
        const latest = (await api.expenses(group.id)).find((x) => x.id === expense.id)
        if (latest) {
          setExpense(latest)
          setForm(formFrom(latest, group, me.id))
          setNotice(
            'Someone changed this expense while you were editing. This is their version now; make your change again.',
          )
        } else {
          setNotice('Someone deleted this expense while you were editing it.')
        }
      } else if (e instanceof ApiError) {
        setErrors(e.fieldErrors)
        setFormError(Object.keys(e.fieldErrors).length ? 'Check the highlighted fields.' : e.message)
      } else {
        setFormError('Something went wrong. Try again.')
      }
    } finally {
      setSaving(false)
    }
  }

  async function remove() {
    if (!expense || !group) return
    if (!confirmingDelete) {
      setConfirmingDelete(true)
      return
    }
    setSaving(true)
    try {
      await api.deleteExpense(group.id, expense.id)
      showToast({ message: `Deleted ${expense.description}.` })
      closeScreen()
    } catch (e) {
      setFormError(e instanceof ApiError ? e.message : 'Could not delete it. Try again.')
      setSaving(false)
    }
  }

  function toggle(userId: string) {
    if (!form) return
    const included = new Set(form.included)
    if (included.has(userId)) included.delete(userId)
    else included.add(userId)
    update({ included })
  }

  const currency = group?.currency ?? me.defaultCurrency

  return (
    <KeyboardAvoidingView
      style={{ flex: 1, backgroundColor: theme.surface }}
      behavior={Platform.OS === 'ios' ? 'padding' : undefined}
    >
      <ModalHeader title={expense ? 'Edit expense' : 'Add an expense'} subtitle={group?.name} />
      {loadError ? (
        <View style={{ padding: 20 }}>
          <Notice tone="warn">{loadError}</Notice>
        </View>
      ) : !form || !group ? null : (
        <>
          <ScrollView
            keyboardShouldPersistTaps="handled"
            contentContainerStyle={{ paddingHorizontal: 20, paddingBottom: 24, gap: 16 }}
          >
            {notice ? <Notice tone="sun">{notice}</Notice> : null}
            {!canChange && (
              <Notice>Only whoever added it, the person who paid or the group owner can change this expense.</Notice>
            )}

            <View style={{ flexDirection: 'row', gap: 10 }}>
              <View style={{ flex: 3 }}>
                <Field
                  label="What for?"
                  value={form.description}
                  onChangeText={(description) => update({ description })}
                  placeholder="Dinner, tickets, rent…"
                  maxLength={255}
                  editable={canChange}
                  error={errors.description && `Description ${errors.description}`}
                />
              </View>
              <View style={{ flex: 2 }}>
                <Field
                  label={`Amount (${currency})`}
                  value={form.amount}
                  onChangeText={(amount) => update({ amount })}
                  placeholder="0.00"
                  keyboardType="decimal-pad"
                  editable={canChange}
                  style={{ textAlign: 'right', fontFamily: fonts.bold, fontSize: 20, borderColor: theme.text }}
                  error={errors.totalAmount && `Amount ${errors.totalAmount}`}
                />
              </View>
            </View>

            <View style={{ gap: 6 }}>
              <Text weight="medium" style={{ fontSize: 14 }}>
                Who paid?
              </Text>
              <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8 }} accessibilityRole="radiogroup">
                {members.map((m) => (
                  <Choice
                    key={m.userId}
                    label={nameOf(m.userId)}
                    selected={form.payerId === m.userId}
                    onPress={() => canChange && update({ payerId: m.userId })}
                  />
                ))}
              </View>
            </View>

            <DateField label="When?" value={form.date} onChange={(date) => canChange && update({ date })} />

            <View style={{ gap: 8 }}>
              <Text weight="medium" style={{ fontSize: 14 }}>
                How to split it?
              </Text>
              <Segmented
                options={MODES}
                value={form.mode}
                onChange={(mode) => canChange && update({ mode })}
                label="How to split it"
              />
              <View
                accessibilityLabel={form.mode === 'EQUAL' ? 'Who shares it' : 'How much each person pays'}
                style={{ marginTop: 4 }}
              >
                {members.map((m, i) => {
                  const included = form.included.has(m.userId)
                  return (
                    <View
                      key={m.userId}
                      style={{
                        flexDirection: 'row',
                        alignItems: 'center',
                        gap: 12,
                        paddingVertical: 8,
                        borderBottomWidth: i === members.length - 1 ? 0 : 1,
                        borderBottomColor: theme.line,
                      }}
                    >
                      {form.mode === 'EQUAL' && (
                        <Pressable
                          accessibilityRole="checkbox"
                          accessibilityState={{ checked: included }}
                          accessibilityLabel={`${nameOf(m.userId)} shares it`}
                          onPress={() => canChange && toggle(m.userId)}
                          hitSlop={8}
                          style={{
                            width: 26,
                            height: 26,
                            borderRadius: 8,
                            borderWidth: 2,
                            borderColor: theme.text,
                            backgroundColor: included ? theme.primary : 'transparent',
                            alignItems: 'center',
                            justifyContent: 'center',
                          }}
                        >
                          {included && <Icon path={icons.check} size={16} strokeWidth={3} color={theme.onPrimary} />}
                        </Pressable>
                      )}
                      <View
                        style={{
                          width: 34,
                          height: 34,
                          borderRadius: 17,
                          backgroundColor: tileColor(theme, avatarColor(m.userId)),
                          alignItems: 'center',
                          justifyContent: 'center',
                        }}
                      >
                        <Text weight="bold" style={{ fontSize: 14 }}>
                          {initial(m.fullName)}
                        </Text>
                      </View>
                      <Text weight="medium" style={{ flex: 1 }}>
                        {nameOf(m.userId)}
                      </Text>
                      {form.mode === 'EQUAL' ? (
                        <Text weight="bold">
                          {included && totalCents
                            ? formatMoney(fromCents(equalShares.get(m.userId) ?? 0), currency)
                            : '–'}
                        </Text>
                      ) : (
                        <TextInput
                          accessibilityLabel={m.userId === me.id ? 'You pay' : `${nameOf(m.userId)} pays`}
                          value={form.exact[m.userId] ?? ''}
                          onChangeText={(text) => update({ exact: { ...form.exact, [m.userId]: text } })}
                          editable={canChange}
                          keyboardType="decimal-pad"
                          maxFontSizeMultiplier={MAX_FONT_SCALE}
                          placeholder="0.00"
                          placeholderTextColor={theme.textFaint}
                          style={{
                            width: 110,
                            height: 44,
                            borderWidth: 2,
                            borderColor: theme.fieldLine,
                            borderRadius: radius.control,
                            paddingHorizontal: 12,
                            textAlign: 'right',
                            backgroundColor: theme.field,
                            color: theme.text,
                            fontFamily: fonts.semibold,
                            fontSize: 16,
                          }}
                        />
                      )}
                    </View>
                  )
                })}
              </View>
              {form.mode === 'EQUAL' && extraCentNote ? <Notice tone="good">{extraCentNote}</Notice> : null}
              {form.mode === 'EQUAL' && orderedIncluded.length === 0 ? (
                <Notice tone="warn">Pick at least one person to share it.</Notice>
              ) : null}
              {form.mode === 'EXACT' && totalCents > 0 ? (
                exactInvalid ? (
                  <Notice tone="warn">Use amounts like 12 or 12.50.</Notice>
                ) : exactRemaining === 0 ? (
                  <Notice tone="good">All {formatMoney(fromCents(totalCents), currency)} is shared out.</Notice>
                ) : exactRemaining > 0 ? (
                  <Notice tone="warn">Still to share out: {formatMoney(fromCents(exactRemaining), currency)}</Notice>
                ) : (
                  <Notice tone="warn">
                    That's {formatMoney(fromCents(-exactRemaining), currency)} more than the total.
                  </Notice>
                )
              ) : null}
            </View>

            {formError ? <Notice tone="warn">{formError}</Notice> : null}
          </ScrollView>

          {canChange && (
            <View
              style={{
                flexDirection: 'row',
                gap: 10,
                paddingHorizontal: 20,
                paddingTop: 10,
                paddingBottom: insets.bottom + 12,
                borderTopWidth: 1,
                borderTopColor: theme.line,
              }}
            >
              {expense && (
                <Button
                  block
                  variant="outline"
                  title={confirmingDelete ? 'Tap again' : 'Delete'}
                  onPress={remove}
                  disabled={saving}
                  style={{ flex: 1 }}
                />
              )}
              <Button
                block
                title={expense ? 'Save changes' : 'Add expense'}
                onPress={save}
                busy={saving}
                disabled={!canSave}
                style={{ flex: 2 }}
              />
            </View>
          )}
        </>
      )}
    </KeyboardAvoidingView>
  )
}
