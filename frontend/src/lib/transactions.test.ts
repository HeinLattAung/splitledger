import { describe, expect, it } from 'vitest'
import type { Transaction } from '../api/types'
import { categoriesFor, fromLocalInput, groupByDay, periodRange, signedCents, toLocalInput } from './transactions'

const now = new Date(2026, 10, 29, 15, 30) // Sunday 29 November 2026, 15:30 local time

function entry(type: Transaction['type'], amount: number, occurredAt: Date): Transaction {
  return {
    id: occurredAt.toISOString(),
    type,
    amount,
    currency: 'EUR',
    category: type === 'INCOME' ? 'SALARY' : 'FOOD',
    note: null,
    occurredAt: occurredAt.toISOString(),
    createdAt: occurredAt.toISOString(),
  }
}

describe('periodRange', () => {
  it('runs a week from Monday to the next Monday', () => {
    const week = periodRange('week', 0, now)
    expect(week.from).toEqual(new Date(2026, 10, 23))
    expect(week.to).toEqual(new Date(2026, 10, 30))
    expect(week.label).toBe('23 Nov – 29 Nov')
  })

  it('moves back by whole periods', () => {
    expect(periodRange('month', -1, now)).toMatchObject({
      from: new Date(2026, 9, 1),
      to: new Date(2026, 10, 1),
      label: 'October 2026',
    })
    expect(periodRange('month', -11, now).label).toBe('December 2025')
    expect(periodRange('year', 0, now)).toMatchObject({ from: new Date(2026, 0, 1), to: new Date(2027, 0, 1) })
  })

  it('has no bounds for all time', () => {
    expect(periodRange('all', 0, now)).toEqual({ from: null, to: null, label: 'All time' })
  })
})

describe('groupByDay', () => {
  it('groups newest-first entries by day with each day’s net', () => {
    const days = groupByDay(
      [
        entry('EXPENSE', 12.5, new Date(2026, 10, 29, 12)),
        entry('INCOME', 100, new Date(2026, 10, 29, 9)),
        entry('EXPENSE', 4.2, new Date(2026, 10, 28, 20)),
        entry('EXPENSE', 30, new Date(2026, 10, 22, 19)),
      ],
      now,
    )
    expect(days.map((d) => [d.label, d.items.length, d.netCents])).toEqual([
      ['Today', 2, 8750],
      ['Yesterday', 1, -420],
      ['22 Nov', 1, -3000],
    ])
  })
})

describe('categories and amounts', () => {
  it('offers only the categories that fit the type, with Other in both', () => {
    expect(categoriesFor('INCOME').map((c) => c.id)).toEqual([
      'SALARY',
      'BUSINESS',
      'GIFT',
      'INVESTMENT',
      'REFUND',
      'OTHER',
    ])
    expect(categoriesFor('EXPENSE').map((c) => c.id)).toContain('OTHER')
    expect(categoriesFor('EXPENSE').map((c) => c.id)).not.toContain('SALARY')
  })

  it('signs income positive and expenses negative', () => {
    expect(signedCents({ type: 'INCOME', amount: 10.1 })).toBe(1010)
    expect(signedCents({ type: 'EXPENSE', amount: 10.1 })).toBe(-1010)
  })

  it('round-trips the date-and-time field through local time', () => {
    expect(toLocalInput(now)).toBe('2026-11-29T15:30')
    expect(new Date(fromLocalInput('2026-11-29T15:30')).getTime()).toBe(now.getTime())
  })
})
