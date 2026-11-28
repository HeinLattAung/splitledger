import { describe, expect, it } from 'vitest'
import type { ActivityItem, GroupBalances, GroupSummary } from '../api/types'
import { byPerson, groupLook, groupStatus, totals, type MyTransfer } from './overview'
import { GROUP_ICONS, guessIcon } from './groupIcons'
import { describeActivity } from './activity'
import { monthCells, myDailyShares, sumRange, weekTotals } from './spending'

const balances: GroupBalances = {
  groupId: 'g1',
  currency: 'EUR',
  balances: [
    { userId: 'hein', fullName: 'Hein', netBalance: 56.66 },
    { userId: 'mai', fullName: 'Mai', netBalance: 6.67 },
    { userId: 'thura', fullName: 'Thura', netBalance: -63.33 },
  ],
  suggestedTransfers: [
    { fromUserId: 'thura', fromName: 'Thura', toUserId: 'hein', toName: 'Hein', amount: 56.66 },
    { fromUserId: 'thura', fromName: 'Thura', toUserId: 'mai', toName: 'Mai', amount: 6.67 },
  ],
}

describe('groupStatus', () => {
  it('says who owes you', () => {
    expect(groupStatus(balances, 'hein')).toEqual({ netCents: 5666, tone: 'owed', sentence: 'Thura owes you €56.66' })
  })

  it('says whom you owe', () => {
    expect(groupStatus(balances, 'thura').sentence).toBe('You owe 2 people €63.33')
  })

  it('distinguishes you being even from everyone being even', () => {
    const settled = {
      ...balances,
      balances: balances.balances.map((b) => ({ ...b, netBalance: 0 })),
      suggestedTransfers: [],
    }
    expect(groupStatus(settled, 'hein').sentence).toBe('Everyone is settled up')
  })
})

describe('totals', () => {
  it('adds up per currency', () => {
    const result = totals([
      { currency: 'EUR', status: { netCents: 5666, tone: 'owed', sentence: '' } },
      { currency: 'EUR', status: { netCents: -1240, tone: 'owe', sentence: '' } },
      { currency: 'USD', status: { netCents: 1000, tone: 'owed', sentence: '' } },
    ])
    expect(Object.fromEntries(result.owed)).toEqual({ EUR: 5666, USD: 1000 })
    expect(Object.fromEntries(result.owe)).toEqual({ EUR: 1240 })
  })
})

describe('describeActivity', () => {
  const expense = {
    id: 'e1',
    groupId: 'g1',
    description: 'Tram tickets',
    totalAmount: 60,
    currency: 'EUR',
    expenseDate: '2026-11-29',
    paidBy: { userId: 'mai', fullName: 'Mai' },
    createdBy: 'mai',
    createdAt: '',
    version: 0,
    splits: [],
  }
  const item = (
    type: ActivityItem['type'],
    data: unknown,
    actor = { userId: 'mai', fullName: 'Mai' },
  ): ActivityItem => ({
    id: 'a',
    type,
    actor,
    occurredAt: '2026-11-29T10:00:00Z',
    data: data as Record<string, unknown>,
  })

  it('describes an edit with the old amount', () => {
    const line = describeActivity(
      item('EXPENSE_UPDATED', { before: { ...expense, totalAmount: 55 }, after: expense }),
      'hein',
      'Lisbon trip',
    )
    expect(line).toEqual({
      title: 'Mai changed Tram tickets',
      detail: 'Lisbon trip, was €55.00',
      amount: '€60.00',
      struck: false,
    })
  })

  it('uses "You" for the signed-in user and strikes undone payments', () => {
    const settlement = {
      payer: { userId: 'thura', fullName: 'Thura' },
      payee: { userId: 'hein', fullName: 'Hein' },
      amount: 56.66,
      currency: 'EUR',
    }
    const line = describeActivity(
      item('SETTLEMENT_DELETED', settlement, { userId: 'hein', fullName: 'Hein' }),
      'hein',
      'Lisbon trip',
    )
    expect(line.title).toBe('You undid a payment')
    expect(line.detail).toBe('Lisbon trip, Thura to you')
    expect(line.struck).toBe(true)
  })

  it('describes joining through an invite link', () => {
    const joined = { groupId: 'g1', member: { userId: 'thura', fullName: 'Thura' }, via: 'INVITE_LINK' }
    expect(describeActivity(item('MEMBER_JOINED', joined), 'hein', 'Lisbon trip').title).toBe(
      'Thura joined Lisbon trip',
    )
  })
})

describe('spending', () => {
  const split = (userId: string, amount: number) => ({ userId, fullName: userId, amount })
  const expenses = [
    { expenseDate: '2026-11-29', splits: [split('hein', 10), split('mai', 20)] },
    { expenseDate: '2026-11-29', splits: [split('hein', 4.46)] },
    { expenseDate: '2026-11-25', splits: [split('hein', 33.34)] },
    { expenseDate: '2026-11-25', splits: [split('mai', 99)] },
  ] as never[]

  it('sums your share per day', () => {
    const byDay = myDailyShares(expenses, 'hein')
    expect(byDay.get('2026-11-29')).toBe(1446)
    expect(byDay.get('2026-11-25')).toBe(3334)
    expect(sumRange(byDay, '2026-11-01', '2026-11-30')).toBe(4780)
  })

  it('builds a Monday-first week and month', () => {
    const byDay = myDailyShares(expenses, 'hein')
    const today = new Date(2026, 10, 29)
    const week = weekTotals(byDay, today)
    expect(week.map((d) => d.iso)).toEqual([
      '2026-11-23',
      '2026-11-24',
      '2026-11-25',
      '2026-11-26',
      '2026-11-27',
      '2026-11-28',
      '2026-11-29',
    ])
    expect(week[6]).toMatchObject({ cents: 1446, isToday: true })
    const cells = monthCells(byDay, today)
    expect(cells.slice(0, 6).every((c) => c.day === null)).toBe(true) // 1 Nov 2026 is a Sunday
    expect(cells[6].day).toBe(1)
    expect(cells.filter((c) => c.day !== null)).toHaveLength(30)
  })
})

describe('guessIcon', () => {
  it('picks an icon from words in the group name', () => {
    expect(guessIcon('Lisbon trip')).toBe('trip')
    expect(guessIcon('Flat 4B')).toBe('home')
    expect(guessIcon('Friday football')).toBe('sport')
    expect(guessIcon("Mai's birthday dinner")).toBe('food')
  })

  it('returns null when nothing fits', () => {
    expect(guessIcon('Group 7')).toBeNull()
  })
})

describe('groupLook', () => {
  it('uses the icon the group chose over a guess from its name', () => {
    const home = GROUP_ICONS.find((i) => i.id === 'home')!.path
    expect(groupLook({ id: 'g1', name: 'Lisbon trip', icon: 'home' }).icon).toBe(home)
  })
})

describe('byPerson', () => {
  const flat: GroupSummary = {
    id: 'flat',
    name: 'Flat',
    description: null,
    currency: 'EUR',
    icon: null,
    role: 'OWNER',
    createdAt: '',
  }
  const trip = { ...flat, id: 'trip', name: 'Trip' }
  const t = (group: GroupSummary, from: string, to: string, amount: number): MyTransfer => ({
    group,
    fromUserId: from,
    fromName: from,
    toUserId: to,
    toName: to,
    amount,
    direction: to === 'me' ? 'incoming' : 'outgoing',
  })

  it('shows someone in two groups once, with the total', () => {
    const people = byPerson([t(flat, 'mai', 'me', 25.4), t(trip, 'mai', 'me', 67.75), t(trip, 'sam', 'me', 76.15)])
    expect(people.map((p) => [p.name, p.netCents, p.transfers.length])).toEqual([
      ['mai', 9315, 2],
      ['sam', 7615, 1],
    ])
  })

  it('nets money owed both ways between the same two people', () => {
    const [mai] = byPerson([t(flat, 'mai', 'me', 25.4), t(trip, 'me', 'mai', 30)])
    expect(mai.netCents).toBe(-460)
  })
})
