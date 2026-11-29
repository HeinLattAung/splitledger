import type { Transaction, TransactionCategory, TransactionType } from '../api/types'
import { addDays, formatDayMonth, relativeDayLabel, startOfWeek, toIso } from './dates'
import { toCents } from './money'

/** How each category looks and which kind of entry it can be used for. Paths are on a 24x24 grid. */
export interface CategoryInfo {
  id: TransactionCategory
  label: string
  types: TransactionType[]
  tile: string
  icon: string
}

const EXPENSE: TransactionType[] = ['EXPENSE']
const INCOME: TransactionType[] = ['INCOME']

export const CATEGORIES: CategoryInfo[] = [
  {
    id: 'FOOD',
    label: 'Food',
    types: EXPENSE,
    tile: 'var(--tile-sun)',
    icon: 'M6 3v6a3 3 0 006 0V3M9 3v18M18 21V3c-2.5 1-4 4-4 9h4',
  },
  {
    id: 'TRANSPORT',
    label: 'Transport',
    types: EXPENSE,
    tile: 'var(--tile-blue)',
    icon: 'M5 4h14v12H5zM5 11h14M8 19v-3M16 19v-3',
  },
  {
    id: 'SHOPPING',
    label: 'Shopping',
    types: EXPENSE,
    tile: 'var(--tile-pink)',
    icon: 'M6 8h12l-1 12H7zM9 8a3 3 0 016 0',
  },
  {
    id: 'BILLS',
    label: 'Bills',
    types: EXPENSE,
    tile: 'var(--tile-violet)',
    icon: 'M6 3h12v18l-3-2-3 2-3-2-3 2zM9 8h6M9 12h6',
  },
  {
    id: 'HOUSING',
    label: 'Housing',
    types: EXPENSE,
    tile: 'var(--tile-sun)',
    icon: 'M3 11l9-7 9 7M5 9.5V20h14V9.5M10 20v-6h4v6',
  },
  {
    id: 'HEALTH',
    label: 'Health',
    types: EXPENSE,
    tile: 'var(--tile-pink)',
    icon: 'M12 20s-7-4.5-7-10a4 4 0 017-2.6A4 4 0 0119 10c0 5.5-7 10-7 10z',
  },
  {
    id: 'ENTERTAINMENT',
    label: 'Fun',
    types: EXPENSE,
    tile: 'var(--tile-violet)',
    icon: 'M4 5h16v14H4zM10 9l5 3-5 3z',
  },
  {
    id: 'TRAVEL',
    label: 'Travel',
    types: EXPENSE,
    tile: 'var(--tile-blue)',
    icon: 'M2 16l20-8-6 12-3-5-5-1zM13 15l-2 4',
  },
  {
    id: 'EDUCATION',
    label: 'Education',
    types: EXPENSE,
    tile: 'var(--tile-mint)',
    icon: 'M3 9l9-5 9 5-9 5zM7 11v5c3 2 7 2 10 0v-5',
  },
  {
    id: 'SALARY',
    label: 'Salary',
    types: INCOME,
    tile: 'var(--tile-mint)',
    icon: 'M3 7h18v13H3zM8 7V5a2 2 0 012-2h4a2 2 0 012 2v2M3 13h18',
  },
  {
    id: 'BUSINESS',
    label: 'Business',
    types: INCOME,
    tile: 'var(--tile-mint)',
    icon: 'M4 20h16M7 16v-5M12 16V8M17 16V5',
  },
  {
    id: 'GIFT',
    label: 'Gift',
    types: INCOME,
    tile: 'var(--tile-mint)',
    icon: 'M4 11h16v10H4zM3 7h18v4H3zM12 7v14M12 7C10.5 4 7 4 7 5.5S9.5 7 12 7zm0 0c1.5-3 5-3 5-1.5S14.5 7 12 7z',
  },
  {
    id: 'INVESTMENT',
    label: 'Investment',
    types: INCOME,
    tile: 'var(--tile-mint)',
    icon: 'M3 17l6-6 4 4 8-8M15 7h6v6',
  },
  {
    id: 'REFUND',
    label: 'Refund',
    types: INCOME,
    tile: 'var(--tile-mint)',
    icon: 'M9 14l-5-5 5-5M4 9h11a5 5 0 010 10h-3',
  },
  {
    id: 'OTHER',
    label: 'Other',
    types: ['INCOME', 'EXPENSE'],
    tile: 'var(--tile-violet)',
    icon: 'M5 12h.01M12 12h.01M19 12h.01',
  },
]

export function categoriesFor(type: TransactionType): CategoryInfo[] {
  return CATEGORIES.filter((c) => c.types.includes(type))
}

export function categoryInfo(id: TransactionCategory): CategoryInfo {
  return CATEGORIES.find((c) => c.id === id) ?? CATEGORIES[CATEGORIES.length - 1]
}

// ---- Periods ----

export type Period = 'week' | 'month' | 'year' | 'all'

export interface PeriodRange {
  /** Inclusive start, or null for all time. */
  from: Date | null
  /** Exclusive end, or null for all time. */
  to: Date | null
  label: string
}

const monthYear = new Intl.DateTimeFormat('en-GB', { month: 'long', year: 'numeric' })

/** The week (from Monday), month or year containing `now`, moved back or forward by `offset` periods. */
export function periodRange(period: Period, offset: number, now: Date = new Date()): PeriodRange {
  if (period === 'week') {
    const from = addDays(startOfWeek(now), offset * 7)
    const to = addDays(from, 7)
    return { from, to, label: `${formatDayMonth(toIso(from))} – ${formatDayMonth(toIso(addDays(to, -1)))}` }
  }
  if (period === 'month') {
    const from = new Date(now.getFullYear(), now.getMonth() + offset, 1)
    return { from, to: new Date(from.getFullYear(), from.getMonth() + 1, 1), label: monthYear.format(from) }
  }
  if (period === 'year') {
    const from = new Date(now.getFullYear() + offset, 0, 1)
    return { from, to: new Date(from.getFullYear() + 1, 0, 1), label: String(from.getFullYear()) }
  }
  return { from: null, to: null, label: 'All time' }
}

// ---- History ----

export interface DayGroup {
  key: string
  label: string
  /** Income minus expenses that day, in cents. */
  netCents: number
  items: Transaction[]
}

/** Newest-first entries grouped by local day ("Today", "Yesterday", "22 Nov"). */
export function groupByDay(transactions: Transaction[], now: Date = new Date()): DayGroup[] {
  const groups: DayGroup[] = []
  for (const t of transactions) {
    const key = toIso(new Date(t.occurredAt))
    let group = groups[groups.length - 1]
    if (!group || group.key !== key) {
      group = { key, label: relativeDayLabel(t.occurredAt, now), netCents: 0, items: [] }
      groups.push(group)
    }
    group.items.push(t)
    group.netCents += signedCents(t)
  }
  return groups
}

/** Positive for income, negative for an expense. */
export function signedCents(t: Pick<Transaction, 'type' | 'amount'>): number {
  return t.type === 'INCOME' ? toCents(t.amount) : -toCents(t.amount)
}

// ---- The date-and-time field ----

/** "2026-11-29T15:04" in local time, as an <input type="datetime-local"> expects. */
export function toLocalInput(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${toIso(date)}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

/** The instant a datetime-local value means on this device, as an ISO string for the API. */
export function fromLocalInput(value: string): string {
  return new Date(value).toISOString()
}
