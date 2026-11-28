import type { Expense } from '../api/types'
import { addDays, startOfWeek, toIso } from './dates'
import { toCents } from './money'

/** Your share of each expense, by calendar day (YYYY-MM-DD -> cents). */
export function myDailyShares(expenses: Expense[], meId: string): Map<string, number> {
  const byDay = new Map<string, number>()
  for (const expense of expenses) {
    const mine = expense.splits.find((s) => s.userId === meId)
    if (!mine) continue
    const day = expense.expenseDate.slice(0, 10)
    byDay.set(day, (byDay.get(day) ?? 0) + toCents(mine.amount))
  }
  return byDay
}

export interface MyItem {
  expense: Expense
  shareCents: number
}

export function myItemsOn(expenses: Expense[], meId: string, dayIso: string): MyItem[] {
  return expenses
    .filter((e) => e.expenseDate.slice(0, 10) === dayIso)
    .map((expense) => ({ expense, shareCents: toCents(expense.splits.find((s) => s.userId === meId)?.amount ?? 0) }))
    .filter((item) => item.shareCents > 0)
}

/** The seven days (Monday first) of the week containing `today`, with your share for each. */
export function weekTotals(byDay: Map<string, number>, today: Date) {
  const monday = startOfWeek(today)
  return Array.from({ length: 7 }, (_, i) => {
    const date = addDays(monday, i)
    const iso = toIso(date)
    return { date, iso, cents: byDay.get(iso) ?? 0, isToday: iso === toIso(today), isFuture: date > today }
  })
}

export function sumRange(byDay: Map<string, number>, fromIso: string, toIsoInclusive: string): number {
  let total = 0
  for (const [day, cents] of byDay) {
    if (day >= fromIso && day <= toIsoInclusive) total += cents
  }
  return total
}

/** Calendar cells for the month containing `today`: leading blanks so the 1st lands on its weekday (Monday first). */
export function monthCells(byDay: Map<string, number>, today: Date) {
  const first = new Date(today.getFullYear(), today.getMonth(), 1)
  const daysInMonth = new Date(today.getFullYear(), today.getMonth() + 1, 0).getDate()
  const leading = (first.getDay() + 6) % 7
  const cells: { day: number | null; iso: string; cents: number; isToday: boolean; isFuture: boolean }[] = []
  for (let i = 0; i < leading; i++) cells.push({ day: null, iso: '', cents: 0, isToday: false, isFuture: false })
  for (let d = 1; d <= daysInMonth; d++) {
    const date = new Date(today.getFullYear(), today.getMonth(), d)
    const iso = toIso(date)
    cells.push({ day: d, iso, cents: byDay.get(iso) ?? 0, isToday: iso === toIso(today), isFuture: date > today })
  }
  return cells
}
