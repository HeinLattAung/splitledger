import type { GroupBalances, GroupSummary, SuggestedTransfer } from '../api/types'
import { formatMoney, toCents } from './money'

/** What one group means for the signed-in user. */
export interface GroupStatus {
  netCents: number
  /** e.g. "Thura owes you €56.66", "You owe Sam €12.40", "Everyone is settled up". */
  sentence: string
  tone: 'owed' | 'owe' | 'even'
}

export function groupStatus(balances: GroupBalances, meId: string): GroupStatus {
  const me = balances.balances.find((b) => b.userId === meId)
  const netCents = me ? toCents(me.netBalance) : 0
  const currency = balances.currency
  const toMe = balances.suggestedTransfers.filter((t) => t.toUserId === meId)
  const fromMe = balances.suggestedTransfers.filter((t) => t.fromUserId === meId)

  if (netCents > 0) {
    const who = toMe.length === 1 ? toMe[0].fromName : `${toMe.length} people`
    const verb = toMe.length === 1 ? 'owes' : 'owe'
    return { netCents, tone: 'owed', sentence: `${who} ${verb} you ${formatMoney(netCents / 100, currency)}` }
  }
  if (netCents < 0) {
    const whom = fromMe.length === 1 ? fromMe[0].toName : `${fromMe.length} people`
    return { netCents, tone: 'owe', sentence: `You owe ${whom} ${formatMoney(-netCents / 100, currency)}` }
  }
  const allEven = balances.balances.every((b) => toCents(b.netBalance) === 0)
  return { netCents: 0, tone: 'even', sentence: allEven ? 'Everyone is settled up' : "You're settled up" }
}

/** Sums of what you're owed and what you owe, per currency (in cents). */
export function totals(statuses: { currency: string; status: GroupStatus }[]) {
  const owed = new Map<string, number>()
  const owe = new Map<string, number>()
  for (const { currency, status } of statuses) {
    if (status.netCents > 0) owed.set(currency, (owed.get(currency) ?? 0) + status.netCents)
    if (status.netCents < 0) owe.set(currency, (owe.get(currency) ?? 0) - status.netCents)
  }
  return { owed, owe }
}

/** A payment the signed-in user is part of, with the group it belongs to. */
export interface MyTransfer extends SuggestedTransfer {
  group: GroupSummary
  direction: 'incoming' | 'outgoing'
}

export function myTransfers(group: GroupSummary, balances: GroupBalances, meId: string): MyTransfer[] {
  return balances.suggestedTransfers
    .filter((t) => t.toUserId === meId || t.fromUserId === meId)
    .map((t) => ({ ...t, group, direction: t.toUserId === meId ? 'incoming' : 'outgoing' }))
}

/** Stable decoration for a group (its tile color and icon), derived from its id. */
const TILES = ['var(--tile-pink)', 'var(--tile-mint)', 'var(--tile-blue)', 'var(--tile-sun)', 'var(--tile-violet)']
const ICONS = [
  // people
  'M17 20v-1a4 4 0 00-4-4H7a4 4 0 00-4 4v1M10 11a4 4 0 100-8 4 4 0 000 8zM21 20v-1a4 4 0 00-3-3.9M16 3.1a4 4 0 010 7.8',
  // house
  'M3 11l9-7 9 7M5 9.5V20h14V9.5M10 20v-6h4v6',
  // plane
  'M2 16l20-8-6 12-3-5-5-1zM13 15l-2 4',
  // basket
  'M5 9h14l-1.5 10h-11zM9 9l3-5 3 5',
  // ball
  'M12 3a9 9 0 100 18 9 9 0 000-18zM12 7l4 3-1.5 4.5h-5L8 10zM12 3v4M16 10l4.5-1.5M14.5 14.5L17 19M9.5 14.5L7 19M8 10L3.5 8.5',
]

function hash(text: string): number {
  let h = 0
  for (let i = 0; i < text.length; i++) h = (h * 31 + text.charCodeAt(i)) | 0
  return Math.abs(h)
}

export function groupLook(groupId: string) {
  const h = hash(groupId)
  return { tile: TILES[h % TILES.length], icon: ICONS[(h >> 3) % ICONS.length] }
}

const AVATARS = ['var(--tile-pink)', 'var(--tile-blue)', 'var(--tile-mint)', 'var(--tile-violet)', 'var(--tile-sun)']

export function avatarColor(userId: string): string {
  return AVATARS[hash(userId) % AVATARS.length]
}

export function initial(name: string): string {
  return (name.trim()[0] ?? '?').toUpperCase()
}
