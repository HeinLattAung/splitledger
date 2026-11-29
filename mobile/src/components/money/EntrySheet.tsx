import type { Transaction, TransactionCategory, TransactionType } from '@web/api/types'
import { toIso } from '@web/lib/dates'
import { formatMoney, parseAmount } from '@web/lib/money'
import { categoriesFor } from '@web/lib/transactions'
import { useRef, useState } from 'react'
import { KeyboardAvoidingView, Modal, Platform, Pressable, ScrollView, View } from 'react-native'
import { SafeAreaProvider, useSafeAreaInsets } from 'react-native-safe-area-context'
import { ApiError, api, newIdempotencyKey } from '@/api'
import { Button } from '@/components/Button'
import { Choice } from '@/components/Choice'
import { ContentColumn } from '@/components/ContentColumn'
import { DateField } from '@/components/DateField'
import { Field } from '@/components/Field'
import { Icon, icons } from '@/components/Icon'
import { Notice } from '@/components/Notice'
import { Segmented } from '@/components/Segmented'
import { Text } from '@/components/Text'
import { TimeField } from '@/components/TimeField'
import { fonts, tileColor, useTheme } from '@/theme'

const TYPES = [
  { value: 'EXPENSE', label: 'Expense' },
  { value: 'INCOME', label: 'Income' },
] as const

const pad = (n: number) => String(n).padStart(2, '0')

/** Add income or an expense, or change or delete one, in a sheet over My money. */
export function EntrySheet(props: {
  transaction: Transaction | null
  initialType: TransactionType
  currency: string
  onClose: () => void
  onSaved: (transaction: Transaction, kind: 'created' | 'updated') => void
  onDeleted: (transaction: Transaction) => void
}) {
  return (
    <Modal animationType="slide" presentationStyle="pageSheet" onRequestClose={props.onClose}>
      <SafeAreaProvider>
        <ContentColumn>
          <EntryForm {...props} />
        </ContentColumn>
      </SafeAreaProvider>
    </Modal>
  )
}

function EntryForm({
  transaction: editing,
  initialType,
  currency,
  onClose,
  onSaved,
  onDeleted,
}: Parameters<typeof EntrySheet>[0]) {
  const theme = useTheme()
  const insets = useSafeAreaInsets()
  const start = editing ? new Date(editing.occurredAt) : new Date()

  const [type, setType] = useState<TransactionType>(editing?.type ?? initialType)
  const [amount, setAmount] = useState(editing ? editing.amount.toFixed(2) : '')
  const [category, setCategory] = useState<TransactionCategory | null>(editing?.category ?? null)
  const [note, setNote] = useState(editing?.note ?? '')
  const [date, setDate] = useState(toIso(start))
  const [time, setTime] = useState(`${pad(start.getHours())}:${pad(start.getMinutes())}`)
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState('')
  const [saving, setSaving] = useState(false)
  const [confirmingDelete, setConfirmingDelete] = useState(false)
  // A retried save (double tap, flaky network) reuses the key, so it can't create the entry twice.
  const idempotencyKey = useRef(newIdempotencyKey()).current

  const categories = categoriesFor(type)
  const parsed = parseAmount(amount)
  const when = new Date(`${date}T${time}`)
  const whenValid = /^\d{4}-\d{2}-\d{2}$/.test(date) && /^\d{2}:\d{2}$/.test(time) && !Number.isNaN(when.getTime())
  const canSave = !saving && parsed !== null && parsed > 0 && !!category && whenValid
  const money = parsed ? ` ${formatMoney(parsed, currency)}` : ''
  const saveLabel = editing ? 'Save changes' : type === 'INCOME' ? `Add income${money}` : `Add expense${money}`

  function changeType(next: TransactionType) {
    setType(next)
    // A category that only fits the other type is cleared.
    if (category && !categoriesFor(next).some((c) => c.id === category)) setCategory(null)
  }

  async function save() {
    if (!canSave) return
    setSaving(true)
    setErrors({})
    setFormError('')
    const body = {
      type,
      amount: parsed!,
      category: category!,
      note: note.trim() || null,
      occurredAt: when.toISOString(),
    }
    try {
      const result = editing
        ? await api.updateTransaction(editing.id, body)
        : await api.createTransaction(body, idempotencyKey)
      onSaved(result, editing ? 'updated' : 'created')
    } catch (e) {
      if (e instanceof ApiError) {
        setErrors(e.fieldErrors)
        setFormError(Object.keys(e.fieldErrors).length ? '' : e.message)
      } else {
        setFormError('Could not save. Check your connection and try again.')
      }
      setSaving(false)
    }
  }

  async function remove() {
    if (!editing) return
    if (!confirmingDelete) {
      setConfirmingDelete(true)
      return
    }
    setSaving(true)
    try {
      await api.deleteTransaction(editing.id)
      onDeleted(editing)
    } catch (e) {
      setFormError(e instanceof ApiError ? e.message : 'Could not delete. Try again.')
      setSaving(false)
    }
  }

  return (
    <KeyboardAvoidingView
      style={{ flex: 1, backgroundColor: theme.surface }}
      behavior={Platform.OS === 'ios' ? 'padding' : undefined}
    >
      <View
        style={{ flexDirection: 'row', alignItems: 'center', paddingTop: 20, paddingHorizontal: 20, paddingBottom: 12 }}
      >
        <Text weight="bold" style={{ flex: 1, fontSize: 22 }} accessibilityRole="header">
          {editing ? 'Edit entry' : 'New entry'}
        </Text>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Close"
          onPress={onClose}
          style={{
            width: 44,
            height: 44,
            borderRadius: 22,
            backgroundColor: theme.surfaceSunken,
            alignItems: 'center',
            justifyContent: 'center',
          }}
        >
          <Icon path={icons.close} size={20} strokeWidth={2.4} color={theme.text} />
        </Pressable>
      </View>

      <ScrollView
        keyboardShouldPersistTaps="handled"
        contentContainerStyle={{ paddingHorizontal: 20, paddingBottom: 24, gap: 16 }}
      >
        <Segmented options={TYPES} value={type} onChange={changeType} label="Type" />

        <Field
          label={`Amount (${currency})`}
          value={amount}
          onChangeText={setAmount}
          placeholder="0.00"
          keyboardType="decimal-pad"
          style={{ textAlign: 'right', fontFamily: fonts.bold, fontSize: 22, borderColor: theme.text }}
          error={errors.amount && `Amount ${errors.amount}`}
        />

        <View style={{ gap: 6 }}>
          <Text weight="medium" style={{ fontSize: 14 }}>
            Category
          </Text>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8 }} accessibilityRole="radiogroup">
            {categories.map((c) => (
              <Choice
                key={c.id}
                selected={category === c.id}
                onPress={() => setCategory(c.id)}
                accessibilityLabel={c.label}
                style={{ width: '31%', paddingVertical: 10, paddingHorizontal: 4, gap: 5 }}
              >
                <View
                  style={{
                    width: 36,
                    height: 36,
                    borderRadius: 12,
                    backgroundColor: tileColor(theme, c.tile),
                    alignItems: 'center',
                    justifyContent: 'center',
                  }}
                >
                  <Icon path={c.icon} size={20} strokeWidth={1.9} color={theme.text} />
                </View>
                <Text weight={category === c.id ? 'semibold' : 'medium'} style={{ fontSize: 13 }}>
                  {c.label}
                </Text>
              </Choice>
            ))}
          </View>
        </View>

        <Field
          label="Note (optional)"
          value={note}
          onChangeText={setNote}
          maxLength={255}
          placeholder={type === 'INCOME' ? 'November salary' : 'Groceries at the market'}
        />

        <View style={{ flexDirection: 'row', gap: 10 }}>
          <View style={{ flex: 3 }}>
            <DateField label="Date" value={date} onChange={setDate} />
          </View>
          <View style={{ flex: 1.3 }}>
            <TimeField label="Time" value={time} onChange={setTime} />
          </View>
        </View>
        {errors.occurredAt ? <Text style={{ color: theme.owe, fontSize: 13 }}>Date {errors.occurredAt}</Text> : null}

        {formError ? <Notice tone="warn">{formError}</Notice> : null}
      </ScrollView>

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
        {editing && (
          <Button
            block
            variant="outline"
            title={confirmingDelete ? 'Tap again' : 'Delete'}
            onPress={remove}
            disabled={saving}
            style={{ flex: 1 }}
          />
        )}
        <Button block title={saveLabel} onPress={save} busy={saving} disabled={!canSave} style={{ flex: 2 }} />
      </View>
    </KeyboardAvoidingView>
  )
}
