// Dates. Expense and settlement dates are calendar days ("2026-11-29"), with no time zone.

/** Today's calendar date in the user's time zone, as YYYY-MM-DD. */
export function todayIso(now: Date = new Date()): string {
  return toIso(now)
}

export function toIso(date: Date): string {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

export function parseIso(iso: string): Date {
  const [y, m, d] = iso.slice(0, 10).split('-').map(Number)
  return new Date(y, m - 1, d)
}

const shortMonth = new Intl.DateTimeFormat('en-GB', { month: 'short' })
const longMonth = new Intl.DateTimeFormat('en-GB', { month: 'long' })
const dayMonth = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short' })
const time = new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit' })
const weekday = new Intl.DateTimeFormat('en-GB', { weekday: 'short' })

export function dayNumber(iso: string): string {
  return String(parseIso(iso).getDate())
}

export function monthShort(iso: string): string {
  return shortMonth.format(parseIso(iso))
}

export function monthLong(date: Date): string {
  return longMonth.format(date)
}

export function formatDayMonth(iso: string): string {
  return dayMonth.format(parseIso(iso))
}

export function weekdayShort(date: Date): string {
  return weekday.format(date)
}

/** Monday of the week containing date. */
export function startOfWeek(date: Date): Date {
  const result = new Date(date.getFullYear(), date.getMonth(), date.getDate())
  const offset = (result.getDay() + 6) % 7 // Monday = 0
  result.setDate(result.getDate() - offset)
  return result
}

export function addDays(date: Date, days: number): Date {
  const result = new Date(date)
  result.setDate(result.getDate() + days)
  return result
}

/** "Today", "Yesterday" or "28 Nov" for a timestamp. */
export function relativeDayLabel(timestamp: string, now: Date = new Date()): string {
  const day = toIso(new Date(timestamp))
  if (day === toIso(now)) return 'Today'
  if (day === toIso(addDays(now, -1))) return 'Yesterday'
  return formatDayMonth(day)
}

/** "Just now", "10:42" for today, otherwise the day. */
export function timeLabel(timestamp: string, now: Date = new Date()): string {
  const date = new Date(timestamp)
  if (now.getTime() - date.getTime() < 60_000) return 'Just now'
  return time.format(date)
}
